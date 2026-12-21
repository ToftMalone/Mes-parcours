package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.TrackDao
import com.example.data.model.GpsStatus
import com.example.R
import com.example.data.model.LiveStats
import com.example.data.model.MapViewport
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.model.TrackPointMeta
import com.example.util.Importer
import com.example.util.UserFacingArgumentException
import com.example.util.UserFacingStateException
import com.example.util.Exporter
import com.example.util.MediaStoreExporter
import com.example.util.StopCollapser
import com.example.util.TrackExtender
import com.example.util.TrackStatsAccumulator
import com.example.util.TrackStylePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import androidx.room.withTransaction

class TrackRepository private constructor(private val database: AppDatabase) {

    private val trackDao: TrackDao get() = database.trackDao

    // Database access
    val allTracks: Flow<List<Track>> = trackDao.getAllTracks()

    fun getTrackByIdFlow(trackId: Long): Flow<Track?> = trackDao.getTrackByIdFlow(trackId)

    suspend fun getTrackById(trackId: Long): Track? = trackDao.getTrackById(trackId)

    suspend fun resumeExistingTrack(trackId: Long): Boolean {
        com.example.util.DebugLog.d("Base", "resumeExistingTrack(trackId=$trackId)")
        val track = trackDao.getTrackById(trackId) ?: return false
        val updated = track.copy(isRecording = true, isPaused = false)
        trackDao.updateTrack(updated)
        // La trace va se remettre à grossir : ce qui avait été mis en cache quand elle
        // était figée ne la décrit déjà plus.
        invalidatePointCaches(trackId)
        val resume = loadResumeState(updated)
        _currentTrackId.value = trackId
        _isTracking.value = true
        _isPaused.value = false
        _livePoints.value = resume.points
        _liveStats.value = resume.stats
        return true
    }

    /** Points à réafficher et statistiques de départ pour reprendre un enregistrement. */
    data class ResumeState(
        val points: List<TrackPoint>,
        val stats: LiveStats,
        /**
         * De quoi prolonger la vitesse moyenne : somme des vitesses retenues et nombre
         * de relevés. Le service repartait de zéro sur ces deux cumuls alors que la
         * distance et la durée étaient restaurées, si bien qu'après une reprise la
         * moyenne ne portait plus que sur ce qui avait été enregistré depuis.
         */
        val speedSumMps: Double = 0.0,
        val speedSamples: Int = 0
    )

    /** Au-delà, on ne recalcule plus les statistiques point par point. */
    private val statsRecomputeLimit = 200_000

    /** Nombre de points récents conservés en mémoire pour l'affichage en direct. */
    private val liveTailLimit = 20_000

    /**
     * Points gardés au plus dans la corbeille ([enforceTrashLimit]). Un point coûte
     * une centaine d'octets en base, index compris : environ 500 Mo. Modifiable par
     * les tests.
     */
    @androidx.annotation.VisibleForTesting
    internal var trashPointLimit = 5_000_000L


    /**
     * Prépare la reprise d'une trace sans jamais charger en mémoire une trace
     * importée de plusieurs millions de points.
     *
     * En dessous de [statsRecomputeLimit] points (tout enregistrement réaliste :
     * 200 000 points = plus de 55 h à 1 Hz), on recalcule tout comme avant. Au-delà,
     * on repart des statistiques déjà stockées sur la trace — exactes pour une trace
     * importée — et on ne relit que la fin du tracé pour la carte en direct.
     */
    suspend fun loadResumeState(track: Track): ResumeState {
        com.example.util.DebugLog.d("Base", "loadResumeState(track=$track)")
        val pointCount = trackDao.getTrackPointMeta(track.id)?.pointCount ?: 0

        if (pointCount <= statsRecomputeLimit) {
            val points = trackDao.getPointsForTrack(track.id)
            val accumulator = TrackStatsAccumulator()
            for (point in points) accumulator.add(point)
            return ResumeState(
                points = points,
                stats = accumulator.result(),
                speedSumMps = accumulator.speedSumMps,
                speedSamples = accumulator.speedSamples
            )
        }

        val tail = trackDao.getLastPoints(track.id, liveTailLimit).asReversed()
        val avgSpeed = if (track.duration > 0) track.totalDistance / track.duration else track.avgSpeed
        // Faute d'avoir relu les vitesses, on pondère la moyenne connue par l'effectif :
        // les points à venir ne pèsent alors que leur part, comme si on avait tout relu.
        return ResumeState(
            speedSumMps = avgSpeed * pointCount,
            speedSamples = pointCount,
            points = tail,
            stats = LiveStats(
                durationSec = track.duration,
                distanceMeters = track.totalDistance,
                currentSpeedMps = tail.lastOrNull()?.speed?.toDouble() ?: 0.0,
                avgSpeedMps = avgSpeed,
                maxSpeedMps = track.maxSpeed,
                elevationGain = track.elevationGain,
                elevationLoss = track.elevationLoss
            )
        )
    }

    suspend fun createNewTrack(name: String, activityType: String): Long {
        com.example.util.DebugLog.d("Base", "createNewTrack(name=$name, activityType=$activityType)")
        val startTime = System.currentTimeMillis()
        val generatedName = com.example.util.FormatUtils.formatTrackInProgressName(startTime)
        val track = Track(
            name = generatedName,
            activityType = "Parcours",
            startTime = startTime,
            isRecording = true
        )
        val trackId = trackDao.insertTrack(track)
        _currentTrackId.value = trackId
        _isTracking.value = true
        _livePoints.value = emptyList()
        _liveStats.value = LiveStats()
        return trackId
    }

    suspend fun finishTracking(trackId: Long, stats: LiveStats) {
        com.example.util.DebugLog.d("Base", "finishTracking(trackId=$trackId, stats=$stats)")
        val existing = trackDao.getTrackById(trackId)
        if (existing != null) {
            val endTime = System.currentTimeMillis()
            // Ne finalise le nom généré à la création (avec l'heure de fin) que s'il
            // n'a jamais été personnalisé. Sans ce garde-fou, reprendre puis arrêter
            // une trace déjà nommée — par un arrêt précédent ou un renommage manuel —
            // écrasait ce nom par un « Parcours du … à … » recalculé.
            val stillPlaceholderName = existing.name ==
                com.example.util.FormatUtils.formatTrackInProgressName(existing.startTime)
            val finalName = if (stillPlaceholderName) {
                com.example.util.FormatUtils.formatTrackName(existing.startTime, endTime)
            } else {
                existing.name
            }
            val updated = existing.copy(
                name = finalName,
                endTime = endTime,
                totalDistance = stats.distanceMeters,
                duration = stats.durationSec,
                maxSpeed = stats.maxSpeedMps,
                avgSpeed = stats.avgSpeedMps,
                elevationGain = stats.elevationGain,
                elevationLoss = stats.elevationLoss,
                isRecording = false,
                isPaused = false
            )
            trackDao.updateTrack(updated)
        }
        // La trace est figée : ce qui en sera calculé à partir de maintenant peut être
        // mis en cache, mais rien de ce qui précède ne doit y subsister.
        invalidatePointCaches(trackId)
        _currentTrackId.value = null
        _isTracking.value = false
        _isPaused.value = false
        _livePoints.value = emptyList()
        _liveStats.value = LiveStats()
    }

    // ------------------------------------------------------------------
    // Affichage par fenêtre de vue
    //
    // Une trace importée peut compter des millions de points : les charger tous
    // pour dessiner la carte saturerait la mémoire. On combine donc une silhouette
    // grossière de la trace entière (pour que le tracé reste continu hors écran)
    // avec le détail de la zone visible. Zoom suffisant = tous les points réels
    // de la zone sont dessinés. La base, elle, conserve toujours 100 % des points.
    // ------------------------------------------------------------------

    /** En deçà de ce nombre de points, la trace est chargée entièrement, comme avant. */
    private val fullLoadLimit = 60_000

    /** Nombre de points visé pour la silhouette de la trace entière. */
    private val skeletonBudget = 4_000

    /** Nombre de points visé pour le détail de la zone visible. */
    private val detailBudget = 40_000

    /**
     * Au-delà de cette fraction de l'emprise de la trace couverte par la vue, on se
     * contente de la silhouette : la vue embrasse quasiment tout, le détail n'apporterait
     * rien et coûterait un parcours complet de la trace.
     */
    private val skeletonOnlyCoverage = 0.55

    /**
     * Au plus autant de vrais points relus par affichage pour dessiner les vrais segments à
     * la place des traits droits de la silhouette (voir [withRealLines]), et au plus autant
     * de lectures. Au-delà, un trait qui touche la zone est seulement coupé.
     */
    private val realLineScanBudget = 40_000
    private val realLineQueryBudget = 800

    /** Sans emprises par tranche (trace en cours d'enregistrement) : trou relu au plus. */
    private val realLineMaxGap = 2_000L

    /**
     * Taille des tranches d'identifiants dont on retient l'emprise ([PointBuckets]) : assez
     * petite pour ne relire que quelques dizaines de points autour de la zone, assez grande
     * pour que l'emprise d'un parcours de 1,5 million de points tienne en 1,5 Mo.
     */
    private val bucketSize = 32L

    private val pointMetaCache = java.util.concurrent.ConcurrentHashMap<Long, TrackPointMeta>()
    private val skeletonCache = java.util.concurrent.ConcurrentHashMap<Long, List<TrackPoint>>()
    private val bucketCache = java.util.concurrent.ConcurrentHashMap<Long, PointBuckets>()

    /**
     * Calculs d'emprises en cours. Ils lisent toute la trace (environ cinq fois le coût de la
     * silhouette, un temps de tri en plus) : faits en arrière-plan pour ne pas retarder
     * l'apparition des tracés au démarrage. En attendant, [withRealLines] se contente de
     * relire les trous des traits qui touchent la zone, et [pointBoundsRevision] fait
     * recharger la carte une fois les emprises prêtes.
     */
    private val bucketJobs = java.util.concurrent.ConcurrentHashMap<Long, kotlinx.coroutines.Job>()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val bucketScope = kotlinx.coroutines.CoroutineScope(
        // Un calcul à la fois : deux gros tracés affichés ne lisent pas la base en même temps.
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO.limitedParallelism(1)
    )
    private val _pointBoundsRevision = MutableStateFlow(0)
    val pointBoundsRevision: StateFlow<Int> = _pointBoundsRevision.asStateFlow()

    /** Les tests attendent les emprises au lieu de les laisser se calculer en arrière-plan. */
    @androidx.annotation.VisibleForTesting
    internal var waitForPointBounds = false

    /**
     * Points complets des traces sous [fullLoadLimit], gardés d'un appel à l'autre.
     *
     * Ces traces-là sont renvoyées en entier quelle que soit la zone visible : le
     * résultat ne dépend pas du tout du cadrage, et le relire était donc du travail
     * intégralement perdu. En suivi automatique, où la zone se republie au fil du
     * déplacement, cela revenait à redemander à SQLite jusqu'à soixante mille lignes
     * par trace affichée et à en reconstruire autant d'objets — de quoi occuper
     * plusieurs secondes avant que le moindre point nouveau n'apparaisse.
     *
     * Le cache ne coûte pas de mémoire supplémentaire, au contraire : ces listes
     * étaient déjà retenues par le flux d'affichage, et l'on en fabriquait une copie
     * neuve à chaque tour pendant que la précédente vivait encore. Renvoyer la même
     * instance rend en prime la comparaison de la carte immédiate, là où elle
     * repassait sur chaque point pour conclure que rien n'avait changé.
     */
    private val fullPointsCache = java.util.concurrent.ConcurrentHashMap<Long, List<TrackPoint>>()

    fun invalidatePointCaches(trackId: Long) {
        com.example.util.DebugLog.d("Base", "invalidatePointCaches(trackId=$trackId)")
        pointMetaCache.remove(trackId)
        skeletonCache.remove(trackId)
        bucketJobs.remove(trackId)?.cancel()
        bucketCache.remove(trackId)
        fullPointsCache.remove(trackId)
    }

    /**
     * Points à dessiner pour [trackId] compte tenu de la zone visible [viewport].
     *
     * Ne renvoie jamais plus de ~[skeletonBudget] + [detailBudget] points, quelle que
     * soit la taille de la trace. Pour les traces courantes (< [fullLoadLimit] points),
     * renvoie simplement tous les points, exactement comme auparavant.
     */
    suspend fun getDisplayPoints(trackId: Long, viewport: MapViewport?): List<TrackPoint> {
        com.example.util.DebugLog.d("Base", "getDisplayPoints(trackId=$trackId, viewport=$viewport)")
        // Une trace en cours d'enregistrement grossit à chaque seconde : son effectif
        // et son emprise seraient déjà faux à la lecture suivante. Les mettre en cache
        // figeait l'affichage sur ce qu'elle contenait à la première consultation — la
        // suite du tracé n'apparaissait plus tant qu'on ne quittait pas l'application.
        // Le cache ne vaut que pour les traces figées, seules assez denses d'ailleurs
        // pour que le calcul coûte quelque chose.
        val isLive = _isTracking.value && _currentTrackId.value == trackId

        val meta = (if (isLive) null else pointMetaCache[trackId])
            ?: trackDao.getTrackPointMeta(trackId)?.also { if (!isLive) pointMetaCache[trackId] = it }
            ?: return emptyList()

        val minId = meta.minId
        if (meta.pointCount == 0 || minId == null) return emptyList()

        if (meta.pointCount <= fullLoadLimit) {
            // Indépendant de [viewport] : d'où la mise en cache, voir [fullPointsCache].
            return (if (isLive) null else fullPointsCache[trackId])
                ?: trackDao.getPointsForTrack(trackId)
                    .also { if (!isLive) fullPointsCache[trackId] = it }
        }

        val globalStride = ceilDiv(meta.pointCount.toLong(), skeletonBudget.toLong())
        val skeleton = (if (isLive) null else skeletonCache[trackId])
            ?: trackDao.getSkeletonPoints(trackId, minId, globalStride)
                .also { if (!isLive) skeletonCache[trackId] = it }

        if (viewport == null) return skeleton

        // Vue quasi globale : la silhouette suffit, et on évite un parcours complet.
        if (coversMostOfTrack(meta, viewport)) return skeleton

        val inView = trackDao.countPointsInBounds(
            trackId = trackId,
            minLat = viewport.minLat,
            maxLat = viewport.maxLat,
            minLon = viewport.minLon,
            maxLon = viewport.maxLon
        )
        if (inView == 0) return withRealLines(trackId, skeleton, viewport, 1L, meta, isLive)

        val localStride = ceilDiv(inView.toLong(), detailBudget.toLong())
        val detail = trackDao.getDetailPointsInBounds(
            trackId = trackId,
            minId = minId,
            stride = localStride,
            minLat = viewport.minLat,
            maxLat = viewport.maxLat,
            minLon = viewport.minLon,
            maxLon = viewport.maxLon
        )

        return withRealLines(trackId, mergeOrderedById(skeleton, detail), viewport, localStride, meta, isLive)
    }

    /**
     * Ne laisse dans [shown] (silhouette et détail de la zone, par identifiants croissants)
     * aucun trait droit qui traverse la zone [zone] sans suivre le tracé, et y dessine tout
     * vrai segment qui la touche.
     *
     * Rapporté après la 2.6.5, vidéo à l'appui : sur le gros KML du père de l'auteur, des
     * traits droits traversaient les immeubles au zoom fort, apparaissaient ou disparaissaient
     * selon le zoom. La silhouette ne garde qu'un point sur quelques centaines : là où le
     * tracé sortait de la zone, son dernier point était relié au point suivant de la
     * silhouette, loin sur le parcours, par une ligne qui ne suit rien ; deux points de la
     * silhouette hors zone tiraient de même une corde à travers l'écran, là où le tracé ne
     * passe pas ; et un long segment dessiné dans Google Earth, qui traverse l'écran sans y
     * avoir un seul point, n'était pas dessiné du tout. Élargir la zone (`VIEWPORT_MARGIN`
     * à 0,60, `MapViewContainer`) éloignait les traits droits du bord sans les supprimer.
     *
     * Même règle que la carte des outils ([getPickerPoints]) : aucun trait ne relie deux
     * points que rien ne relie. Entre deux points affichés qui ne se suivent pas :
     * - deux points de la zone à un pas de détail l'un de l'autre ([stride]) restent reliés ;
     * - sinon, les vrais points d'entre les deux sont relus là où le tracé peut toucher la
     *   zone — les tranches dont l'emprise ([PointBuckets]) la touche —, et seuls leurs
     *   segments qui la touchent sont dessinés : le vrai trait qui entre dans la zone ou en
     *   sort, le long segment qui la traverse ;
     * - le trait droit n'est gardé que s'il ne touche pas la zone et que rien n'y passe
     *   entre les deux : hors écran, il garde le tracé continu pendant un glissement, avant
     *   le rechargement.
     * Le dernier point du parcours est toujours ajouté : la silhouette s'arrêtait au dernier
     * point retenu.
     *
     * Deux points relus successivement sont de vrais voisins, que leurs identifiants se
     * suivent ou non : un import fait pendant un enregistrement entrecoupe les identifiants
     * des deux parcours. Les coupures sont posées sur des copies (`isDiscontinuous`), jamais
     * en base.
     */
    private suspend fun withRealLines(
        trackId: Long,
        shown: List<TrackPoint>,
        zone: MapViewport,
        stride: Long,
        meta: TrackPointMeta,
        isLive: Boolean
    ): List<TrackPoint> {
        com.example.util.DebugLog.d("Base", "withRealLines(trackId=$trackId, shown=${shown.size} éléments, stride=$stride)")
        if (shown.isEmpty()) return shown
        val box = ZoneBox(zone)
        val buckets = if (isLive) null else pointBuckets(trackId, meta)

        var all = shown
        val lastId = meta.maxId
        if (lastId != null && shown.last().id < lastId) {
            trackDao.getPointsByIds(trackId, listOf(lastId)).firstOrNull()?.let { all = shown + it }
        }

        val out = ArrayList<TrackPoint>(all.size + 64)
        var rowBudget = realLineScanBudget.toLong()
        var queryBudget = realLineQueryBudget
        var cut = 0
        var reread = 0
        out += all[0]
        for (i in 1 until all.size) {
            val previous = all[i - 1]
            val point = all[i]
            // Deux points qui se suivent : un vrai segment, ou une vraie rupture.
            if (point.id == previous.id + 1) {
                out += point
                continue
            }
            val previousIn = box.contains(previous)
            val pointIn = box.contains(point)
            if (!point.isDiscontinuous && previousIn && pointIn && point.id - previous.id <= stride) {
                out += point
                continue
            }
            // Le trait droit de previous à point ne gêne pas s'il n'est pas dessiné (point
            // ouvre un tronçon) ou s'il reste hors de la zone.
            val chordHarmless = point.isDiscontinuous ||
                (!previousIn && !pointIn && !box.touchedBy(previous, point))
            val ranges = when {
                buckets != null -> buckets.rangesNear(previous.id, point.id, box)
                chordHarmless || point.id - previous.id - 1 > realLineMaxGap -> emptyList()
                else -> listOf((previous.id..point.id) to (point.id - previous.id + 1))
            }
            val rows = ranges.sumOf { it.second }
            val affordable = ranges.isNotEmpty() && rows <= rowBudget && ranges.size <= queryBudget

            var emitted = 0
            var linked = false
            if (affordable) {
                rowBudget -= rows
                queryBudget -= ranges.size
                for ((range, _) in ranges) {
                    val chain = trackDao.getPointsBetween(trackId, range.first - 1, range.last + 1)
                    reread += chain.size
                    for (k in 1 until chain.size) {
                        val a = chain[k - 1]
                        val b = chain[k]
                        if (b.isDiscontinuous || !box.touchedBy(a, b)) continue
                        if (out.last().id != a.id) out += a.copy(isDiscontinuous = true)
                        if (b.id == point.id) linked = true else out += b
                        emitted++
                    }
                }
            }
            when {
                linked -> out += point
                emitted == 0 && chordHarmless -> out += point
                else -> {
                    out += if (point.isDiscontinuous) point else point.copy(isDiscontinuous = true)
                    if (!point.isDiscontinuous) cut++
                }
            }
        }
        if (cut > 0 || reread > 0) {
            com.example.util.DebugLog.d("Carte", "trace #$trackId : $cut traits droits coupés, $reread points relus")
        }
        return out
    }

    /**
     * L'emprise de [trackId] par tranches de [bucketSize] identifiants, ou null tant qu'elle
     * n'est pas calculée : le calcul part en arrière-plan au premier appel (voir [bucketJobs]),
     * une seule fois par trace, puis le résultat est gardé jusqu'à la prochaine modification.
     */
    private suspend fun pointBuckets(trackId: Long, meta: TrackPointMeta): PointBuckets? {
        com.example.util.DebugLog.d("Base", "pointBuckets(trackId=$trackId)")
        bucketCache[trackId]?.let { return it }
        val minId = meta.minId ?: return null
        val maxId = meta.maxId ?: return null
        val job = bucketJobs.computeIfAbsent(trackId) {
            bucketScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                val self = coroutineContext[kotlinx.coroutines.Job]
                try {
                    val start = System.nanoTime()
                    val rows = ArrayList<com.example.data.model.BucketBounds>()
                    // Bloc par bloc (2 000 tranches), en sautant les trous d'identifiants : le
                    // tri du regroupement reste petit, et un trou de millions d'identifiants
                    // (des centaines de coupes faites entre-temps) ne coûte qu'une lecture.
                    val block = bucketSize * 2_000
                    var next: Long? = minId
                    while (next != null && next <= maxId) {
                        ensureActive()
                        val from = minId + (next - minId) / bucketSize * bucketSize
                        val until = from + block
                        rows += trackDao.getBucketBounds(trackId, minId, bucketSize, from, until).sortedBy { it.bucket }
                        next = trackDao.getNextPointId(trackId, until)
                    }
                    val buckets = PointBuckets(minId, bucketSize, rows)
                    // Une modification survenue pendant le calcul l'a rendu caduc.
                    if (bucketJobs[trackId] === self) {
                        bucketCache[trackId] = buckets
                        _pointBoundsRevision.update { it + 1 }
                    }
                    com.example.util.DebugLog.d(
                        "Carte",
                        "trace #$trackId : emprises de ${rows.size} tranches calculées en ${(System.nanoTime() - start) / 1_000_000} ms"
                    )
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Jamais un plantage pour un dessin : sans emprises, la carte relit
                    // seulement les trous des traits qui touchent la zone.
                    com.example.util.DebugLog.e("Carte", "trace #$trackId : emprises impossibles à calculer", e)
                } finally {
                    if (self != null) bucketJobs.remove(trackId, self)
                }
            }
        }
        job.start()
        if (waitForPointBounds) job.join()
        return bucketCache[trackId]
    }

    /**
     * Emprise (latitudes et longitudes extrêmes) de chaque tranche non vide de [size]
     * identifiants d'une trace, comptées depuis [minId], par numéros de tranche croissants.
     * Seules les tranches non vides sont gardées : la taille suit le nombre de points, pas
     * l'écart des identifiants, qu'un parcours repris après des centaines de coupes peut
     * porter à des centaines de millions.
     *
     * Un segment qui part d'une tranche finit sur le premier point de la tranche non vide
     * suivante : il tient dans l'union de leurs deux emprises (la projection de la carte
     * conserve l'ordre des latitudes). Si cette union ne touche pas la zone, aucun segment
     * parti de la tranche ne la touche : c'est ce qui permet de ne relire que quelques
     * tranches autour de la zone.
     */
    private class PointBuckets(
        private val minId: Long,
        private val size: Long,
        rows: List<com.example.data.model.BucketBounds>
    ) {
        private val keys = LongArray(rows.size) { rows[it].bucket }
        private val minLat = DoubleArray(rows.size) { rows[it].minLat }
        private val maxLat = DoubleArray(rows.size) { rows[it].maxLat }
        private val minLon = DoubleArray(rows.size) { rows[it].minLon }
        private val maxLon = DoubleArray(rows.size) { rows[it].maxLon }

        /** Indice de la première tranche non vide de numéro au moins [bucket]. */
        private fun firstAtLeast(bucket: Long): Int {
            var lo = 0
            var hi = keys.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (keys[mid] < bucket) lo = mid + 1 else hi = mid
            }
            return lo
        }

        private fun touches(i: Int, j: Int, box: ZoneBox): Boolean = box.touchesBounds(
            minOf(minLat[i], minLat[j]), maxOf(maxLat[i], maxLat[j]),
            minOf(minLon[i], minLon[j]), maxOf(maxLon[i], maxLon[j])
        )

        /**
         * Les plages d'identifiants, entre [fromId] et [toId] compris, où un segment peut
         * toucher la zone, chacune avec le nombre de points qu'elle peut contenir au plus :
         * chaque tranche dont l'emprise, unie à celle de la tranche non vide suivante, la
         * touche, lue jusqu'au bout de cette suivante (où finit son dernier segment).
         */
        fun rangesNear(fromId: Long, toId: Long, box: ZoneBox): List<Pair<LongRange, Long>> {
            val ranges = ArrayList<Pair<LongRange, Long>>()
            val lastBucket = (toId - minId) / size
            var i = firstAtLeast((fromId - minId) / size)
            while (i < keys.size && keys[i] <= lastBucket) {
                val j = if (i + 1 < keys.size) i + 1 else i
                if (touches(i, j, box)) {
                    val lo = maxOf(fromId, minId + keys[i] * size)
                    val hi = minOf(toId, minId + (keys[j] + 1) * size - 1)
                    if (lo <= hi) {
                        val rows = minOf(hi - lo + 1, 2 * size)
                        val last = ranges.lastOrNull()
                        ranges += if (last != null && lo <= last.first.last + 1) {
                            ranges.removeAt(ranges.lastIndex)
                            (last.first.first..maxOf(last.first.last, hi)) to
                                minOf(maxOf(last.first.last, hi) - last.first.first + 1, last.second + 2 * size)
                        } else {
                            (lo..hi) to rows
                        }
                    }
                }
                i++
            }
            return ranges
        }
    }

    /**
     * La zone visible dans le plan de la carte : osmdroid tire ses traits droits en
     * projection de Mercator, et c'est là qu'on regarde si un trait la touche.
     */
    private class ZoneBox(private val zone: MapViewport) {
        private val minY = mercatorY(zone.minLat)
        private val maxY = mercatorY(zone.maxLat)

        fun contains(p: TrackPoint) =
            p.latitude >= zone.minLat && p.latitude <= zone.maxLat &&
                p.longitude >= zone.minLon && p.longitude <= zone.maxLon

        /** Le rectangle de latitudes et longitudes donné touche-t-il la zone ? */
        fun touchesBounds(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double) =
            minLat <= zone.maxLat && maxLat >= zone.minLat && minLon <= zone.maxLon && maxLon >= zone.minLon

        /** Le trait droit de [a] à [b] touche-t-il la zone ? Découpage de Liang et Barsky. */
        fun touchedBy(a: TrackPoint, b: TrackPoint): Boolean {
            if (contains(a) || contains(b)) return true
            val x0 = a.longitude
            val y0 = mercatorY(a.latitude)
            val dx = b.longitude - x0
            val dy = mercatorY(b.latitude) - y0
            var t0 = 0.0
            var t1 = 1.0
            val ps = doubleArrayOf(-dx, dx, -dy, dy)
            val qs = doubleArrayOf(x0 - zone.minLon, zone.maxLon - x0, y0 - minY, maxY - y0)
            for (k in 0 until 4) {
                val p = ps[k]
                val q = qs[k]
                if (p == 0.0) {
                    if (q < 0.0) return false
                } else {
                    val r = q / p
                    if (p < 0.0) {
                        if (r > t1) return false
                        if (r > t0) t0 = r
                    } else {
                        if (r < t0) return false
                        if (r < t1) t1 = r
                    }
                }
            }
            return true
        }

        private fun mercatorY(lat: Double): Double {
            val phi = Math.toRadians(lat.coerceIn(-85.0, 85.0))
            return kotlin.math.ln(kotlin.math.tan(Math.PI / 4 + phi / 2))
        }
    }

    /**
     * Parcourt la totalité des points d'une trace, page par page.
     *
     * Utilisé par l'export : garantit que le fichier produit contient 100 % des
     * points, indépendamment de ce qui est affiché à l'écran, sans jamais tenir
     * la trace entière en mémoire.
     */
    suspend fun forEachPoint(
        trackId: Long,
        pageSize: Int = 2_000,
        /** Seulement les points dont l'identifiant est dans cette plage ; null : tous. */
        range: LongRange? = null,
        action: (TrackPoint) -> Unit
    ) {
        if (range == null) com.example.util.DebugLog.d("Base", "forEachPoint(trackId=$trackId, pageSize=$pageSize)")
        var afterId = range?.let { it.first - 1 } ?: 0L
        val lastId = range?.last ?: Long.MAX_VALUE
        while (true) {
            val page = trackDao.getPointsPage(trackId, afterId, pageSize)
            if (page.isEmpty()) break
            for (point in page) {
                if (point.id > lastId) return
                action(point)
            }
            afterId = page.last().id
        }
    }

    private fun coversMostOfTrack(meta: TrackPointMeta, viewport: MapViewport): Boolean {
        com.example.util.DebugLog.d("Base", "coversMostOfTrack(meta=$meta, viewport=$viewport)")
        val minLat = meta.minLat ?: return false
        val maxLat = meta.maxLat ?: return false
        val minLon = meta.minLon ?: return false
        val maxLon = meta.maxLon ?: return false

        val latSpan = maxLat - minLat
        val lonSpan = maxLon - minLon
        // Trace ponctuelle : pas d'emprise exploitable, on laisse le détail décider.
        if (latSpan <= 0.0 && lonSpan <= 0.0) return false

        val visibleLat = overlap(minLat, maxLat, viewport.minLat, viewport.maxLat)
        val visibleLon = overlap(minLon, maxLon, viewport.minLon, viewport.maxLon)

        val latRatio = if (latSpan > 0.0) visibleLat / latSpan else 1.0
        val lonRatio = if (lonSpan > 0.0) visibleLon / lonSpan else 1.0

        return latRatio >= skeletonOnlyCoverage && lonRatio >= skeletonOnlyCoverage
    }

    private fun overlap(aMin: Double, aMax: Double, bMin: Double, bMax: Double): Double {
        val lo = maxOf(aMin, bMin)
        val hi = minOf(aMax, bMax)
        return if (hi > lo) hi - lo else 0.0
    }

    private fun ceilDiv(total: Long, budget: Long): Long {
        if (budget <= 0L) return 1L
        return maxOf(1L, (total + budget - 1L) / budget)
    }

    /**
     * Fusionne deux sous-ensembles ordonnés par id de la même trace, sans doublon.
     * Le résultat reste une sous-suite chronologique valide : le tracé est continu,
     * grossier hors écran et fin dans la zone visible.
     */
    private fun mergeOrderedById(a: List<TrackPoint>, b: List<TrackPoint>): List<TrackPoint> {
        com.example.util.DebugLog.d("Base", "mergeOrderedById(a=${a.size} éléments, b=${b.size} éléments)")
        if (a.isEmpty()) return b
        if (b.isEmpty()) return a

        val out = ArrayList<TrackPoint>(a.size + b.size)
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            val ai = a[i].id
            val bj = b[j].id
            when {
                ai < bj -> { out.add(a[i]); i++ }
                ai > bj -> { out.add(b[j]); j++ }
                else -> { out.add(a[i]); i++; j++ }
            }
        }
        while (i < a.size) { out.add(a[i]); i++ }
        while (j < b.size) { out.add(b[j]); j++ }
        return out
    }

    /**
     * Importe un GPX/KML en flux : les points sont écrits en base au fur et à mesure
     * du parsing, sans jamais charger le fichier entier ni la liste complète des
     * points en mémoire. La ligne du parcours est insérée d'abord (pour obtenir son
     * id), puis mise à jour avec les statistiques une fois le parsing terminé.
     *
     * **Une transaction par lot, plus une seule pour tout l'import.** Une transaction
     * unique verrouillait la base en écriture d'un bout à l'autre : importer un gros
     * KML pendant une sortie figeait l'enregistrement — points GPS, statistiques,
     * notification — jusqu'à la fin de l'import. Chaque lot ne tient plus le verrou
     * que le temps de son insertion.
     *
     * L'atomicité est rendue à la main : la ligne réservée porte un `startTime`
     * repère ([Track.IMPORT_PLACEHOLDER_START_TIME]) qui la cache de l'historique, un
     * échec la supprime avec ses points, et [cleanupInterruptedImports] rattrape au
     * lancement suivant celle d'un import tué avec l'application.
     */
    /**
     * Avancement de l'import en cours, null hors import. [ImportProgress.fraction] est
     * null quand la taille du fichier est inconnue. Vit ici et non dans l'écran : on
     * peut changer d'onglet pendant l'import et retrouver la barre au retour.
     */
    data class ImportProgress(val fraction: Float?)

    private val _importProgress = MutableStateFlow<ImportProgress?>(null)
    val importProgress: StateFlow<ImportProgress?> = _importProgress.asStateFlow()

    /** Pour les captures d'écran : un import figé à [fraction]. */
    @androidx.annotation.VisibleForTesting
    fun showImportProgressForTesting(fraction: Float?) {
        _importProgress.value = ImportProgress(fraction)
    }

    /**
     * Tenu pendant tout un import, et par le ménage des tracés KML orphelins
     * ([eraseForGood]) le temps de sa requête.
     *
     * L'import enregistre chaque tracé (`placemarks`) dès son ouverture, mais ses points
     * n'arrivent en base que par lots de mille. Entre les deux, le tracé n'a aucun point :
     * le ménage le prenait pour un orphelin et l'effaçait, et ses points s'écrivaient
     * ensuite en renvoyant à un tracé disparu. À l'export, ils ressortaient à la racine
     * sous le nom du fichier, et le dossier qui les entourait était coupé en deux. Trouvé
     * dans le journal du père de l'auteur (après la 2.6.2) : il supprimait l'ancienne
     * version de « Mes traces » puis importait la nouvelle trois secondes plus tard ;
     * l'effacement de l'ancienne (27 s) s'est fini pendant l'import, et le ménage a
     * emporté « Haybes » et « Houldizy », les deux tracés encore en attente d'écriture.
     */
    private val placemarkWrites = kotlinx.coroutines.sync.Mutex()

    /** Appelé après l'enregistrement de chaque tracé d'un import : pour les tests. */
    @androidx.annotation.VisibleForTesting
    internal var afterImportPlacemark: (() -> Unit)? = null

    suspend fun importTrackFromUri(context: Context, uri: android.net.Uri): Long =
        withContext(Dispatchers.IO) {
            _importProgress.value = ImportProgress(0f)
            try {
                placemarkWrites.withLock { importTrackFromUriTracked(context, uri) }
            } finally {
                _importProgress.value = null
            }
        }

    private suspend fun importTrackFromUriTracked(context: Context, uri: android.net.Uri): Long =
        withContext(Dispatchers.IO) {
            val started = System.nanoTime()
            var placemarkCount = 0
            val placeholder = Track(
                name = "…",
                startTime = Track.IMPORT_PLACEHOLDER_START_TIME,
                isRecording = false,
                isImported = true,
                isSelectedForMap = false
            )
            val trackId = trackDao.insertTrackBlocking(placeholder)
            try {
                val summary = Importer.importFromUri(
                    context, uri, trackId,
                    onPlacemark = {
                        placemarkCount++
                        trackDao.insertPlacemarkBlocking(it).also { afterImportPlacemark?.invoke() }
                    },
                    onProgress = { _importProgress.value = ImportProgress(it) }
                ) { batch ->
                    trackDao.insertTrackPointsBlocking(batch)
                } ?: throw Importer.ImportException(R.string.err_import_unreadable)

                trackDao.updateTrackBlocking(
                    placeholder.copy(
                        id = trackId,
                        name = summary.name,
                        activityType = summary.activityType,
                        startTime = summary.startTime,
                        endTime = summary.endTime,
                        totalDistance = summary.totalDistance,
                        duration = summary.duration,
                        maxSpeed = summary.maxSpeed,
                        avgSpeed = summary.avgSpeed,
                        elevationGain = summary.elevationGain,
                        elevationLoss = summary.elevationLoss,
                        sourceColor = summary.sourceColor,
                        // L'œil ouvert d'office, pour les seuls imports, à la demande de
                        // l'auteur : on importe un tracé pour le voir sur la carte. Posé ici,
                        // à la fin, jamais sur la ligne réservée : la carte relirait le tracé
                        // à chaque lot écrit pendant tout l'import.
                        isSelectedForMap = true
                    )
                )
                com.example.util.DebugLog.i(
                    "Import",
                    "Import terminé : #$trackId « ${summary.name} », ${summary.pointCount} points, $placemarkCount tracés KML, " +
                        "${(summary.totalDistance / 1000).toInt()} km, en ${(System.nanoTime() - started) / 1_000_000} ms, affiché sur la carte"
                )
                trackId
            } catch (e: Throwable) {
                // NonCancellable : une annulation doit, elle aussi, laisser la base nette.
                withContext(kotlinx.coroutines.NonCancellable) {
                    runCatching {
                        trackDao.deletePointsForTrack(trackId)
                        trackDao.deleteTrack(trackId)
                    }.onFailure { com.example.util.DebugLog.e("Import", "Import raté : ligne réservée #$trackId impossible à retirer", it) }
                }
                throw e
            }
        }

    /**
     * Supprime les lignes d'imports interrompus par l'arrêt de l'application. À
     * n'appeler qu'au démarrage du processus : aucun import ne peut alors être en
     * cours, puisqu'ils ne survivent pas au processus qui les a lancés.
     */
    fun cleanupInterruptedImports() {
        com.example.util.DebugLog.d("Base", "cleanupInterruptedImports()")
        database.runInTransaction {
            trackDao.deleteImportPlaceholderPointsBlocking()
            trackDao.deleteImportPlaceholdersBlocking()
        }
    }

    /**
     * Fusionne [trackIds] dans [destinationTrackId], par ordre chronologique.
     *
     * La recopie des points est faite par SQLite lui-même (INSERT … SELECT) : aucun
     * point ne transite par la mémoire de l'application, ce qui permet de fusionner
     * des parcours de plusieurs millions de points.
     *
     * Les points de la destination sont eux aussi recopiés, pour qu'ils se placent à
     * leur rang chronologique parmi les autres, puis leurs lignes d'origine sont
     * supprimées. Tout se déroule dans une transaction unique : en cas d'échec,
     * aucune trace n'est perdue.
     */
    suspend fun mergeAndSaveTracks(
        trackIds: List<Long>,
        destinationTrackId: Long,
        mergedName: String
    ): Long {
        com.example.util.DebugLog.d("Base", "mergeAndSaveTracks(trackIds=${trackIds.size} éléments, destinationTrackId=$destinationTrackId, mergedName=$mergedName)")
        return database.withTransaction {
            val tracks = trackIds.map { trackId ->
                trackDao.getTrackById(trackId) ?: throw UserFacingArgumentException(R.string.err_track_id_not_found, listOf(trackId))
            }
            if (tracks.size < 2) {
                throw UserFacingArgumentException(R.string.err_merge_min_two)
            }
            // Fusionner le parcours en cours d'enregistrement supprimait sa ligne sous le
            // service, qui continuait d'y écrire : chaque point suivant était refusé par
            // la clé étrangère, en silence, et tout le reste de la sortie était perdu.
            if (tracks.any { isBeingRecorded(it) }) {
                throw UserFacingArgumentException(R.string.err_merge_one_recording)
            }

            val destinationTrack = tracks.find { it.id == destinationTrackId }
                ?: throw UserFacingArgumentException(R.string.err_merge_destination_missing)

            val orderedTracks = tracks.sortedBy { it.startTime }
            val progress = beginOperation(trackIds, readShare = 0f)

            // Borne des points déjà présents dans la destination. Elle sépare
            // l'ancien du nouveau pendant toute l'opération.
            val destinationOldMaxId = trackDao.getMaxPointId(destinationTrackId) ?: 0L

            val totalDistance = tracks.sumOf { it.totalDistance }
            val totalDuration = tracks.sumOf { it.duration }
            val totalElevationGain = tracks.sumOf { it.elevationGain }
            val totalElevationLoss = tracks.sumOf { it.elevationLoss }
            val maxSpeed = tracks.maxOf { it.maxSpeed }
            val avgSpeed = if (totalDuration > 0) totalDistance / totalDuration else tracks.maxOf { it.avgSpeed }

            val updatedDestinationTrack = destinationTrack.copy(
                name = mergedName,
                startTime = tracks.minOf { it.startTime },
                endTime = tracks.maxOf { it.endTime },
                totalDistance = totalDistance,
                duration = totalDuration,
                maxSpeed = maxSpeed,
                avgSpeed = avgSpeed,
                elevationGain = totalElevationGain,
                elevationLoss = totalElevationLoss,
                isRecording = false,
                // isImported n'est pas recalculé : la provenance du parcours d'accueil
                // reste vraie. Mais le résultat porte désormais sa propre catégorie —
                // l'historique a un onglet « Fusionnés » — et c'est isMerged qui l'y
                // range, en le retirant de sa catégorie d'origine.
                isMerged = true
            )

            trackDao.updateTrack(updatedDestinationTrack)

            // Recopie parcours par parcours, dans l'ordre chronologique.
            var hasCopiedSomething = false
            for (track in orderedTracks) {
                val sourceMaxId = if (track.id == destinationTrackId) {
                    destinationOldMaxId
                } else {
                    trackDao.getMaxPointId(track.id) ?: 0L
                }
                if (sourceMaxId <= 0L) continue

                // Repère posé avant la copie : tout ce qui portera un id supérieur
                // vient d'être inséré par cette étape.
                val watermark = trackDao.getMaxPointIdGlobal() ?: 0L
                // Par tranches pour l'avancement : même recopie que copyPointsInto
                // (jusqu'à sourceMaxId inclus), dans l'ordre des identifiants.
                copyPointRangeChunked(progress, destinationTrackId, track.id, 0L, sourceMaxId + 1)

                if (trackDao.countPointsAfter(destinationTrackId, watermark) == 0) continue

                // Chaque parcours ajouté ouvre un nouveau tronçon : pas de trait
                // reliant la fin du précédent au début de celui-ci.
                if (hasCopiedSomething) {
                    trackDao.markFirstPointAfterAsDiscontinuous(destinationTrackId, watermark)
                }
                hasCopiedSomething = true
            }

            // Les points d'origine de la destination ont été recopiés à leur place :
            // on retire les lignes initiales.
            trackDao.deletePointsUpTo(destinationTrackId, destinationOldMaxId)

            // Supprimer les autres tracés ainsi que leurs points
            tracks.forEach { track ->
                if (track.id != destinationTrackId) {
                    trackDao.deletePointsForTrack(track.id)
                    trackDao.deleteTrack(track.id)
                }
            }

            tracks.forEach { invalidatePointCaches(it.id) }

            destinationTrackId
        }
    }

    // ------------------------------------------------------------------
    // Découpage d'un parcours
    // ------------------------------------------------------------------

    /** Ce qui décide de l'endroit où le parcours est coupé. */
    enum class SplitMode {
        /**
         * Aux ruptures de tronçon déjà présentes dans le parcours. C'est ce que
         * portent les fichiers importés : un export Google Earth réunit couramment
         * des dizaines de voyages, chacun dans son propre `<coordinates>`.
         */
        SEGMENT_BREAKS,

        /**
         * Là où le temps s'est arrêté plus longtemps qu'un seuil choisi. Utile sur un
         * enregistrement réel coupé par une nuit ou une longue pause.
         *
         * Sans effet sur un GPX sans balise `<time>` ou sur un KML, dont les points
         * reçoivent un horodatage synthétique régulier à l'import : il n'y a alors
         * aucun trou à trouver, et le découpage le signale au lieu d'échouer.
         */
        TIME_GAP
    }

    /** Nombre de points relus par lot pendant le repérage des coupures. */
    private val splitScanPageSize = 2_000
    private val previewGapMs = 15_000L

    /** Au-delà, la zone du sélecteur de portion est trop chargée pour être lue d'un coup. */
    private val maxPickerScan = 40_000

    /** Points proches d'un appui dont on va chercher les voisins, au plus. */
    private val neighbourLookupLimit = 300

    /** Passages dans la zone dont on va chercher les voisins hors zone, au plus. */
    private val maxPickerRuns = 300

    /** Points relus au plus pour placer une borne : de quoi couvrir l'écart entre deux points affichés. */
    private val maxBoundScan = 20_000


    /**
     * Une tranche repérée pendant la lecture, avant d'être écrite en base.
     *
     * Les bornes sont des identifiants de points, jamais des positions : c'est ce qui
     * permet à SQLite de recopier la tranche lui-même.
     */
    private data class PlannedPiece(
        val fromId: Long,
        val untilId: Long,
        val startTime: Long,
        val endTime: Long,
        val stats: LiveStats
    )

    /**
     * Découpe [sourceTrackId] en plusieurs parcours, selon [mode].
     *
     * Le parcours d'origine n'est modifié en rien, et n'est supprimé que si
     * [deleteSource] le demande — les morceaux contiennent alors exactement les mêmes
     * points, rien n'est perdu.
     *
     * Deux temps, et c'est délibéré :
     *
     * 1. **Une seule lecture** du parcours, page par page, qui repère les coupures et
     *    cumule au passage les statistiques de chaque morceau
     *    ([TrackStatsAccumulator]). Rien d'autre que la page courante n'est en
     *    mémoire : un parcours de plusieurs millions de points passe. Cette lecture
     *    se fait **hors transaction**, pour ne pas tenir la base en écriture pendant
     *    toute sa durée.
     * 2. **Une transaction unique** qui crée les parcours et fait recopier les points
     *    par SQLite (`INSERT … SELECT`, invariant 5). Une interruption ne laisse donc
     *    jamais un découpage à moitié fait.
     *
     * Lève [IllegalArgumentException] si le parcours est introuvable ou en cours
     * d'enregistrement, et [IllegalStateException] s'il n'y a rien à découper.
     */
    // ------------------------------------------------------------------
    // Avancement des opérations longues (outils, export)
    // ------------------------------------------------------------------

    /**
     * Avancement de l'opération longue en cours, de 0 à 1 : un outil (découpage,
     * retrait d'une portion, nettoyage, prolongement, fusion) ou un export. Sur le
     * fichier Google Earth du père de l'auteur, chacun prend de 10 à 25 s, sans rien à
     * l'écran que l'animation d'attente. Une seule opération à la fois (un seul écran les
     * lance) ; la valeur est remise à zéro au début de chacune, et n'est lue par l'écran
     * que pendant qu'il attend — d'où l'absence de remise à null en fin d'opération.
     */
    /**
     * Identifiants recopiés par instruction dans [copyPointRangeChunked] : une centaine
     * de pas pour un fichier de 2,9 millions de points, sans multiplier les
     * allers-retours avec SQLite sur les petits parcours. Réglable pour que les tests
     * des outils, sur de petits parcours, passent eux aussi par plusieurs tranches.
     */
    @androidx.annotation.VisibleForTesting
    internal var copyChunkIds = 30_000L

    private val _operationProgress = MutableStateFlow<Float?>(null)
    val operationProgress: StateFlow<Float?> = _operationProgress.asStateFlow()

    /**
     * Mesure une opération en deux temps : la lecture des points d'un parcours (la part
     * [readShare] de la barre), puis l'écriture, comptée en identifiants recopiés sur
     * l'étendue [idSpan] du parcours. Ne signale qu'un pour cent gagné à la fois.
     */
    inner class OperationProgress internal constructor(
        val totalPoints: Long,
        private val idSpan: Long,
        private val readShare: Float
    ) {
        private var read = 0L
        private var copied = 0L
        private var lastPercent = -1

        fun read(points: Int) {
            read += points
            set(readShare * ratio(read, totalPoints))
        }

        fun copied(ids: Long) {
            copied += ids
            set(readShare + (1f - readShare) * ratio(copied, idSpan))
        }

        /** Avancement de la part d'écriture, quand elle n'est pas une recopie de points. */
        fun written(fraction: Float) = set(readShare + (1f - readShare) * fraction.coerceIn(0f, 1f))

        private fun ratio(done: Long, total: Long) = if (total <= 0L) 1f else (done.toFloat() / total).coerceIn(0f, 1f)

        private fun set(fraction: Float) {
            val percent = (fraction * 100).toInt()
            if (percent == lastPercent) return
            lastPercent = percent
            _operationProgress.value = fraction
        }
    }

    /** Ouvre la mesure d'une opération sur [trackIds] : barre à zéro, effectif et étendue relevés. */
    internal suspend fun beginOperation(trackIds: List<Long>, readShare: Float = 0.5f): OperationProgress {
        _operationProgress.value = 0f
        var points = 0L
        var span = 0L
        for (id in trackIds) {
            points += trackDao.countPointsAfter(id, 0L)
            val first = trackDao.getFirstPoint(id)?.id ?: continue
            val last = trackDao.getMaxPointId(id) ?: continue
            span += last - first + 1
        }
        com.example.util.DebugLog.d("Base", "Opération longue : $points points, étendue de $span identifiants")
        return OperationProgress(points, span, readShare)
    }

    internal suspend fun beginOperation(trackId: Long, readShare: Float = 0.5f) = beginOperation(listOf(trackId), readShare)

    fun resetOperationProgress() {
        _operationProgress.value = 0f
    }

    /** Pour les captures d'écran : une opération figée à [fraction]. */
    @androidx.annotation.VisibleForTesting
    fun showOperationProgressForTesting(fraction: Float?) {
        _operationProgress.value = fraction
    }

    /**
     * [TrackDao.copyPointRangeInto] par tranches successives de [COPY_CHUNK_IDS]
     * identifiants, pour faire avancer la barre pendant la recopie, que SQLite faisait
     * d'un seul tenant. Même résultat : les tranches se suivent dans l'ordre des
     * identifiants, chacune triée (`ORDER BY id`, invariant 5), dans la transaction de
     * l'appelant.
     */
    private suspend fun copyPointRangeChunked(
        progress: OperationProgress?,
        destinationId: Long,
        sourceId: Long,
        fromId: Long,
        untilId: Long
    ) {
        val firstId = trackDao.getFirstPoint(sourceId)?.id ?: return
        val start = maxOf(fromId, firstId)
        val end = if (untilId == Long.MAX_VALUE) (trackDao.getMaxPointId(sourceId) ?: return) + 1 else untilId
        var from = start
        while (from < end) {
            val until = if (end - from > copyChunkIds) from + copyChunkIds else end
            trackDao.copyPointRangeInto(destinationId, sourceId, from, until)
            progress?.copied(until - from)
            from = until
        }
    }

    suspend fun splitTrack(
        sourceTrackId: Long,
        mode: SplitMode,
        gapMillis: Long,
        baseName: String,
        deleteSource: Boolean
    ): List<Long> {
        com.example.util.DebugLog.d("Base", "splitTrack(sourceTrackId=$sourceTrackId, mode=$mode, gapMillis=$gapMillis, baseName=$baseName, deleteSource=$deleteSource)")
        val source = trackDao.getTrackById(sourceTrackId)
            ?: throw UserFacingArgumentException(R.string.err_track_not_found)
        if (source.isRecording) {
            throw UserFacingArgumentException(R.string.err_track_is_recording)
        }
        val progress = beginOperation(sourceTrackId)

        // --- 1. Repérage des coupures, en une passe ---

        val pieces = mutableListOf<PlannedPiece>()
        var accumulator = TrackStatsAccumulator()
        var pieceFromId = 0L
        var pieceStartTime = 0L
        var pieceEndTime = 0L
        var previous: TrackPoint? = null
        var afterId = 0L

        while (true) {
            val page = trackDao.getPointsPage(sourceTrackId, afterId, splitScanPageSize)
            if (page.isEmpty()) break
            afterId = page.last().id
            progress.read(page.size)

            for (point in page) {
                val prev = previous
                if (prev == null) {
                    // Tout premier point du parcours : il ouvre la première tranche.
                    pieceFromId = point.id
                    pieceStartTime = point.timestamp
                } else {
                    val startsNewPiece = when (mode) {
                        SplitMode.SEGMENT_BREAKS -> point.isDiscontinuous
                        SplitMode.TIME_GAP -> point.timestamp - prev.timestamp >= gapMillis
                    }
                    if (startsNewPiece) {
                        // La tranche courante s'arrête juste avant ce point : sa borne
                        // haute est exclusive, donc c'est l'identifiant de ce point.
                        pieces += PlannedPiece(
                            fromId = pieceFromId,
                            untilId = point.id,
                            startTime = pieceStartTime,
                            endTime = pieceEndTime,
                            stats = accumulator.result()
                        )
                        accumulator = TrackStatsAccumulator()
                        pieceFromId = point.id
                        pieceStartTime = point.timestamp
                    }
                }
                accumulator.add(point)
                pieceEndTime = point.timestamp
                previous = point
            }
        }

        if (previous == null) {
            throw UserFacingStateException(R.string.err_track_empty)
        }

        // Dernière tranche : elle va jusqu'au bout, d'où la borne haute maximale.
        pieces += PlannedPiece(
            fromId = pieceFromId,
            untilId = Long.MAX_VALUE,
            startTime = pieceStartTime,
            endTime = pieceEndTime,
            stats = accumulator.result()
        )

        if (pieces.size < 2) {
            throw UserFacingStateException(
                when (mode) {
                    SplitMode.SEGMENT_BREAKS -> R.string.err_split_single_segment
                    SplitMode.TIME_GAP -> R.string.err_split_no_gap
                }
            )
        }

        // --- 2. Écriture ---

        return database.withTransaction {
            val newTrackIds = mutableListOf<Long>()

            pieces.forEachIndexed { index, piece ->
                val stats = piece.stats
                val newTrackId = trackDao.insertTrack(
                    Track(
                        name = "$baseName (${index + 1})",
                        activityType = source.activityType,
                        startTime = piece.startTime,
                        endTime = piece.endTime,
                        totalDistance = stats.distanceMeters,
                        duration = stats.durationSec,
                        maxSpeed = stats.maxSpeedMps,
                        avgSpeed = stats.avgSpeedMps,
                        elevationGain = stats.elevationGain,
                        elevationLoss = stats.elevationLoss,
                        isRecording = false,
                        // La provenance ne change pas : un morceau de parcours importé
                        // reste importé, et reste rangé dans l'onglet où l'on avait
                        // l'habitude de trouver son parent.
                        isImported = source.isImported,
                        isMerged = source.isMerged,
                        // Affiché si l'original l'était et qu'il disparaît : les morceaux
                        // le remplacent à l'écran, sans rien allumer de plus. Gardé, il
                        // reste seul affiché, sans doublon superposé.
                        isSelectedForMap = source.isSelectedForMap && deleteSource,
                        // Les morceaux gardent l'apparence du parent, y compris la
                        // couleur choisie à la main s'il en avait une.
                        sourceColor = source.sourceColor,
                        displayColor = source.displayColor,
                        displayWidthDp = source.displayWidthDp
                    )
                )

                copyPointRangeChunked(
                    progress,
                    destinationId = newTrackId,
                    sourceId = sourceTrackId,
                    fromId = piece.fromId,
                    untilId = piece.untilId
                )
                trackDao.clearFirstPointDiscontinuity(newTrackId)

                newTrackIds += newTrackId
            }

            if (deleteSource) {
                // L\'original part à la corbeille, comme une suppression à la main.
                trackDao.moveToTrash(sourceTrackId, System.currentTimeMillis())
            }

            invalidatePointCaches(sourceTrackId)

            newTrackIds
        }
    }

    // ------------------------------------------------------------------
    // Retrait d'une portion choisie sur la carte
    // ------------------------------------------------------------------

    /**
     * Un aperçu de [trackId] pour le choix d'une portion à la main : au plus
     * [maxPoints] points, pris à pas régulier, plus le dernier et toutes les ruptures de
     * tronçon. Lu page par page, comme le reste : un parcours de plusieurs millions de
     * points passe. Ses identifiants sont ceux de la base, ce qui permet de désigner les
     * bornes de la portion sans relire le parcours.
     */
    suspend fun getPreviewPoints(trackId: Long, maxPoints: Int = 3_000): List<TrackPoint> {
        com.example.util.DebugLog.d("Base", "getPreviewPoints(trackId=$trackId, maxPoints=$maxPoints)")
        val total = trackDao.getTrackPointMeta(trackId)?.pointCount ?: 0
        if (total == 0) return emptyList()
        val stride = maxOf(1, (total + maxPoints - 1) / maxPoints)
        val preview = ArrayList<TrackPoint>(minOf(total, maxPoints + 1))
        var index = 0
        var last: TrackPoint? = null
        var afterId = 0L
        while (true) {
            val page = trackDao.getPointsPage(trackId, afterId, splitScanPageSize)
            if (page.isEmpty()) break
            afterId = page.last().id
            for (point in page) {
                // Un trou de plus de quinze secondes coupe le trait à l'affichage
                // (`buildSegmentsFromPoints`), mais l'échantillonnage en cache la preuve :
                // on garde les deux bords du trou, le second marqué comme rupture, sans quoi
                // l'aperçu tirerait un trait entre deux points que rien ne relie.
                val previous = last
                val gap = previous != null && !point.isDiscontinuous &&
                    previous.timestamp > 0L && point.timestamp > 0L &&
                    point.timestamp - previous.timestamp > previewGapMs
                if (gap) {
                    if (preview.lastOrNull()?.id != previous!!.id) preview += previous
                    preview += point.copy(isDiscontinuous = true)
                } else if (index % stride == 0 || point.isDiscontinuous) {
                    preview += point
                }
                last = point
                index++
            }
        }
        last?.let { if (preview.lastOrNull()?.id != it.id) preview += it }
        return preview
    }

    /**
     * Le détail de [trackId] dans la zone donnée, pour la carte du choix d'une portion :
     * zoomée sur un virage, elle doit montrer ses points, pas la silhouette de tout le
     * parcours — c'est ce qui faisait « couper » les virages en lignes droites.
     *
     * Au plus [maxPoints] points, à pas régulier ; les points qui suivent une sortie de
     * zone, un trou de temps ou une rupture ouvrent un tronçon, et ceux qui les précèdent
     * sont gardés, pour qu'aucun trait ne relie deux points que rien ne relie. Tant que la
     * zone contient trop de points pour être lue d'un coup ([maxPickerScan]), on retombe
     * sur l'aperçu du parcours entier.
     */
    suspend fun getPickerPoints(
        trackId: Long,
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        maxPoints: Int = 4_000
    ): List<TrackPoint> {
        com.example.util.DebugLog.d("Base", "getPickerPoints(trackId=$trackId, minLat=$minLat, maxLat=$maxLat, minLon=$minLon, maxLon=$maxLon, maxPoints=$maxPoints)")
        // La zone lue déborde l'écran d'une moitié de chaque côté, comme sur la carte
        // principale : un trait qui sort de l'écran doit rester dessiné jusqu'au bord.
        var latPad = (maxLat - minLat) / 2
        var lonPad = (maxLon - minLon) / 2
        var inside = trackDao.countPointsInBounds(trackId, minLat - latPad, maxLat + latPad, minLon - lonPad, maxLon + lonPad)
        // Zoomé au milieu d'un long segment — deux points de Google Earth à des centaines
        // de mètres l'un de l'autre —, la zone ne contient parfois aucun point alors que
        // le trait la traverse : le tracé disparaissait. On élargit jusqu'à trouver de
        // quoi le dessiner ; les voisins ajoutés plus bas font le reste.
        var widenings = 0
        while (inside == 0 && widenings < 6) {
            latPad = latPad * 3 + (maxLat - minLat)
            lonPad = lonPad * 3 + (maxLon - minLon)
            inside = trackDao.countPointsInBounds(trackId, minLat - latPad, maxLat + latPad, minLon - lonPad, maxLon + lonPad)
            widenings++
        }
        if (inside == 0) return emptyList()
        if (inside > maxPickerScan) return getPreviewPoints(trackId)
        val found = trackDao.getDetailPointsInBounds(
            trackId, 0L, 1L, minLat - latPad, maxLat + latPad, minLon - lonPad, maxLon + lonPad
        )
        // Chaque passage dans la zone reçoit le point qui le précède et celui qui le suit,
        // même hors zone : sans eux, le segment qui entre dans la zone ou en sort n'était
        // pas dessiné, et le tracé s'arrêtait net avant le bord.
        val byId = java.util.TreeMap<Long, TrackPoint>()
        found.forEach { byId[it.id] = it }
        var runs = 0
        for ((i, point) in found.withIndex()) {
            if (runs >= maxPickerRuns) break
            val opensRun = i == 0 || point.id != found[i - 1].id + 1
            val closesRun = i == found.lastIndex || found[i + 1].id != point.id + 1
            if (opensRun) {
                trackDao.getPointBefore(trackId, point.id)?.let { byId[it.id] = it }
                runs++
            }
            if (closesRun) trackDao.getPointsPage(trackId, point.id, 1).firstOrNull()?.let { byId[it.id] = it }
        }
        val raw = byId.values.toList()
        val marked = ArrayList<TrackPoint>(raw.size)
        for ((i, point) in raw.withIndex()) {
            val previous = raw.getOrNull(i - 1)
            val broken = previous != null && !point.isDiscontinuous && (
                point.id != previous.id + 1 ||
                    (previous.timestamp > 0L && point.timestamp > 0L &&
                        point.timestamp - previous.timestamp > previewGapMs)
                )
            marked += if (broken) point.copy(isDiscontinuous = true) else point
        }
        if (marked.size <= maxPoints) return marked
        val stride = (marked.size + maxPoints - 1) / maxPoints
        val sampled = ArrayList<TrackPoint>(maxPoints + 16)
        for ((i, point) in marked.withIndex()) {
            val startsRun = point.isDiscontinuous
            val endsRun = marked.getOrNull(i + 1)?.isDiscontinuous == true
            if (i % stride == 0 || startsRun || endsRun || i == marked.lastIndex) sampled += point
        }
        return sampled
    }

    /**
     * La borne exacte d'un appui en ([lat], [lon]) sur le tracé, cherchée parmi les vrais
     * points de [trackId] — la carte n'en montre parfois qu'un sur dix, et c'est sur le
     * tracé réel que l'on coupe. Null si le tracé passe à plus de [radiusMeters] de
     * l'appui : un appui à côté ne pose rien, plutôt qu'un repère au loin.
     *
     * Deux recherches, la plus proche l'emporte. Les vrais points autour de l'appui,
     * d'abord : c'est elle qui vise juste, même quand l'affichage, pas encore rechargé
     * après un zoom, ne montre qu'une silhouette — la borne « atterrissait ailleurs »,
     * sur le seul segment affiché. Puis les points compris entre [lowId] et [highId],
     * qui encadrent le segment affiché le plus proche : elle seule trouve un long
     * segment qui traverse l'appui sans qu'aucun de ses deux points en soit proche.
     */
    suspend fun findPortionBound(
        trackId: Long,
        lowId: Long?,
        highId: Long?,
        lat: Double,
        lon: Double,
        radiusMeters: Double
    ): com.example.util.PortionBound? {
        com.example.util.DebugLog.d("Base", "findPortionBound(trackId=$trackId, lowId=$lowId, highId=$highId, lat=$lat, lon=$lon, radiusMeters=$radiusMeters)")
        val candidates = ArrayList<com.example.util.PortionBound>(2)

        val latPad = radiusMeters / 111_320.0
        val lonPad = radiusMeters / (111_320.0 * kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(0.01))
        val near = trackDao.getDetailPointsInBounds(trackId, 0L, 1L, lat - latPad, lat + latPad, lon - lonPad, lon + lonPad)
        if (near.size <= maxBoundScan) {
            // Chaque point proche avec ses deux voisins, pour que les segments qui partent
            // de la zone comptent ; deux points qui ne se suivent pas ne forment pas un
            // segment, d'où la rupture posée entre eux.
            // Au-delà de quelques centaines de points proches (carte dézoomée), les voisins
            // ne changent plus rien à la visée : on s'épargne leurs lectures.
            val withNeighbours = near.size <= neighbourLookupLimit
            val byId = java.util.TreeMap<Long, TrackPoint>()
            for (point in near) {
                byId[point.id] = point
                if (withNeighbours) {
                    trackDao.getPointBefore(trackId, point.id)?.let { byId[it.id] = it }
                    trackDao.getPointsPage(trackId, point.id, 1).firstOrNull()?.let { byId[it.id] = it }
                }
            }
            val ordered = ArrayList<TrackPoint>(byId.size)
            var previous: TrackPoint? = null
            for (point in byId.values) {
                val adjacent = previous != null && (point.id == previous.id + 1 ||
                    (withNeighbours && nextIdAfter(trackId, previous.id) == point.id))
                ordered += if (previous != null && !adjacent) point.copy(isDiscontinuous = true) else point
                previous = point
            }
            com.example.util.PortionBound.nearest(ordered, lat, lon)?.let { candidates += it }
        }

        if (lowId != null && highId != null) {
            val real = ArrayList<TrackPoint>()
            var afterId = minOf(lowId, highId) - 1
            val last = maxOf(lowId, highId)
            scan@ while (real.size < maxBoundScan) {
                val page = trackDao.getPointsPage(trackId, afterId, splitScanPageSize)
                if (page.isEmpty()) break
                afterId = page.last().id
                for (point in page) {
                    if (point.id > last) break@scan
                    real += point
                }
            }
            com.example.util.PortionBound.nearest(real, lat, lon)?.let { candidates += it }
        }

        val distance = FloatArray(1)
        fun metersTo(bound: com.example.util.PortionBound): Double {
            android.location.Location.distanceBetween(lat, lon, bound.point.latitude, bound.point.longitude, distance)
            return distance[0].toDouble()
        }
        return candidates.minByOrNull(::metersTo)?.takeIf { metersTo(it) <= radiusMeters }
    }

    private suspend fun nextIdAfter(trackId: Long, id: Long): Long? =
        trackDao.getPointsPage(trackId, id, 1).firstOrNull()?.id

    /** Distance parcourue entre deux bornes d'un parcours, ruptures de tronçon exclues. */
    suspend fun measurePortion(
        trackId: Long,
        from: com.example.util.PortionBound,
        to: com.example.util.PortionBound
    ): Double {
        com.example.util.DebugLog.d("Base", "measurePortion(trackId=$trackId, from=$from, to=$to)")
        val low = if (from <= to) from else to
        val high = if (from <= to) to else from
        var total = 0.0
        var previous: TrackPoint = low.point
        val result = FloatArray(1)
        fun walk(point: TrackPoint) {
            if (!point.isDiscontinuous) {
                android.location.Location.distanceBetween(
                    previous.latitude, previous.longitude, point.latitude, point.longitude, result
                )
                total += result[0]
            }
            previous = point
        }
        var afterId = low.beforeId
        scan@ while (true) {
            val page = trackDao.getPointsPage(trackId, afterId, splitScanPageSize)
            if (page.isEmpty()) break
            afterId = page.last().id
            for (point in page) {
                if (point.id >= high.afterId) break@scan
                walk(point)
            }
        }
        walk(if (high.isVertex) high.point else high.point.copy(isDiscontinuous = false))
        return total
    }

    /**
     * Retire de [sourceTrackId] la portion comprise entre deux bornes choisies sur la
     * carte, et crée un seul parcours : ce qui précède, puis ce qui suit.
     *
     * Chaque borne garde sa place exacte (voir [com.example.util.PortionBound]) : le
     * tracé d'avant s'arrête sur le début, celui d'après repart de la fin, au besoin par
     * un point fabriqué au milieu d'un segment. Une borne posée sur le tout premier
     * point, ou sur le tout dernier, ne laisse rien de ce côté.
     *
     * Même lecture unique page par page que le découpage, mêmes statistiques cumulées au
     * passage, même transaction finale où SQLite recopie les tranches réelles
     * (`copyPointRangeInto`, invariant 5). Le parcours d'origine n'est jamais modifié,
     * et n'est supprimé que si [deleteSource] le demande.
     */
    suspend fun cutPortion(
        sourceTrackId: Long,
        from: com.example.util.PortionBound,
        to: com.example.util.PortionBound,
        baseName: String,
        deleteSource: Boolean
    ): List<Long> {
        if (from.compareTo(to) == 0) throw UserFacingStateException(R.string.err_cut_everything)
        val low = if (from < to) from else to
        val high = if (from < to) to else from
        return cutPortion(sourceTrackId, listOf(com.example.util.CutPiece(low, high)), baseName, deleteSource)
    }

    /**
     * Retire de [sourceTrackId] les morceaux [pieces] (voir [planCut]) et crée un seul
     * parcours avec tout le reste, dans l'ordre. Chaque morceau est remplacé par ses
     * bornes : la borne de début termine ce qui précède, celle de fin ouvre un tronçon
     * neuf (aucun trait ni distance à travers le trou). Une borne posée sur le bout d'un
     * tronçon ne laisse pas de point seul de ce côté.
     */
    suspend fun cutPortion(
        sourceTrackId: Long,
        pieces: List<com.example.util.CutPiece>,
        baseName: String,
        deleteSource: Boolean
    ): List<Long> {
        com.example.util.DebugLog.d("Base", "cutPortion(sourceTrackId=$sourceTrackId, pieces=$pieces, baseName=$baseName, deleteSource=$deleteSource)")
        val source = trackDao.getTrackById(sourceTrackId)
            ?: throw UserFacingArgumentException(R.string.err_track_not_found)
        if (isBeingRecorded(source)) {
            throw UserFacingArgumentException(R.string.err_track_is_recording)
        }
        if (pieces.isEmpty()) throw UserFacingStateException(R.string.err_cut_everything)
        val sorted = pieces.sortedBy { it.zoneStart }
        val progress = beginOperation(sourceTrackId)

        // Ce qu'il faudra écrire, dans l'ordre : des tranches de points gardés, que SQLite
        // recopiera (invariant 5), et les bornes, insérées entre elles.
        val steps = ArrayList<Any>()
        val stats = TrackStatsAccumulator()
        var keptCount = 0
        var startTime = 0L
        var endTime = 0L
        fun keep(point: TrackPoint) {
            if (keptCount == 0) startTime = point.timestamp
            endTime = point.timestamp
            stats.add(point)
            keptCount++
        }
        var copyFrom: Long? = null
        var next = 0
        var open: com.example.util.CutPiece? = null

        fun enter(piece: com.example.util.CutPiece, at: Long) {
            copyFrom?.let { steps.add(it until at) }
            copyFrom = null
            val lowBound = piece.low ?: return
            // Un point existant qui ouvre un tronçon ne resterait seul de son côté : il
            // part avec le morceau (le père de l'auteur gardait un point isolé en coupant
            // depuis le début d'un tracé).
            val alone = lowBound.isVertex && (keptCount == 0 || lowBound.point.isDiscontinuous)
            if (!alone) {
                val point = lowBound.point.copy(isDiscontinuous = lowBound.isVertex && lowBound.point.isDiscontinuous)
                steps.add(point)
                keep(point)
            }
        }
        fun leave(piece: com.example.util.CutPiece, after: TrackPoint?) {
            val highBound = piece.high ?: return
            // Le dernier point d'un tronçon resterait seul lui aussi : il part.
            if (highBound.isVertex && (after == null || after.isDiscontinuous)) return
            val resumed = if (highBound.isVertex || after == null) highBound.point else highBound.point.copy(
                speed = after.speed,
                segmentColor = after.segmentColor,
                placemarkId = after.placemarkId
            )
            val point = resumed.copy(isDiscontinuous = keptCount > 0)
            steps.add(point)
            keep(point)
        }

        var afterId = 0L
        while (true) {
            val page = trackDao.getPointsPage(sourceTrackId, afterId, splitScanPageSize)
            if (page.isEmpty()) break
            afterId = page.last().id
            progress.read(page.size)
            for (point in page) {
                open?.let { piece ->
                    if (point.id <= piece.zoneEnd) return@let
                    leave(piece, point)
                    open = null
                    next++
                }
                if (open != null) continue
                val piece = sorted.getOrNull(next)
                if (piece != null && point.id >= piece.zoneStart) {
                    enter(piece, point.id)
                    if (point.id <= piece.zoneEnd) {
                        open = piece
                        continue
                    }
                    // Morceau vide (deux bornes dans un même segment) : on en ressort aussitôt.
                    leave(piece, point)
                    next++
                }
                if (copyFrom == null) copyFrom = point.id
                keep(point)
            }
        }
        open?.let { leave(it, null) }
        copyFrom?.let { steps.add(it until Long.MAX_VALUE) }
        if (keptCount < 2) throw UserFacingStateException(R.string.err_cut_everything)

        return database.withTransaction {
            val result = stats.result()
            val newTrackId = trackDao.insertTrack(
                Track(
                    name = baseName,
                    activityType = source.activityType,
                    startTime = startTime,
                    endTime = endTime,
                    totalDistance = result.distanceMeters,
                    duration = result.durationSec,
                    maxSpeed = result.maxSpeedMps,
                    avgSpeed = result.avgSpeedMps,
                    elevationGain = result.elevationGain,
                    elevationLoss = result.elevationLoss,
                    isRecording = false,
                    // Même héritage que le découpage, affichage sur la carte compris :
                    // le parcours qui remplace l'original reste visible comme lui.
                    isImported = source.isImported,
                    isMerged = source.isMerged,
                    isSelectedForMap = source.isSelectedForMap && deleteSource,
                    sourceColor = source.sourceColor,
                    displayColor = source.displayColor,
                    displayWidthDp = source.displayWidthDp
                )
            )
            for (step in steps) {
                if (step is LongRange) {
                    copyPointRangeChunked(
                        progress,
                        destinationId = newTrackId,
                        sourceId = sourceTrackId,
                        fromId = step.first,
                        untilId = if (step.last == Long.MAX_VALUE - 1) Long.MAX_VALUE else step.last + 1
                    )
                } else {
                    trackDao.insertTrackPoint((step as TrackPoint).copy(id = 0, trackId = newTrackId))
                }
            }
            // Le tout premier point n'a pas de tronçon à ouvrir (voir le découpage).
            trackDao.clearFirstPointDiscontinuity(newTrackId)
            if (deleteSource) {
                // L'original part à la corbeille, comme une suppression à la main.
                trackDao.moveToTrash(sourceTrackId, System.currentTimeMillis())
            }
            invalidatePointCaches(sourceTrackId)
            listOf(newTrackId)
        }
    }

    /**
     * Les morceaux à retirer entre deux appuis de « Découper > Sur la carte ».
     *
     * Sur un même tracé, c'est tout ce qui est entre les deux, comme toujours. Sur deux
     * tracés différents, la règle demandée par l'auteur (« ça supprime ce qu'il y a entre
     * les deux points, mais ça reste deux traces différentes ») : sur chacun, seulement
     * la partie qui va de l'appui au bout qui rejoint l'autre tracé — les deux bouts les
     * plus proches l'un de l'autre. Les tracés rangés entre eux dans le fichier restent
     * intacts : retirer tout ce qui séparait les deux appuis dans l'ordre du fichier
     * pouvait emporter des dizaines de tracés, sans un mot.
     */
    suspend fun planCut(
        trackId: Long,
        from: com.example.util.PortionBound,
        to: com.example.util.PortionBound
    ): List<com.example.util.CutPiece> {
        com.example.util.DebugLog.d("Base", "planCut(trackId=$trackId, from=$from, to=$to)")
        val low = if (from < to) from else to
        val high = if (from < to) to else from
        if (low.point.placemarkId == high.point.placemarkId) return listOf(com.example.util.CutPiece(low, high))
        val lowLine = segmentEnds(trackId, low.beforeId) ?: return listOf(com.example.util.CutPiece(low, high))
        val highLine = segmentEnds(trackId, high.beforeId) ?: return listOf(com.example.util.CutPiece(low, high))
        fun meters(a: TrackPoint, b: TrackPoint): Float {
            val result = FloatArray(1)
            android.location.Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, result)
            return result[0]
        }
        // Les deux bouts qui se rejoignent : la paire la plus proche.
        val joints = listOf(
            Triple(false, false, meters(lowLine.first, highLine.first)),
            Triple(false, true, meters(lowLine.first, highLine.second)),
            Triple(true, false, meters(lowLine.second, highLine.first)),
            Triple(true, true, meters(lowLine.second, highLine.second))
        ).minBy { it.third }
        fun piece(bound: com.example.util.PortionBound, line: Pair<TrackPoint, TrackPoint>, towardEnd: Boolean) =
            if (towardEnd) com.example.util.CutPiece(bound, null, line.first.id, line.second.id)
            else com.example.util.CutPiece(null, bound, line.first.id, line.second.id)
        return listOf(piece(low, lowLine, joints.first), piece(high, highLine, joints.second))
            .sortedBy { it.zoneStart }
            .also { com.example.util.DebugLog.d("Base", "planCut : deux tracés, morceaux $it") }
    }

    /** Longueur des morceaux [pieces], en mètres (voir [planCut]). */
    suspend fun measurePortion(trackId: Long, pieces: List<com.example.util.CutPiece>): Double {
        var total = 0.0
        val result = FloatArray(1)
        for (piece in pieces) {
            var previous: TrackPoint? = piece.low?.point
            fun walk(point: TrackPoint) {
                val from = previous
                if (from != null && !point.isDiscontinuous) {
                    android.location.Location.distanceBetween(from.latitude, from.longitude, point.latitude, point.longitude, result)
                    total += result[0]
                }
                previous = point
            }
            var afterId = piece.low?.beforeId ?: (piece.firstId - 1)
            scan@ while (true) {
                val page = trackDao.getPointsPage(trackId, afterId, splitScanPageSize)
                if (page.isEmpty()) break
                afterId = page.last().id
                for (point in page) {
                    if (point.id > piece.zoneEnd || (piece.high != null && point.id >= piece.high.afterId)) break@scan
                    walk(point)
                }
            }
            piece.high?.let { walk(if (it.isVertex) it.point else it.point.copy(isDiscontinuous = false)) }
        }
        return total
    }

    // ------------------------------------------------------------------
    // Supprimer un tronçon d'un appui prolongé sur la carte
    // ------------------------------------------------------------------

    /**
     * Un tronçon d'un parcours : les points d'une rupture (`isDiscontinuous`) à la
     * suivante. Pour un KML importé, c'est un tracé de Google Earth — un pays, une
     * étape ; pour un enregistrement, ce qui sépare deux pauses.
     */
    data class TrackSegment(
        val trackId: Long,
        val first: TrackPoint,
        val last: TrackPoint,
        /** Dernier point du tronçon précédent, null pour le premier tronçon. */
        val before: TrackPoint?,
        /** Premier point du tronçon suivant, null pour le dernier. */
        val after: TrackPoint?,
        val distanceMeters: Double,
        /** Nom du tracé KML d'origine, quand le fichier en donnait un. */
        val name: String?
    )

    /** Le tronçon de [trackId] qui contient le point [pointId], ou null. */
    suspend fun findSegment(trackId: Long, pointId: Long): TrackSegment? {
        com.example.util.DebugLog.d("Base", "findSegment(trackId=$trackId, pointId=$pointId)")
        var first: TrackPoint? = null
        var before: TrackPoint? = null
        var previous: TrackPoint? = null
        var distance = 0.0
        var found = false
        val result = FloatArray(1)
        var afterId = 0L
        while (true) {
            val page = trackDao.getPointsPage(trackId, afterId, splitScanPageSize)
            if (page.isEmpty()) break
            afterId = page.last().id
            for (point in page) {
                val opens = first == null || point.isDiscontinuous
                if (opens) {
                    if (found) return segmentOf(trackId, first!!, previous!!, before, point, distance)
                    before = previous
                    first = point
                    distance = 0.0
                } else {
                    val last = previous!!
                    android.location.Location.distanceBetween(
                        last.latitude, last.longitude, point.latitude, point.longitude, result
                    )
                    distance += result[0]
                }
                if (point.id == pointId) found = true
                previous = point
            }
        }
        if (!found) return null
        return segmentOf(trackId, first!!, previous!!, before, null, distance)
    }

    private suspend fun segmentOf(
        trackId: Long,
        first: TrackPoint,
        last: TrackPoint,
        before: TrackPoint?,
        after: TrackPoint?,
        distance: Double
    ): TrackSegment {
        com.example.util.DebugLog.d("Base", "segmentOf(trackId=$trackId, first=$first, last=$last, before=$before, after=$after, distance=$distance)")
        val name = first.placemarkId?.let { getPlacemarks(trackId)[it]?.name }
        return TrackSegment(trackId, first, last, before, after, distance, name)
    }

    /**
     * Retire [segment] de son parcours. Comme le retrait d'une portion choisie sur la
     * carte, dont c'est un cas particulier ([cutPortion]) : un parcours neuf, du même
     * nom, et l'original à la corbeille, d'où il se restaure. Le parcours neuf reste
     * affiché sur la carte si l'original l'était : c'est là qu'on vient de le toucher.
     */
    suspend fun removeSegment(segment: TrackSegment): Long {
        com.example.util.DebugLog.d("Base", "removeSegment(segment=$segment)")
        if (segment.before == null && segment.after == null) {
            throw UserFacingStateException(R.string.err_segment_only)
        }
        val source = trackDao.getTrackById(segment.trackId)
            ?: throw UserFacingArgumentException(R.string.err_track_not_found)
        // Les bornes gardées par cutPortion sont les points qui encadrent le tronçon :
        // tout le tronçon disparaît, ses voisins restent. Au bout du parcours, la borne
        // posée sur le premier ou le dernier point ne laisse rien de ce côté.
        val from = com.example.util.PortionBound.at(segment.before ?: segment.first)
        val to = com.example.util.PortionBound.at(segment.after ?: segment.last)
        return cutPortion(segment.trackId, from, to, source.name, deleteSource = true).single()
    }

    // ------------------------------------------------------------------
    // Prolongement dessiné à la main
    // ------------------------------------------------------------------

    /** Le premier et le dernier point du tronçon qui contient le point [pointId]. */
    private suspend fun segmentEnds(trackId: Long, pointId: Long): Pair<TrackPoint, TrackPoint>? {
        val first = trackDao.getSegmentOpening(trackId, pointId) ?: trackDao.getFirstPoint(trackId) ?: return null
        val last = trackDao.getNextBreakId(trackId, pointId)?.let { trackDao.getPointBefore(trackId, it) }
            ?: trackDao.getLastPoint(trackId) ?: return null
        return first to last
    }

    /**
     * Le point d'où prolonger [trackId], choisi d'un appui en ([lat], [lon]) : la borne de
     * [findPortionBound], rabattue sur le bout de son tronçon quand l'appui tombe à moins
     * de [radiusMeters] de ce bout — la tolérance d'un appui sur le tracé.
     *
     * Sans ce rabattement, viser le bout d'un tracé au doigt tombait le plus souvent un
     * peu avant lui, sur le dernier segment : le point choisi n'était plus un bout, et le
     * prolongement devenait une branche, ressortie dans Google Earth en multi-géométrie
     * (rapporté par le père de l'auteur : « l'outil prolonger ne prolonge pas mais crée
     * une nouvelle portion »).
     */
    suspend fun findExtendAnchor(
        trackId: Long,
        lowId: Long?,
        highId: Long?,
        lat: Double,
        lon: Double,
        radiusMeters: Double
    ): com.example.util.PortionBound? {
        com.example.util.DebugLog.d("Base", "findExtendAnchor(trackId=$trackId, lat=$lat, lon=$lon, radiusMeters=$radiusMeters)")
        val bound = findPortionBound(trackId, lowId, highId, lat, lon, radiusMeters) ?: return null
        val (first, last) = segmentEnds(trackId, bound.beforeId) ?: return bound
        if (bound.isVertex && (bound.point.id == first.id || bound.point.id == last.id)) return bound
        val distance = FloatArray(1)
        fun metersTo(point: TrackPoint): Double {
            android.location.Location.distanceBetween(lat, lon, point.latitude, point.longitude, distance)
            return distance[0].toDouble()
        }
        val toLast = metersTo(last)
        val toFirst = metersTo(first)
        return when {
            toLast <= radiusMeters && toLast <= toFirst -> com.example.util.PortionBound.at(last)
            toFirst <= radiusMeters -> com.example.util.PortionBound.at(first)
            else -> bound
        }.also { if (it !== bound) com.example.util.DebugLog.d("Base", "findExtendAnchor : rabattu sur le bout du tronçon, point #${it.point.id}") }
    }

    /**
     * Prolonge [sourceTrackId] depuis un point choisi sur le tracé, même en plein milieu
     * — demandé par le père de l'auteur.
     *
     * Posé sur le premier ou le dernier point d'un **tronçon** — un tracé d'un fichier
     * Google Earth, ou ce qui sépare deux pauses —, c'est ce tronçon qui s'allonge, à sa
     * place dans le parcours ([extendTrack]). Seuls les bouts du parcours entier
     * comptaient jusque-là : prolonger « Belgique » au milieu d'un fichier « Mes traces »
     * faisait une branche, ressortie en second tracé « Belgique » au bout du fichier.
     *
     * Ailleurs, le tracé dessiné est une **branche** : un tronçon neuf, qui part du point
     * choisi (recopié, rupture comprise : aucun trait ne le relie au point d'avant). Le
     * reste du parcours ne bouge pas. Sur un tracé d'un fichier Google Earth, la branche
     * est rangée **juste après la fin de ce tracé**, dont elle devient une ligne de plus :
     * ajoutée à la fin du parcours, elle rouvrait le dossier du tracé tout en bas du
     * fichier exporté (rapporté par le père de l'auteur après la 2.6.2). Ses heures
     * suivent celles du tracé, resserrées s'il le faut avant le tracé suivant, pour que le
     * temps ne recule jamais d'un point au suivant.
     */
    suspend fun extendFromPoint(
        sourceTrackId: Long,
        from: com.example.util.PortionBound,
        taps: List<Pair<Double, Double>>,
        newName: String,
        deleteSource: Boolean
    ): Long {
        com.example.util.DebugLog.d("Base", "extendFromPoint(sourceTrackId=$sourceTrackId, from=$from, taps=${taps.size} éléments, newName=$newName, deleteSource=$deleteSource)")
        val last = trackDao.getLastPoint(sourceTrackId)
            ?: throw UserFacingStateException(R.string.err_extend_empty_track)
        if (from.isVertex) {
            val (segmentFirst, segmentLast) = segmentEnds(sourceTrackId, from.point.id)
                ?: throw UserFacingStateException(R.string.err_extend_empty_track)
            if (from.point.id == segmentLast.id) return extendTrack(sourceTrackId, taps, true, newName, deleteSource, anchorId = segmentLast.id)
            if (from.point.id == segmentFirst.id) return extendTrack(sourceTrackId, taps, false, newName, deleteSource, anchorId = segmentFirst.id)
        }
        val source = trackDao.getTrackById(sourceTrackId)
            ?: throw UserFacingArgumentException(R.string.err_track_not_found)
        if (isBeingRecorded(source)) {
            throw UserFacingArgumentException(R.string.err_track_is_recording)
        }
        if (taps.isEmpty()) throw UserFacingArgumentException(R.string.err_extend_empty)

        val progress = beginOperation(sourceTrackId)
        // La fin du tracé KML qui porte le point choisi : la branche se range juste après.
        val traceEnd = from.point.placemarkId
            ?.let { trackDao.getLastPointOfPlacemark(sourceTrackId, it) }
            ?.takeIf { it.id != last.id }
        val after = traceEnd ?: last
        val branchStart = from.point.copy(id = 0, isDiscontinuous = true, timestamp = after.timestamp + 1_000L)
        val built = listOf(branchStart) + TrackExtender.build(
            anchor = branchStart,
            taps = taps,
            speedMps = TrackExtender.speedFor(source.avgSpeed),
            forward = true,
            trackId = 0L
        )
        val branch = traceEnd?.let { end ->
            fitBetween(built, end, trackDao.getPointsPage(sourceTrackId, end.id, 1).firstOrNull(), forward = true)
        } ?: built
        val stats = TrackStatsAccumulator()
        var afterId = 0L
        while (true) {
            val page = trackDao.getPointsPage(sourceTrackId, afterId, splitScanPageSize)
            if (page.isEmpty()) break
            afterId = page.last().id
            progress.read(page.size)
            for (point in page) {
                stats.add(point)
                if (point.id == after.id) branch.forEach(stats::add)
            }
        }
        val result = stats.result()
        val added = branch

        return database.withTransaction {
            val newTrackId = trackDao.insertTrack(
                Track(
                    name = newName,
                    activityType = source.activityType,
                    startTime = source.startTime,
                    endTime = maxOf(last.timestamp, added.last().timestamp),
                    totalDistance = result.distanceMeters,
                    duration = result.durationSec,
                    maxSpeed = result.maxSpeedMps,
                    avgSpeed = result.avgSpeedMps,
                    elevationGain = result.elevationGain,
                    elevationLoss = result.elevationLoss,
                    isRecording = false,
                    isImported = source.isImported,
                    isMerged = source.isMerged,
                    isSelectedForMap = source.isSelectedForMap && deleteSource,
                    sourceColor = source.sourceColor,
                    displayColor = source.displayColor,
                    displayWidthDp = source.displayWidthDp
                )
            )
            copyPointRangeChunked(progress, newTrackId, sourceTrackId, 0L, after.id + 1)
            trackDao.insertTrackPoints(branch.map { it.copy(trackId = newTrackId) })
            if (traceEnd != null) copyPointRangeChunked(progress, newTrackId, sourceTrackId, after.id + 1, Long.MAX_VALUE)
            trackDao.clearFirstPointDiscontinuity(newTrackId)
            if (deleteSource) {
                trackDao.moveToTrash(sourceTrackId, System.currentTimeMillis())
            }
            invalidatePointCaches(sourceTrackId)
            newTrackId
        }
    }

    /** Le point par lequel [trackId] se prolonge : son dernier, ou son premier. */
    suspend fun getEndPoint(trackId: Long, atEnd: Boolean): TrackPoint? =
        if (atEnd) trackDao.getLastPoint(trackId) else trackDao.getFirstPoint(trackId)

    /**
     * Crée une copie de [sourceTrackId] prolongée par un tracé dessiné sur la carte :
     * [taps] (latitude, longitude), à partir de son dernier point avec [atEnd], de son
     * premier sinon — ou, avec [anchorId], du bout d'un tronçon : son dernier point avec
     * [atEnd], son premier sinon. Les points du prolongement viennent de
     * [TrackExtender], à l'allure moyenne du parcours.
     *
     * Le prolongement est raccordé sans rupture, **à sa place dans le parcours** : juste
     * après le bout prolongé, ou juste avant. C'est ce qui fait ressortir dans Google
     * Earth le même tracé, plus long — et non un second tracé du même nom au bout du
     * fichier. Prolongé par le début, l'ancien premier point du tronçon — qui l'ouvrait,
     * donc portait la marque de rupture — la passe au premier point ajouté, sans quoi le
     * trait s'interromprait au raccord.
     *
     * Au milieu du parcours, les heures du prolongement sont **resserrées** dans le
     * temps qui sépare le bout prolongé du tronçon voisin, s'il le faut : le temps ne
     * recule jamais d'un point au suivant (un GPX exporté le veut, et le nettoyage juge
     * chaque point sur les secondes qui l'entourent). Les vitesses portées par les points,
     * qui font les statistiques, restent celles de l'allure choisie.
     *
     * Même écriture que le découpage : une lecture page par page pour les statistiques,
     * puis une transaction unique où SQLite recopie les points d'origine
     * (`copyPointRangeInto`, invariant 5) de part et d'autre des points fabriqués. Le
     * parcours d'origine n'est supprimé que si [deleteSource] le demande.
     */
    suspend fun extendTrack(
        sourceTrackId: Long,
        taps: List<Pair<Double, Double>>,
        atEnd: Boolean,
        newName: String,
        deleteSource: Boolean,
        anchorId: Long? = null
    ): Long {
        com.example.util.DebugLog.d("Base", "extendTrack(sourceTrackId=$sourceTrackId, taps=${taps.size} éléments, atEnd=$atEnd, newName=$newName, deleteSource=$deleteSource, anchorId=$anchorId)")
        val source = trackDao.getTrackById(sourceTrackId)
            ?: throw UserFacingArgumentException(R.string.err_track_not_found)
        if (isBeingRecorded(source)) {
            throw UserFacingArgumentException(R.string.err_track_is_recording)
        }
        if (taps.isEmpty()) throw UserFacingArgumentException(R.string.err_extend_empty)
        val anchor = (if (anchorId != null) trackDao.getPointsPage(sourceTrackId, anchorId - 1, 1).firstOrNull()?.takeIf { it.id == anchorId }
            else getEndPoint(sourceTrackId, atEnd))
            ?: throw UserFacingStateException(R.string.err_extend_empty_track)
        // Le point d'à côté, de l'autre côté du raccord : le tronçon suivant (ou
        // précédent), null au bout du parcours.
        val neighbour = if (atEnd) trackDao.getPointsPage(sourceTrackId, anchor.id, 1).firstOrNull()
            else trackDao.getPointBefore(sourceTrackId, anchor.id)
        val built = TrackExtender.build(
            anchor = anchor,
            taps = taps,
            speedMps = TrackExtender.speedFor(source.avgSpeed),
            forward = atEnd,
            trackId = 0L
        )
        val added = fitBetween(built, anchor, neighbour, atEnd)
            // Prolongé par le début, le premier point ajouté ouvre le tronçon à la place
            // de l'ancien premier point.
            .mapIndexed { i, point -> if (!atEnd && i == 0) point.copy(isDiscontinuous = anchor.isDiscontinuous) else point }

        val progress = beginOperation(sourceTrackId)
        val stats = TrackStatsAccumulator()
        var afterId = 0L
        while (true) {
            val page = trackDao.getPointsPage(sourceTrackId, afterId, splitScanPageSize)
            if (page.isEmpty()) break
            afterId = page.last().id
            progress.read(page.size)
            for (point in page) {
                if (point.id == anchor.id && !atEnd) {
                    added.forEach(stats::add)
                    stats.add(point.copy(isDiscontinuous = false))
                } else {
                    stats.add(point)
                }
                if (point.id == anchor.id && atEnd) added.forEach(stats::add)
            }
        }
        val result = stats.result()
        val startTime = minOf(source.startTime, added.first().timestamp)
        val endTime = maxOf(source.endTime, source.startTime, added.last().timestamp)

        return database.withTransaction {
            val newTrackId = trackDao.insertTrack(
                Track(
                    name = newName,
                    activityType = source.activityType,
                    startTime = startTime,
                    endTime = endTime,
                    totalDistance = result.distanceMeters,
                    duration = result.durationSec,
                    maxSpeed = result.maxSpeedMps,
                    avgSpeed = result.avgSpeedMps,
                    elevationGain = result.elevationGain,
                    elevationLoss = result.elevationLoss,
                    isRecording = false,
                    // Même héritage que le découpage, affichage sur la carte compris.
                    isImported = source.isImported,
                    isMerged = source.isMerged,
                    isSelectedForMap = source.isSelectedForMap && deleteSource,
                    sourceColor = source.sourceColor,
                    displayColor = source.displayColor,
                    displayWidthDp = source.displayWidthDp
                )
            )
            val fabricated = added.map { it.copy(trackId = newTrackId) }
            if (atEnd) {
                copyPointRangeChunked(progress, newTrackId, sourceTrackId, 0L, anchor.id + 1)
                trackDao.insertTrackPoints(fabricated)
                copyPointRangeChunked(progress, newTrackId, sourceTrackId, anchor.id + 1, Long.MAX_VALUE)
            } else {
                copyPointRangeChunked(progress, newTrackId, sourceTrackId, 0L, anchor.id)
                trackDao.insertTrackPoints(fabricated)
                val lastAddedId = trackDao.getMaxPointId(newTrackId) ?: 0L
                copyPointRangeChunked(progress, newTrackId, sourceTrackId, anchor.id, Long.MAX_VALUE)
                trackDao.clearFirstPointAfterDiscontinuity(newTrackId, lastAddedId)
            }
            trackDao.clearFirstPointDiscontinuity(newTrackId)
            if (deleteSource) {
                // L\'original part à la corbeille, comme une suppression à la main.
                trackDao.moveToTrash(sourceTrackId, System.currentTimeMillis())
            }
            invalidatePointCaches(sourceTrackId)
            newTrackId
        }
    }

    /**
     * Les heures de [points], prolongement de [anchor], resserrées s'il le faut pour tenir
     * avant [neighbour] (après lui si l'on prolonge par le début, [forward] faux) : le
     * temps ne doit jamais reculer d'un point au suivant. Inchangées au bout du parcours,
     * ou quand le voisin n'est pas dans l'ordre attendu.
     */
    private fun fitBetween(points: List<TrackPoint>, anchor: TrackPoint, neighbour: TrackPoint?, forward: Boolean): List<TrackPoint> {
        if (neighbour == null || points.isEmpty()) return points
        val room = if (forward) neighbour.timestamp - anchor.timestamp else anchor.timestamp - neighbour.timestamp
        if (room <= 1L) return points
        val needed = if (forward) points.last().timestamp - anchor.timestamp else anchor.timestamp - points.first().timestamp
        if (needed < room) return points
        // Strictement entre le bout et son voisin.
        val scale = (room - 1).toDouble() / needed
        return points.map { point ->
            val offset = kotlin.math.abs(point.timestamp - anchor.timestamp)
            val squeezed = (offset * scale).toLong().coerceAtLeast(1L)
            point.copy(timestamp = if (forward) anchor.timestamp + squeezed else anchor.timestamp - squeezed)
        }
    }

    // ------------------------------------------------------------------
    // Nettoyage : chaque arrêt réduit à un point
    // ------------------------------------------------------------------

    /** Résultat de [removeStationaryPoints] : le parcours créé et ce qui a été écarté. */
    data class StationaryCleanup(
        val newTrackId: Long,
        val removedPoints: Int,
        val stops: Int
    )

    /**
     * Crée une copie de [sourceTrackId] où chaque arrêt d'au moins [minStopSeconds]
     * secondes — un gribouillis de bruit GPS au même endroit — est réduit à un point,
     * sans rupture de tracé. Hors des arrêts, tous les points restent : le tracé garde
     * sa forme. La détection, et l'histoire de ses deux premières versions ratées, sont
     * dans [StopCollapser].
     *
     * Contrairement au découpage, les points gardés ne forment pas une tranche : SQLite
     * ne peut donc pas les recopier d'un seul `INSERT … SELECT`. Ils passent par la
     * mémoire, une page à la fois, et sont écrits au fur et à mesure. Chaque page est
     * une écriture courte, comme à l'import : une transaction unique autour de toute la
     * copie verrouillerait la base en écriture, et un enregistrement en cours avec
     * elle. L'atomicité est rétablie de la même façon : la nouvelle ligne porte
     * [Track.IMPORT_PLACEHOLDER_START_TIME] jusqu'à la fin, ce qui la cache de
     * l'historique, un échec la supprime, et [cleanupInterruptedImports] rattrape celle
     * d'un processus tué en route.
     *
     * Le parcours d'origine n'est jamais modifié, et n'est supprimé que si
     * [deleteSource] le demande. Lève une exception si le parcours est introuvable ou
     * en cours d'enregistrement, s'il n'a aucun arrêt, ou s'il resterait moins de
     * deux points.
     */
    suspend fun removeStationaryPoints(
        sourceTrackId: Long,
        minStopSeconds: Int,
        newName: String,
        deleteSource: Boolean
    ): StationaryCleanup {
        com.example.util.DebugLog.d("Base", "removeStationaryPoints(sourceTrackId=$sourceTrackId, minStopSeconds=$minStopSeconds, newName=$newName, deleteSource=$deleteSource)")
        val source = trackDao.getTrackById(sourceTrackId)
            ?: throw UserFacingArgumentException(R.string.err_track_not_found)
        if (isBeingRecorded(source)) {
            throw UserFacingArgumentException(R.string.err_track_is_recording)
        }
        // Une seule passe, qui écrit au fil de sa lecture : elle fait toute la barre.
        val progress = beginOperation(sourceTrackId, readShare = 1f)

        val newTrackId = trackDao.insertTrack(
            Track(
                name = newName,
                activityType = source.activityType,
                startTime = Track.IMPORT_PLACEHOLDER_START_TIME,
                isRecording = false,
                // Même héritage que le découpage : la provenance et
                // l'apparence du parent, mais jamais son affichage sur la carte.
                isImported = source.isImported,
                isMerged = source.isMerged,
                isSelectedForMap = false,
                sourceColor = source.sourceColor,
                displayColor = source.displayColor,
                displayWidthDp = source.displayWidthDp
            )
        )

        try {
            val accumulator = TrackStatsAccumulator()
            var firstKept: TrackPoint? = null
            var lastKept: TrackPoint? = null
            var keptCount = 0
            var readCount = 0
            val batch = ArrayList<TrackPoint>(splitScanPageSize)

            val collapser = StopCollapser(minDurationMs = minStopSeconds * 1_000L) { point ->
                if (firstKept == null) firstKept = point
                accumulator.add(point)
                batch += point.copy(id = 0, trackId = newTrackId)
                lastKept = point
                keptCount++
            }

            var afterId = 0L
            while (true) {
                val page = trackDao.getPointsPage(sourceTrackId, afterId, splitScanPageSize)
                if (page.isEmpty()) break
                afterId = page.last().id
                readCount += page.size
                progress.read(page.size)
                page.forEach(collapser::add)
                if (batch.size >= splitScanPageSize) {
                    trackDao.insertTrackPoints(batch)
                    batch.clear()
                }
            }
            collapser.finish()
            if (batch.isNotEmpty()) trackDao.insertTrackPoints(batch)

            if (readCount == 0) throw UserFacingStateException(R.string.err_track_empty)
            if (collapser.stopCount == 0) throw UserFacingStateException(R.string.err_clean_none)
            if (keptCount < 2) throw UserFacingStateException(R.string.err_clean_too_few)
            val firstKeptTime = firstKept!!.timestamp

            val stats = accumulator.result()
            database.withTransaction {
                val placeholder = trackDao.getTrackById(newTrackId)
                    ?: throw UserFacingStateException(R.string.err_track_not_found)
                trackDao.updateTrack(
                    placeholder.copy(
                        startTime = firstKeptTime,
                        endTime = lastKept?.timestamp ?: firstKeptTime,
                        totalDistance = stats.distanceMeters,
                        duration = stats.durationSec,
                        maxSpeed = stats.maxSpeedMps,
                        avgSpeed = stats.avgSpeedMps,
                        elevationGain = stats.elevationGain,
                        elevationLoss = stats.elevationLoss,
                        // Affiché seulement une fois complet, et seulement s'il remplace
                        // un original qui l'était (voir le découpage).
                        isSelectedForMap = source.isSelectedForMap && deleteSource
                    )
                )
                // Le premier point gardé ouvrait peut-être un tronçon dans le parcours
                // d'origine ; dans le nouveau, il ne fait qu'ouvrir le tracé.
                trackDao.clearFirstPointDiscontinuity(newTrackId)

                if (deleteSource) {
                    // L\'original part à la corbeille, comme une suppression à la main.
                    trackDao.moveToTrash(sourceTrackId, System.currentTimeMillis())
                }
            }
            invalidatePointCaches(sourceTrackId)

            return StationaryCleanup(newTrackId, readCount - keptCount, collapser.stopCount)
        } catch (e: Throwable) {
            // Même en cas d'annulation : la ligne réservée ne doit pas rester, cachée.
            withContext(kotlinx.coroutines.NonCancellable) {
                runCatching {
                    database.withTransaction {
                        trackDao.deletePointsForTrack(newTrackId)
                        trackDao.deleteTrack(newTrackId)
                    }
                }.onFailure { com.example.util.DebugLog.e("Base", "Nettoyage raté : copie #$newTrackId impossible à retirer", it) }
            }
            throw e
        }
    }

    fun getSelectedImportedTracksFlow(): Flow<List<Track>> {
        com.example.util.DebugLog.d("Base", "getSelectedImportedTracksFlow()")
        return trackDao.getSelectedImportedTracksFlow()
    }

    suspend fun updateTrack(track: Track) {
        com.example.util.DebugLog.d("Base", "updateTrack(track=$track)")
        trackDao.updateTrack(track)
    }

    /** Bascule l'œil d'un parcours en base (voir [TrackDao.toggleShownOnMap]). */
    suspend fun toggleShownOnMap(trackId: Long) {
        com.example.util.DebugLog.d("Base", "toggleShownOnMap(trackId=$trackId)")
        trackDao.toggleShownOnMap(trackId)
    }

    suspend fun setShownOnMap(trackIds: List<Long>, shown: Boolean) {
        com.example.util.DebugLog.d("Base", "setShownOnMap(trackIds=${trackIds.size} éléments, shown=$shown)")
        // SQLite borne le nombre de paramètres d'une requête : par paquets.
        trackIds.chunked(500).forEach { trackDao.setShownOnMap(it, shown) }
    }

    /**
     * Donne à chaque parcours existant la couleur qu'il affichait avant le passage aux
     * couleurs par parcours, puis note que c'est fait.
     *
     * Appelée à chaque démarrage mais ne travaille qu'une fois : sans cette reprise,
     * tous les parcours d'un utilisateur ayant réglé ses couleurs par catégorie
     * changeraient d'apparence à la mise à jour, sans qu'il ait rien demandé.
     */
    suspend fun backfillDisplayColors(context: android.content.Context) {
        com.example.util.DebugLog.d("Base", "backfillDisplayColors()")
        if (TrackStylePreferences.hasMigratedColors(context)) return
        val legacy = TrackStylePreferences.readLegacyCategoryColors(context)
        trackDao.backfillDisplayColors(
            recorded = legacy.recorded,
            imported = legacy.imported,
            merged = legacy.merged,
            fromFile = if (legacy.fromFile) 1 else 0
        )
        TrackStylePreferences.setMigratedColors(context)
        // Rien à invalider : les caches ne retiennent que des points, et Room réémet
        // de lui-même les flux de parcours après cet UPDATE.
    }

    suspend fun insertPoint(point: TrackPoint) {
        com.example.util.DebugLog.d("Base", "insertPoint(point=$point)")
        if (point.trackId <= 0) return
        try {
            // Pas de vérification préalable de l'existence du parcours : c'était une
            // requête supplémentaire à chaque point GPS, soit une par seconde en
            // enregistrement. La contrainte de clé étrangère joue déjà ce rôle et
            // l'échec éventuel est rattrapé ici.
            trackDao.insertTrackPoint(point)
            // Ajouté à la liste en direct, pour que l'écran suive immédiatement
            _livePoints.value = _livePoints.value + point
        } catch (e: Exception) {
            com.example.util.DebugLog.e("Base", "exception rattrapée (TrackRepository.kt:1620)", e)
        }
    }

    /**
     * Met un parcours à la corbeille, sauf s'il est en cours d'enregistrement :
     * renvoie alors false sans rien toucher. Il en sort par [restoreFromTrash], ou
     * disparaît pour de bon trente jours plus tard ([purgeTrash]).
     *
     * Le supprimer sous le service le laissait tourner à vide — GPS allumé,
     * notification affichée, chaque point refusé par la clé étrangère — pendant que
     * l'écran, lui, se croyait à l'arrêt et n'offrait plus de quoi l'interrompre.
     */
    suspend fun deleteTrack(trackId: Long): Boolean {
        com.example.util.DebugLog.d("Base", "deleteTrack(trackId=$trackId)")
        val track = trackDao.getTrackById(trackId)
        if (track != null && isBeingRecorded(track)) return false
        trackDao.moveToTrash(trackId, System.currentTimeMillis())
        invalidatePointCaches(trackId)
        return true
    }

    /**
     * Les tracés d'un parcours venu de Google Earth (voir [com.example.util.TraceGuard]),
     * ou null pour un parcours sans tracé d'origine (un enregistrement) : rien à garder.
     */
    suspend fun traceSummary(trackId: Long): List<com.example.util.TraceGuard.TraceInfo>? {
        val rows = trackDao.countPointsByPlacemark(trackId)
        if (rows.none { it.placemarkId != null }) return null
        // Par identifiant, et non par getPlacemarks, qui relirait tous les points du
        // parcours une fois de plus (2,9 millions sur le fichier du père de l'auteur).
        val placemarks = rows.mapNotNull { it.placemarkId }.chunked(500)
            .flatMap { trackDao.getPlacemarksByIds(it) }.associateBy { it.id }
        return rows.map { row ->
            val placemark = row.placemarkId?.let { placemarks[it] }
            com.example.util.TraceGuard.TraceInfo(row.placemarkId, placemark?.name, placemark?.folders.orEmpty(), row.firstId, row.count)
        }
    }

    /**
     * Ce que le parcours [resultId], produit par un outil, change à [sourceId] en dehors
     * des tracés [touched] que l'outil visait (null : tous). Vide pour un parcours sans
     * tracé d'origine.
     */
    suspend fun checkToolResult(sourceId: Long, resultId: Long, touched: Set<Long?>?): List<com.example.util.TraceGuard.TraceChange> {
        com.example.util.DebugLog.d("Base", "checkToolResult(sourceId=$sourceId, resultId=$resultId, touched=$touched)")
        val before = traceSummary(sourceId) ?: return emptyList()
        val after = traceSummary(resultId).orEmpty()
        return com.example.util.TraceGuard.compare(before, after, touched)
    }

    /**
     * Annule un outil : l'original revient tel qu'il était (sorti de la corbeille, et
     * remis sur la carte s'il y était), le parcours produit est effacé pour de bon.
     */
    suspend fun undoToolResult(sourceId: Long, resultId: Long, sourceWasShown: Boolean) {
        com.example.util.DebugLog.d("Base", "undoToolResult(sourceId=$sourceId, resultId=$resultId, sourceWasShown=$sourceWasShown)")
        trackDao.restoreFromTrash(sourceId)
        if (sourceWasShown) trackDao.setShownOnMap(listOf(sourceId), true)
        invalidatePointCaches(sourceId)
        trackDao.moveToTrash(resultId, System.currentTimeMillis())
        invalidatePointCaches(resultId)
        eraseForGood(listOf(resultId))
    }

    /** Les parcours de la corbeille, du plus récemment supprimé au plus ancien. */
    val trashedTracks: Flow<List<Track>> = trackDao.getTrashedTracks()

    /** Sort un parcours de la corbeille ; il revient dans l'historique, masqué sur la carte. */
    suspend fun restoreFromTrash(trackId: Long) {
        com.example.util.DebugLog.d("Base", "restoreFromTrash(trackId=$trackId)")
        trackDao.restoreFromTrash(trackId)
    }

    /**
     * Efface pour de bon les parcours mis à la corbeille il y a plus de
     * [Track.TRASH_RETENTION_MS], avec leurs points. Appelé à chaque démarrage : aucun
     * minuteur n'est nécessaire, un parcours expiré attend simplement le lancement
     * suivant. Renvoie le nombre de parcours effacés.
     */
    suspend fun purgeTrash(now: Long = System.currentTimeMillis()): Int =
        eraseForGood(trackDao.getTrashedIdsBefore(now - Track.TRASH_RETENTION_MS))

    /**
     * Vide la corbeille d'un coup : tous ses parcours, points compris, sans attendre
     * leurs trente jours. Ajouté après coup à la demande de l'auteur ; l'écran ne le
     * propose qu'après un avertissement qu'on ne peut valider avant trois secondes.
     */
    suspend fun emptyTrash(): Int = eraseForGood(trackDao.getTrashedIdsBefore(Long.MAX_VALUE), reportProgress = true)

    /**
     * Avancement du vidage de la corbeille demandé par l'utilisateur, en pour cent ; null
     * hors vidage. Demandé par l'auteur : son père voyait la trace rester affichée
     * pendant la quinzaine de secondes d'un effacement, sans signe que quelque chose se
     * passait, et la croyait impossible à supprimer.
     */
    private val _trashEraseProgress = MutableStateFlow<Int?>(null)
    val trashEraseProgress: StateFlow<Int?> = _trashEraseProgress.asStateFlow()

    /** Pour les captures d'écran : montrer la corbeille en plein vidage. */
    @androidx.annotation.VisibleForTesting
    internal fun showTrashEraseProgressForTesting(percent: Int?) {
        _trashEraseProgress.value = percent
    }

    /**
     * Borne la place que prend la corbeille : au-delà de [trashPointLimit] points, les
     * parcours les plus anciennement supprimés sont effacés pour de bon, sans attendre
     * leurs trente jours. Le plus récent est toujours gardé, quelle que soit sa taille :
     * la dernière opération reste rattrapable.
     *
     * Rapporté par le père de l'auteur : à force de découper un gros KML de Google
     * Earth, 217 parcours en corbeille et 54 Go de stockage, téléphone plein. Chaque
     * outil crée une copie complète du parcours et met l'original à la corbeille avec
     * tous ses points : sur un fichier de 250 Mo en base, chaque coupe en coûtait autant.
     * Appelé après chaque mise à la corbeille et au démarrage. Renvoie le nombre de
     * parcours effacés.
     */
    suspend fun enforceTrashLimit(): Int {
        com.example.util.DebugLog.d("Base", "enforceTrashLimit()")
        var total = 0L
        val excess = trackDao.getTrashedPointCounts().filterIndexed { index, entry ->
            total += entry.pointCount
            index > 0 && total > trashPointLimit
        }
        return eraseForGood(excess.map { it.trackId })
    }

    /**
     * Efface des parcours pour de bon, points compris, **par petites écritures** puis
     * rend la place au téléphone.
     *
     * Deux défauts réunis rendaient la corbeille impossible à vider :
     * - un seul `DELETE` pour toute la corbeille, dans une transaction : SQLite écrit
     *   chaque page modifiée dans le journal WAL avant de la libérer, soit autant que ce
     *   qu'on efface. Téléphone plein, l'écriture échouait et rien n'était effacé ;
     * - même réussi, l'effacement ne rendait rien : SQLite garde les pages libérées dans
     *   son fichier pour les réutiliser, qui ne rétrécit jamais sans `VACUUM`. Le
     *   stockage de l'application ne baissait donc pas d'un octet.
     */
    private suspend fun eraseForGood(trackIds: List<Long>, reportProgress: Boolean = false): Int {
        com.example.util.DebugLog.d("Base", "eraseForGood(trackIds=${trackIds.size} éléments)")
        if (trackIds.isEmpty()) return 0
        // Marqués d'abord : un effacement interrompu reprend au démarrage (TrackDao.markForErase).
        trackIds.chunked(500).forEach { trackDao.markForErase(it) }
        // L'avancement se compte en points : c'est leur effacement qui prend le temps. Les
        // derniers pour cent couvrent le ménage qui suit (tracés orphelins, compactage).
        val totalPoints = if (reportProgress) {
            trackIds.chunked(500).sumOf { trackDao.countPointsOfTracks(it) }.coerceAtLeast(1)
        } else 1L
        var donePoints = 0L
        if (reportProgress) _trashEraseProgress.value = 0
        try {
            var erased = 0
            trackIds.forEach { id ->
                // Début, fin et durée de chaque étape au journal : sans elles, un effacement
                // encore en cours ne se distinguait pas d'un effacement resté en panne.
                val start = System.nanoTime()
                var points = 0
                while (true) {
                    val n = trackDao.deletePointChunk(id, ERASE_CHUNK_POINTS)
                    if (n <= 0) break
                    points += n
                    donePoints += n
                    if (reportProgress) _trashEraseProgress.value = (donePoints * 95 / totalPoints).toInt().coerceIn(0, 95)
                }
                trackDao.deleteTrack(id)
                invalidatePointCaches(id)
                erased++
                com.example.util.DebugLog.i(
                    "Base",
                    "parcours #$id effacé pour de bon : $points points, ${(System.nanoTime() - start) / 1_000_000} ms"
                )
            }
            // Les tracés KML auxquels plus aucun point ne renvoie partent avec eux. Le
            // ménage relit toute la table des points : seulement quand il y a eu effacement.
            // Jamais pendant un import, dont les tracés attendent encore leurs points (voir
            // placemarkWrites) : remis au prochain effacement.
            if (placemarkWrites.tryLock()) {
                try {
                    com.example.util.DebugLog.timed("Base", "tracés KML orphelins retirés") { trackDao.deleteOrphanPlacemarks() }
                } finally {
                    placemarkWrites.unlock()
                }
            } else {
                com.example.util.DebugLog.i("Base", "Tracés KML orphelins : import en cours, ménage remis à plus tard")
            }
            if (reportProgress) _trashEraseProgress.value = 98
            compactDatabase()
            return erased
        } finally {
            if (reportProgress) _trashEraseProgress.value = null
        }
    }

    /**
     * Rend au téléphone la place libérée dans la base (`VACUUM`), si elle en vaut la
     * peine ([COMPACT_MIN_FREE_BYTES]). Jamais pendant un enregistrement : `VACUUM`
     * réécrit toute la base et bloque les écritures, le temps de quelques secondes sur
     * une grosse base. La place est alors rendue au prochain démarrage.
     *
     * `VACUUM` a besoin d'un espace temporaire de la taille des données gardées (pas de
     * celles effacées) ; s'il manque, l'échec est sans conséquence : les pages libres
     * restent réutilisées par les écritures suivantes, la base cesse au moins de grossir.
     * Le point de contrôle `TRUNCATE` ramène ensuite le journal WAL à zéro.
     */
    suspend fun compactDatabase(): Boolean = withContext(Dispatchers.IO) {
        if (_isTracking.value) return@withContext false
        runCatching {
            val db = database.openHelper.writableDatabase
            val pageSize = db.query("PRAGMA page_size").use { if (it.moveToFirst()) it.getLong(0) else 4096L }
            val freePages = db.query("PRAGMA freelist_count").use { if (it.moveToFirst()) it.getLong(0) else 0L }
            val pages = db.query("PRAGMA page_count").use { if (it.moveToFirst()) it.getLong(0) else 0L }
            com.example.util.DebugLog.i(
                "Base",
                "base : ${pages * pageSize / 1024} Kio, dont ${freePages * pageSize / 1024} Kio libres"
            )
            if (freePages * pageSize < COMPACT_MIN_FREE_BYTES) return@runCatching false
            com.example.util.DebugLog.timed("Base", "VACUUM") { db.execSQL("VACUUM") }
            db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
            true
        }.onFailure { com.example.util.DebugLog.e("Base", "compactage impossible", it) }.getOrDefault(false)
    }

    /**
     * État des lieux joint au journal de débogage exporté ([com.example.util.DebugLog]) :
     * chaque parcours (corbeille comprise) avec son nombre de points, la taille de la
     * base et de son journal WAL, la place libre dans la base, le cache des tuiles et
     * les réglages. De quoi comprendre sans le téléphone sous la main ce qui occupe la
     * place ou ralentit — l'histoire des 54 Go se serait lue ici en une ligne.
     */
    suspend fun debugSnapshot(context: Context): String = withContext(Dispatchers.IO) {
        val out = StringBuilder()
        runCatching {
            val db = database.openHelper.writableDatabase
            fun pragma(name: String) = db.query("PRAGMA $name").use { if (it.moveToFirst()) it.getLong(0) else -1L }
            val pageSize = pragma("page_size")
            out.append("Base : ${pragma("page_count") * pageSize / 1024} Kio, dont ${pragma("freelist_count") * pageSize / 1024} Kio libres\n")
            val dbFile = context.getDatabasePath("my_tracks_db")
            listOf("", "-wal", "-shm").forEach { suffix ->
                val f = java.io.File(dbFile.path + suffix)
                out.append("Fichier ${f.name} : ${if (f.exists()) "${f.length() / 1024} Kio" else "absent"}\n")
            }
            out.append("\nParcours (id | nom | importé | fusionné | sur la carte | enregistrement | pause | corbeille | distance m | points) :\n")
            db.query(
                "SELECT t.id, t.name, t.isImported, t.isMerged, t.isSelectedForMap, t.isRecording, t.isPaused, " +
                    "t.deletedAt, t.totalDistance, (SELECT COUNT(*) FROM track_points p WHERE p.trackId = t.id) " +
                    "FROM tracks t ORDER BY t.id"
            ).use { c ->
                var total = 0L
                while (c.moveToNext()) {
                    total += c.getLong(9)
                    out.append(
                        "#${c.getLong(0)} | ${c.getString(1)} | ${c.getInt(2)} | ${c.getInt(3)} | ${c.getInt(4)} | " +
                            "${c.getInt(5)} | ${c.getInt(6)} | ${if (c.isNull(7)) "-" else java.util.Date(c.getLong(7))} | " +
                            "${c.getDouble(8).toLong()} | ${c.getLong(9)}\n"
                    )
                }
                out.append("Total : ${c.count} parcours, $total points\n")
            }
            out.append("Tracés KML : ${db.query("SELECT COUNT(*) FROM placemarks").use { if (it.moveToFirst()) it.getLong(0) else -1 }}\n")
        }.onFailure { out.append("Lecture de la base impossible : $it\n") }

        val tiles = com.example.util.OsmConfig.tileCacheDir(context)
        out.append("\nCache des tuiles : ${tiles.walkTopDown().filter { it.isFile }.sumOf { it.length() } / 1024} Kio\n")
        out.append("Journal de débogage : ${com.example.util.DebugLog.totalSize(context) / 1024} Kio\n")
        out.append("Enregistrement en cours : ${_isTracking.value}, pause : ${_isPaused.value}, parcours ${_currentTrackId.value}\n")

        out.append("\nRéglages :\n")
        android.preference.PreferenceManager.getDefaultSharedPreferences(context).all.toSortedMap()
            .forEach { (k, v) -> out.append("$k = $v\n") }
        out.toString()
    }

    /** Les tracés KML d'origine d'un parcours, par identifiant, pour l'export. */
    suspend fun getPlacemarks(trackId: Long): Map<Long, com.example.data.model.TrackPlacemark> =
        trackDao.getPlacemarksForTrack(trackId).associateBy { it.id }

    /** Vrai pour le parcours qu'un enregistrement alimente, ou laissé ouvert en base. */
    fun isBeingRecorded(track: Track): Boolean =
        track.isRecording || (_isTracking.value && _currentTrackId.value == track.id)

    /** Mémorise la pause en base, pour qu'elle survive à l'arrêt du processus. */
    suspend fun setTrackPaused(trackId: Long, paused: Boolean) {
        com.example.util.DebugLog.d("Base", "setTrackPaused(trackId=$trackId, paused=$paused)")
        trackDao.setTrackPaused(trackId, paused)
    }

    // État en mémoire, partagé entre le service et l'interface
    private val _currentTrackId = MutableStateFlow<Long?>(null)
    val currentTrackId: StateFlow<Long?> = _currentTrackId.asStateFlow()

    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()

    fun setTrackingState(isTracking: Boolean) {
        com.example.util.DebugLog.d("Base", "setTrackingState(isTracking=$isTracking)")
        _isTracking.value = isTracking
    }

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    fun setRecordingPaused(paused: Boolean) {
        com.example.util.DebugLog.d("Base", "setRecordingPaused(paused=$paused)")
        _isPaused.value = paused
    }

    private val _livePoints = MutableStateFlow<List<TrackPoint>>(emptyList())
    val livePoints: StateFlow<List<TrackPoint>> = _livePoints.asStateFlow()

    private val _liveStats = MutableStateFlow(LiveStats())
    val liveStats: StateFlow<LiveStats> = _liveStats.asStateFlow()

    fun updateLiveStats(stats: LiveStats) {
        com.example.util.DebugLog.d("Base", "updateLiveStats(stats=$stats)")
        _liveStats.value = stats
    }

    private val _gpsStatus = MutableStateFlow(GpsStatus.SEARCHING)
    val gpsStatus: StateFlow<GpsStatus> = _gpsStatus.asStateFlow()

    private val _gpsAccuracy = MutableStateFlow<Float?>(null)
    val gpsAccuracy: StateFlow<Float?> = _gpsAccuracy.asStateFlow()

    private val _currentUserLocation = MutableStateFlow<TrackPoint?>(null)
    val currentUserLocation: StateFlow<TrackPoint?> = _currentUserLocation.asStateFlow()

    /**
     * Altitude courante au-dessus du niveau de la mer, ou null si aucune mesure
     * exploitable n'a été obtenue.
     *
     * Publiée à part de [currentUserLocation] : `TrackPoint.altitude` n'est pas
     * nullable et ne peut donc pas distinguer « altitude inconnue » de « altitude
     * nulle », alors que l'affichage doit montrer « — » dans le premier cas plutôt
     * qu'un « 0 m » qui se lirait comme une mesure.
     */
    private val _currentAltitude = MutableStateFlow<com.example.util.AltitudeFix?>(null)
    val currentAltitude: StateFlow<com.example.util.AltitudeFix?> = _currentAltitude.asStateFlow()

    fun updateAltitude(fix: com.example.util.AltitudeFix?) {
        com.example.util.DebugLog.d("Base", "updateAltitude(fix=$fix)")
        _currentAltitude.value = fix
    }

    private val _isAppInForeground = MutableStateFlow(true)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    fun updateAppForegroundStatus(inForeground: Boolean) {
        com.example.util.DebugLog.d("Base", "updateAppForegroundStatus(inForeground=$inForeground)")
        _isAppInForeground.value = inForeground
    }

    fun updateGpsStatus(status: GpsStatus) {
        com.example.util.DebugLog.d("Base", "updateGpsStatus(status=$status)")
        _gpsStatus.value = status
    }

    fun updateGpsAccuracy(accuracy: Float?) {
        com.example.util.DebugLog.d("Base", "updateGpsAccuracy(accuracy=$accuracy)")
        _gpsAccuracy.value = accuracy
    }

    fun updateUserLocation(location: TrackPoint?) {
        com.example.util.DebugLog.d("Base", "updateUserLocation(location=$location)")
        _currentUserLocation.value = location
    }

    fun restoreActiveTrackingState(trackId: Long, points: List<TrackPoint>, stats: LiveStats) {
        com.example.util.DebugLog.d("Base", "restoreActiveTrackingState(trackId=$trackId, points=${points.size} éléments, stats=$stats)")
        _currentTrackId.value = trackId
        _isTracking.value = true
        _livePoints.value = points
        _liveStats.value = stats
    }

    suspend fun getActiveRecordingTrack(): Track? {
        com.example.util.DebugLog.d("Base", "getActiveRecordingTrack()")
        return trackDao.getActiveRecordingTrack()
    }

    /**
     * Retrouve un enregistrement laissé ouvert et remet l'état en direct à sa hauteur.
     *
     * @param markPaused Faut-il présenter la trace retrouvée comme mise en pause ?
     * Vrai au lancement de l'application, qui découvre une trace sans que rien ne
     * l'alimente. Faux quand c'est le service qui appelle pour reprendre tout de
     * suite : marquer une pause qu'il vient justement de lever affichait « en pause »
     * à l'écran alors que les positions s'enregistraient bel et bien.
     */
    suspend fun checkForAndRestoreActiveTrack(markPaused: Boolean = true): Track? {
        com.example.util.DebugLog.d("Base", "checkForAndRestoreActiveTrack(markPaused=$markPaused)")
        // Relu une seule fois : un arrêt sur un autre fil pouvait le remettre à null
        // entre le test et la lecture, et le `!!` faisait alors planter.
        val currentId = _currentTrackId.value
        if (_isTracking.value && currentId != null) {
            return trackDao.getTrackById(currentId)
        }
        val activeTrack = trackDao.getActiveRecordingTrack()
        if (activeTrack != null) {
            val resume = loadResumeState(activeTrack)
            restoreActiveTrackingState(activeTrack.id, resume.points, resume.stats)
            _isPaused.value = markPaused
            return activeTrack
        }
        return null
    }

    /**
     * Statistiques d'une liste de points déjà en mémoire.
     *
     * Simple enveloppe autour de [TrackStatsAccumulator], qui porte le calcul lui-même
     * et sert aussi au découpage, où les points arrivent en flux. Une seconde
     * implémentation pour les listes finirait par diverger de celle des flux.
     */
    fun calculateStatsFromPoints(points: List<TrackPoint>): LiveStats {
        val accumulator = TrackStatsAccumulator()
        for (point in points) accumulator.add(point)
        return accumulator.result()
    }

    companion object {
        /** Points effacés par écriture quand un parcours part pour de bon ([eraseForGood]). */
        private const val ERASE_CHUNK_POINTS = 20_000


        /** Place libre en dessous de laquelle `VACUUM` ne vaut pas sa réécriture de la base. */
        private const val COMPACT_MIN_FREE_BYTES = 16L * 1024 * 1024

        @Volatile
        private var INSTANCE: TrackRepository? = null

        fun getInstance(context: Context): TrackRepository {
            return INSTANCE ?: synchronized(this) {
                // Re-vérification sous le verrou. Sans elle, deux appels simultanés
                // (service GPS et interface au démarrage, par exemple) créent chacun
                // un dépôt avec ses propres StateFlow : le service alimente alors une
                // instance pendant que l'écran en observe une autre, et les points et
                // statistiques en direct n'apparaissent jamais.
                INSTANCE ?: TrackRepository(AppDatabase.getInstance(context))
                    .also { INSTANCE = it }
            }
        }

        /** Instance isolée sur une base fournie, pour les tests. */
        @androidx.annotation.VisibleForTesting
        fun createForTesting(database: AppDatabase): TrackRepository = TrackRepository(database)
    }
}
