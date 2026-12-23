package com.example.ui.viewmodel

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.model.GpsStatus
import com.example.util.userMessage
import com.example.util.DebugLog
import com.example.data.model.LiveStats
import com.example.data.model.MapTrack
import com.example.data.model.MapViewport
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.repository.TrackRepository
import com.example.service.TrackingService
import com.example.util.Exporter
import android.preference.PreferenceManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers

/**
 * Cadence maximale de rechargement des points quand la carte bouge.
 *
 * **`sample` et non `debounce`, et c'est tout le sujet.** `debounce` n'émet qu'après
 * un silence — ici 250 ms sans nouvelle zone. Or osmdroid notifie `onScroll` à chaque
 * image de ses animations : `MapController.onAnimationUpdate` appelle `setMapCenter`
 * une soixantaine de fois par seconde, et chaque appel descend dans `MapView.scrollTo`
 * qui prévient les écouteurs. En suivi automatique, `animateTo` est relancé à chaque
 * position GPS pour une animation d'une seconde : les animations s'enchaînent sans
 * interruption, le silence n'arrive donc jamais, et `debounce` n'émettait tout
 * simplement plus rien. Les tracés restaient figés sur la silhouette grossière
 * calculée au moment où le mode avait été activé — de longues lignes droites entre
 * des points très espacés — jusqu'à ce qu'un geste coupe le suivi, arrête les
 * animations, laisse enfin passer le silence et recharge tout d'un coup.
 *
 * `sample` renverse la logique : il émet la zone la plus récente à intervalle
 * régulier tant qu'il en arrive, et laisse passer la dernière une fois le flux tari.
 * Un flux continu ne peut donc plus l'affamer, et une carte qui s'arrête est quand
 * même servie.
 *
 * Depuis, le suivi automatique ne republie plus la zone à chaque image (voir
 * `MapViewContainer`, « la carte suit sans à-coups ») ; `sample` reste juste pour une
 * carte lancée au doigt, qu'osmdroid anime de la même façon.
 */
private const val VIEWPORT_SAMPLE_MS = 500L
/** Cadence de relecture de la fiche du parcours en cours d'enregistrement. */
private const val LIVE_DETAIL_REFRESH_MS = 5_000L

@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class TrackViewModel(private val repository: TrackRepository, private val appContext: Context) : ViewModel() {

    /**
     * Zone actuellement visible sur la carte. Pilote le niveau de détail des tracés
     * denses : seuls les points de cette zone sont chargés en pleine résolution.
     */
    private val _mapViewport = MutableStateFlow<MapViewport?>(null)

    fun updateMapViewport(viewport: MapViewport) {
        _mapViewport.value = viewport
    }

    // État de la carte, conservé d'un onglet et d'une session à l'autre
    private val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)

    var isAutoFollowActiveMap: Boolean
        get() = prefs.getBoolean("pref_auto_follow_active", true)
        set(value) = prefs.edit().putBoolean("pref_auto_follow_active", value).apply()

    var lastMapCenterLat: Double?
        get() = if (prefs.contains("pref_last_lat")) prefs.getFloat("pref_last_lat", 0f).toDouble() else null
        set(value) {
            if (value != null) prefs.edit().putFloat("pref_last_lat", value.toFloat()).apply()
        }

    var lastMapCenterLng: Double?
        get() = if (prefs.contains("pref_last_lng")) prefs.getFloat("pref_last_lng", 0f).toDouble() else null
        set(value) {
            if (value != null) prefs.edit().putFloat("pref_last_lng", value.toFloat()).apply()
        }

    var lastMapZoom: Double?
        get() = if (prefs.contains("pref_last_zoom")) prefs.getFloat("pref_last_zoom", 16.5f).toDouble() else null
        set(value) {
            if (value != null) {
                // Met aussi à jour le zoom mémorisé, que reprend le recentrage
                prefs.edit()
                    .putFloat("pref_last_zoom", value.toFloat())
                    .putFloat("pref_default_zoom", value.toFloat())
                    .apply()
            }
        }

    private var isGpsLostNotificationActive = false

    private fun updateGpsLostNotification(inForeground: Boolean, status: GpsStatus, isTracking: Boolean) {
        val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val channelId = "gps_lost_notification_channel"
        val notificationId = 100234

        val shouldShow = !inForeground && isTracking && status == GpsStatus.SEARCHING

        if (shouldShow) {
            if (!isGpsLostNotificationActive) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    val channel = android.app.NotificationChannel(
                        channelId,
                        appContext.getString(R.string.gps_lost_channel_name),
                        android.app.NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = appContext.getString(R.string.gps_lost_channel_description)
                    }
                    notificationManager.createNotificationChannel(channel)
                }

                val notificationIntent = Intent(appContext, com.example.MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                val pendingIntent = android.app.PendingIntent.getActivity(
                    appContext,
                    0,
                    notificationIntent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )

                val notification = androidx.core.app.NotificationCompat.Builder(appContext, channelId)
                    .setContentTitle(appContext.getString(R.string.gps_lost_title))
                    .setContentText(appContext.getString(R.string.gps_lost_notification_text))
                    .setSmallIcon(android.R.drawable.ic_menu_compass)
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .build()

                notificationManager.notify(notificationId, notification)
                isGpsLostNotificationActive = true
            }
        } else {
            if (isGpsLostNotificationActive) {
                notificationManager.cancel(notificationId)
                isGpsLostNotificationActive = false
            }
        }
    }

    init {
        viewModelScope.launch {
            repository.checkForAndRestoreActiveTrack()
        }

        viewModelScope.launch {
            var timeoutJob: kotlinx.coroutines.Job? = null
            combine(repository.gpsStatus, repository.isAppInForeground) { status, inForeground ->
                Pair(status, inForeground)
            }.collect { (status, inForeground) ->
                timeoutJob?.cancel()
                if (status == GpsStatus.FOUND) {
                    timeoutJob = launch {
                        // En arrière-plan, le système espace fortement les positions (30 à 60 s et plus) :
                        // le délai y est donc porté à 45 secondes.
                        val delayMs = if (inForeground) 8000L else 45000L
                        kotlinx.coroutines.delay(delayMs)
                        repository.updateGpsStatus(GpsStatus.SEARCHING)
                        repository.updateGpsAccuracy(null)
                    }
                }
            }
        }

        viewModelScope.launch {
            // En pause, les positions arrivent volontairement au compte-gouttes (voir
            // TrackingService.requestLocationUpdates) et rien ne s'enregistre : un
            // silence n'y est pas une perte de signal à signaler.
            combine(
                repository.isAppInForeground, repository.gpsStatus, repository.isTracking, repository.isPaused
            ) { inForeground, status, isTracking, isPaused ->
                Triple(inForeground, status, isTracking && !isPaused)
            }.collect { (inForeground, status, isRecordingActive) ->
                updateGpsLostNotification(inForeground, status, isRecordingActive)
            }
        }
    }

    val isAppInForeground: StateFlow<Boolean> = repository.isAppInForeground

    private val _bypassZoomThreshold = MutableStateFlow(false)
    val bypassZoomThreshold: StateFlow<Boolean> = _bypassZoomThreshold.asStateFlow()

    fun setBypassZoomThreshold(value: Boolean) {
        DebugLog.i("Action", "Forcer l'affichage des tracés : $value")
        _bypassZoomThreshold.value = value
    }

    fun updateAppForegroundStatus(inForeground: Boolean) {
        DebugLog.i("Appli", if (inForeground) "Application au premier plan" else "Application en arrière-plan")
        repository.updateAppForegroundStatus(inForeground)
    }

    // État de l'enregistrement, lu directement dans le dépôt, source de vérité
    val isTracking: StateFlow<Boolean> = repository.isTracking
    val isPaused: StateFlow<Boolean> = repository.isPaused
    val liveStats: StateFlow<LiveStats> = repository.liveStats
    val livePoints: StateFlow<List<TrackPoint>> = repository.livePoints
    val currentTrackId: StateFlow<Long?> = repository.currentTrackId

    // Tous les parcours, corbeille exceptée.
    val allTracks: StateFlow<List<Track>> = repository.allTracks
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val currentUserLocation: StateFlow<TrackPoint?> = repository.currentUserLocation

    /** Altitude au-dessus du niveau de la mer, null si aucune mesure exploitable. */
    val currentAltitude: StateFlow<com.example.util.AltitudeFix?> = repository.currentAltitude

    fun updateUserLocation(location: TrackPoint?) {
        location?.let { DebugLog.d("Position", "écran : ${it.latitude}, ${it.longitude}, vitesse ${it.speed} m/s") }
        repository.updateUserLocation(location)
    }

    fun updateAltitude(fix: com.example.util.AltitudeFix?) {
        repository.updateAltitude(fix)
    }

    val gpsStatus: StateFlow<GpsStatus> = repository.gpsStatus
    val gpsAccuracy: StateFlow<Float?> = repository.gpsAccuracy

    fun updateGpsStatus(status: GpsStatus) {
        if (status != repository.gpsStatus.value) DebugLog.i("GPS", "état : $status")
        repository.updateGpsStatus(status)
    }

    fun updateGpsAccuracy(accuracy: Float?) {
        repository.updateGpsAccuracy(accuracy)
    }

    /**
     * Tracés à superposer sur la carte, chacun avec de quoi choisir sa couleur.
     *
     * **`conflate()` et non `flatMapLatest`.** `flatMapLatest` annule la lecture en
     * cours dès qu'une nouvelle zone arrive. Hors suivi automatique, les zones
     * n'arrivent qu'aux gestes de l'utilisateur et cela ne se voyait pas ; mais en
     * mode focus, la zone est republiée à chaque seconde, et toute lecture plus
     * longue qu'une seconde était donc annulée avant d'avoir rien produit. Elle
     * repartait de zéro au tour suivant pour être annulée de nouveau : les tracés
     * cessaient purement et simplement de se charger tant que le mode restait actif.
     * C'est ce qui expliquait qu'un geste manuel — qui coupe le suivi, donc les
     * republications — fasse tout réapparaître d'un coup.
     *
     * `conflate()` ne coupe jamais une lecture commencée : les zones qui arrivent
     * pendant qu'elle travaille s'écrasent les unes les autres, et c'est la plus
     * récente qui est traitée une fois la précédente terminée. Le résultat arrive
     * peut-être avec un tour de retard, mais il arrive.
     */
    val selectedImportedPoints: StateFlow<List<MapTrack>> = combine(
        repository.getSelectedImportedTracksFlow(),
        _mapViewport.sample(VIEWPORT_SAMPLE_MS),
        // Emprises d'un gros tracé prêtes : redessiner ses vrais segments (voir
        // TrackRepository.withRealLines).
        repository.pointBoundsRevision
    ) { tracks, viewport, _ -> tracks to viewport }
    .conflate()
    .map { (tracks, viewport) ->
        // Durée et volume de chaque rechargement : la première chose à regarder quand
        // la carte rame (rapporté après la 2.3.10 : zoom et dézoom lents).
        val start = System.nanoTime()
        tracks.map { track ->
            MapTrack(
                isImported = track.isImported,
                isMerged = track.isMerged,
                sourceColor = track.sourceColor,
                displayColor = track.displayColor,
                displayWidthDp = track.displayWidthDp,
                points = repository.getDisplayPoints(track.id, viewport)
            )
        }.also { loaded ->
            DebugLog.d(
                "Carte",
                "tracés superposés rechargés : ${loaded.size} parcours, ${loaded.sumOf { it.points.size }} points, " +
                    "${(System.nanoTime() - start) / 1_000_000} ms, zone $viewport"
            )
        }
    }.flowOn(Dispatchers.IO)
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    fun toggleTrackSelectionForMap(track: Track) {
        DebugLog.i("Action", "Carte : « ${track.name} » (#${track.id}) basculé (écran : ${if (track.isSelectedForMap) "affiché" else "masqué"})")
        viewModelScope.launch {
            // Ni la copie de l'écran, peut-être périmée, ni toute la ligne réécrite.
            repository.toggleShownOnMap(track.id)
        }
    }

    fun setTracksShownOnMap(tracks: List<Track>, shown: Boolean) {
        DebugLog.i("Action", "Carte : ${tracks.size} parcours ${if (shown) "affichés" else "masqués"} (${tracks.joinToString { "#" + it.id }})")
        viewModelScope.launch {
            repository.setShownOnMap(tracks.map { it.id }, shown)
        }
    }

    // Fiche détail d'un parcours
    private val _selectedTrackId = MutableStateFlow<Long?>(null)
    val selectedTrackId: StateFlow<Long?> = _selectedTrackId.asStateFlow()

    val selectedTrack: StateFlow<Track?> = _selectedTrackId
        .flatMapLatest { id ->
            if (id != null) {
                repository.getTrackByIdFlow(id)
            } else {
                flowOf(null)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    // Points destinés à l'affichage uniquement : sous-échantillonnés hors de la zone
    // visible pour les traces très denses. Ne jamais s'en servir pour exporter —
    // l'export relit la totalité des points en base (voir exportToUri).
    //
    // `conflate()` pour la même raison que selectedImportedPoints : une lecture
    // commencée doit pouvoir aller à son terme, même si la zone bouge entre-temps.
    // La fiche du parcours en cours d'enregistrement : sa carte ne bouge pas, donc aucune
    // zone n'est republiée et le tracé restait figé sur ce qu'il contenait à l'ouverture.
    // Tant que ce parcours s'enregistre, un battement relit ses points toutes les 5 s.
    private val liveDetailTick: Flow<Long> = combine(
        _selectedTrackId, repository.isTracking, repository.currentTrackId
    ) { id, tracking, current -> id != null && tracking && id == current }
        .distinctUntilChanged()
        .flatMapLatest { live ->
            if (live) flow { var n = 0L; while (true) { emit(n++); delay(LIVE_DETAIL_REFRESH_MS) } }
            else flowOf(0L)
        }

    val selectedTrackPoints: StateFlow<List<TrackPoint>> = combine(
        _selectedTrackId,
        _mapViewport.sample(VIEWPORT_SAMPLE_MS),
        liveDetailTick,
        repository.pointBoundsRevision
    ) { id, viewport, _, _ -> id to viewport }
    .conflate()
    .map { (id, viewport) ->
        if (id != null) {
            val start = System.nanoTime()
            repository.getDisplayPoints(id, viewport).also {
                DebugLog.d("Carte", "fiche #$id rechargée : ${it.size} points, ${(System.nanoTime() - start) / 1_000_000} ms")
            }
        } else emptyList()
    }.flowOn(Dispatchers.IO)
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    fun startRecording(context: Context) {
        DebugLog.i("Action", "Démarrer un enregistrement")
        repository.setTrackingState(true)
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_START
        }
        androidx.core.content.ContextCompat.startForegroundService(context, intent)
    }

    fun resumeTrack(context: Context, trackId: Long, onSuccess: () -> Unit) {
        DebugLog.i("Action", "Reprendre le parcours #$trackId")
        viewModelScope.launch {
            val success = repository.resumeExistingTrack(trackId)
            if (success) {
                val intent = Intent(context, TrackingService::class.java).apply {
                    action = TrackingService.ACTION_START
                    putExtra(TrackingService.EXTRA_TRACK_ID, trackId)
                }
                androidx.core.content.ContextCompat.startForegroundService(context, intent)
                DebugLog.i("Action", "resumeTrack : terminé")
                onSuccess()
            }
        }
    }

    fun stopRecording(context: Context) {
        DebugLog.i("Action", "Arrêter l'enregistrement")
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_STOP
        }
        context.startService(intent)
    }

    fun pauseRecording(context: Context) {
        DebugLog.i("Action", "Mettre en pause")
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_PAUSE
        }
        context.startService(intent)
    }

    /** Reprend l'enregistrement sur un nouveau tronçon, jamais raccordé au précédent. */
    fun resumeRecording(context: Context) {
        DebugLog.i("Action", "Reprendre après la pause")
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_RESUME
        }
        context.startService(intent)
    }

    /**
     * Fixe l'apparence d'un parcours : sa couleur, ou l'automatique avec [color] à
     * null — auquel cas il retrouve la couleur de son fichier d'origine s'il en a
     * une — et l'épaisseur de son trait, en dp.
     */
    fun setTrackStyle(track: Track, color: Int?, widthDp: Float) {
        DebugLog.i("Action", "Apparence de « ${track.name} » (#${track.id}) : couleur $color, épaisseur $widthDp dp")
        if (track.displayColor == color && track.displayWidthDp == widthDp) return
        viewModelScope.launch {
            repository.updateTrack(track.copy(displayColor = color, displayWidthDp = widthDp))
        }
    }

    fun renameTrack(track: Track, newName: String) {
        DebugLog.i("Action", "Renommer #${track.id} « ${track.name} » en « $newName »")
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == track.name) return
        viewModelScope.launch {
            repository.updateTrack(track.copy(name = trimmed))
        }
    }

    /**
     * Supprime un parcours. [onResult] reçoit false si la suppression a été refusée
     * parce que le parcours est en cours d'enregistrement (voir
     * `TrackRepository.deleteTrack`).
     */
    fun deleteTrack(trackId: Long, onResult: (Boolean) -> Unit = {}) {
        DebugLog.i("Action", "Supprimer le parcours #$trackId")
        viewModelScope.launch {
            val deleted = repository.deleteTrack(trackId)
            if (deleted) trimTrash()
            if (deleted && _selectedTrackId.value == trackId) {
                _selectedTrackId.value = null
            }
            onResult(deleted)
        }
    }

    /**
     * Supprime plusieurs parcours d'un coup (mode sélection de l'historique). Le parcours
     * en cours d'enregistrement est refusé, comme à l'unité : [onResult] reçoit le nombre
     * de suppressions faites et de refus.
     */
    fun deleteTracks(trackIds: List<Long>, onResult: (deleted: Int, refused: Int) -> Unit = { _, _ -> }) {
        DebugLog.i("Action", "Supprimer ${trackIds.size} parcours : $trackIds")
        viewModelScope.launch {
            var deleted = 0
            var refused = 0
            trackIds.forEach { id ->
                if (repository.deleteTrack(id)) {
                    deleted++
                    if (_selectedTrackId.value == id) _selectedTrackId.value = null
                } else {
                    refused++
                }
            }
            if (deleted > 0) trimTrash()
            onResult(deleted, refused)
        }
    }

    /** Les parcours de la corbeille. */
    val trashedTracks: StateFlow<List<Track>> = repository.trashedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Avancement du vidage de la corbeille, en pour cent ; null hors vidage. */
    val trashEraseProgress: StateFlow<Int?> = repository.trashEraseProgress

    /** Avancement de l'import en cours, null hors import (voir [TrackRepository.ImportProgress]). */
    val importProgress: StateFlow<TrackRepository.ImportProgress?> = repository.importProgress

    /** Sort un parcours de la corbeille. */
    fun restoreFromTrash(trackId: Long, onDone: () -> Unit = {}) {
        DebugLog.i("Action", "Restaurer depuis la corbeille #$trackId")
        viewModelScope.launch {
            repository.restoreFromTrash(trackId)
            onDone()
        }
    }

    /**
     * Efface pour de bon tout le contenu de la corbeille (voir [TrackRepository.emptyTrash]).
     * Un échec (téléphone plein…) n'est plus avalé : il fermait l'application ou laissait
     * croire la corbeille vidée.
     */
    fun emptyTrash(onDone: (Int) -> Unit = {}, onError: (String) -> Unit = {}) {
        DebugLog.i("Action", "Vider la corbeille")
        viewModelScope.launch {
            runCatching { repository.emptyTrash() }
                .onSuccess(onDone)
                .onFailure {
                    DebugLog.e("Action", "emptyTrash : échec", it)
                    onError(it.userMessage(appContext, R.string.err_trash_empty_failed))
                }
        }
    }

    /** Ce que le garde-fou montre avant de garder le résultat d'un outil, ou null. */
    data class StructureWarning(val lines: List<String>)

    private val _structureWarning = MutableStateFlow<StructureWarning?>(null)
    val structureWarning: StateFlow<StructureWarning?> = _structureWarning.asStateFlow()
    private var structureDecision: kotlinx.coroutines.CompletableDeferred<Boolean>? = null

    /** La réponse au garde-fou : appliquer quand même, ou annuler. */
    fun answerStructureWarning(apply: Boolean) {
        DebugLog.i("Action", "Garde-fou : ${if (apply) "appliquer quand même" else "annuler"}")
        structureDecision?.complete(apply)
    }

    /**
     * Le garde-fou des outils (voir [com.example.util.TraceGuard]) : si le parcours
     * [resultId] change autre chose que les tracés [touched], l'utilisateur voit quoi et
     * choisit. Vrai : le résultat est gardé. Faux : tout est remis comme avant.
     */
    private suspend fun guardToolResult(sourceId: Long, resultId: Long, touched: Set<Long?>?, sourceWasShown: Boolean): Boolean {
        val changes = runCatching { repository.checkToolResult(sourceId, resultId, touched) }
            .onFailure { DebugLog.e("Action", "Garde-fou : comparaison impossible", it) }
            .getOrDefault(emptyList())
        if (changes.isEmpty()) return true
        DebugLog.w("Action", "Garde-fou : ${changes.size} changement(s) hors des tracés visés : $changes")
        val decision = kotlinx.coroutines.CompletableDeferred<Boolean>()
        structureDecision = decision
        _structureWarning.value = StructureWarning(describeChanges(changes))
        val apply = try {
            decision.await()
        } finally {
            _structureWarning.value = null
            structureDecision = null
        }
        if (!apply) repository.undoToolResult(sourceId, resultId, sourceWasShown)
        return apply
    }

    private fun describeChanges(changes: List<com.example.util.TraceGuard.TraceChange>): List<String> {
        val shown = changes.take(MAX_WARNING_LINES).map { change ->
            val name = change.name ?: appContext.getString(R.string.guard_unnamed)
            val place = if (change.folders.isEmpty()) appContext.getString(R.string.guard_root) else change.folders.joinToString(" / ")
            when (change.kind) {
                com.example.util.TraceGuard.TraceChange.Kind.REMOVED -> appContext.getString(R.string.guard_removed, name, place)
                com.example.util.TraceGuard.TraceChange.Kind.ADDED -> appContext.getString(R.string.guard_added, name, place)
                com.example.util.TraceGuard.TraceChange.Kind.MOVED -> appContext.getString(R.string.guard_moved, name, place)
                com.example.util.TraceGuard.TraceChange.Kind.CHANGED ->
                    if (change.delta < 0) appContext.getString(R.string.guard_lost, name, place, -change.delta)
                    else appContext.getString(R.string.guard_gained, name, place, change.delta)
            }
        }
        val more = changes.size - shown.size
        return if (more > 0) shown + appContext.getString(R.string.guard_more, more) else shown
    }

    /**
     * Borne la corbeille après une mise à la corbeille (voir
     * [TrackRepository.enforceTrashLimit]). En arrière-plan et sans bruit : l'opération
     * demandée a déjà réussi, et un échec ici sera rattrapé au prochain démarrage.
     */
    private fun trimTrash() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { repository.enforceTrashLimit() }
                .onFailure { DebugLog.e("Action", "borne de la corbeille : échec", it) }
        }
    }

    /** Vrai pour le parcours qu'un enregistrement alimente : ni fusion ni suppression. */
    fun isBeingRecorded(track: Track): Boolean = repository.isBeingRecorded(track)

    fun selectTrack(trackId: Long?) {
        DebugLog.i("Action", if (trackId != null) "Ouvrir la fiche du parcours #$trackId" else "Fermer la fiche")
        _selectedTrackId.value = trackId
        if (trackId != null) setNewTrack(trackId, false)
    }

    // Parcours importés pas encore ouverts : la pastille « Nouveau » de l'historique.
    // Gardés en préférences (une poignée d'identifiants, bornée) pour survivre à un
    // redémarrage ; un parcours qui n'existe plus n'y laisse qu'un nombre inoffensif.
    private val _newTrackIds = MutableStateFlow(
        prefs.getStringSet("pref_new_track_ids", emptySet())
            .orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    )
    val newTrackIds: StateFlow<Set<Long>> = _newTrackIds.asStateFlow()

    private fun setNewTrack(trackId: Long, isNew: Boolean) {
        val current = _newTrackIds.value
        if ((trackId in current) == isNew) return
        val updated = (if (isNew) current + trackId else current - trackId).toList().takeLast(200).toSet()
        _newTrackIds.value = updated
        prefs.edit().putStringSet("pref_new_track_ids", updated.map { it.toString() }.toSet()).apply()
    }

    fun importTrack(context: Context, uri: android.net.Uri, onSuccess: (Long) -> Unit, onError: (String) -> Unit) {
        DebugLog.i("Action", "Importer $uri")
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val trackId = repository.importTrackFromUri(context, uri)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    DebugLog.i("Action", "importTrack : terminé")
                    setNewTrack(trackId, true)
                    onSuccess(trackId)
                }
            } catch (e: com.example.util.Importer.ImportException) {
                DebugLog.e("Action", "importTrack : échec", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError(e.userMessage(appContext, R.string.err_file_unreadable))
                }
            } catch (e: Exception) {
                DebugLog.e("Action", "importTrack : échec", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError(appContext.getString(R.string.err_import_failed, e.userMessage(appContext, R.string.err_unknown)))
                }
            }
        }
    }

    fun mergeTracks(
        context: Context,
        trackIds: List<Long>,
        destinationTrackId: Long,
        mergedName: String,
        onSuccess: (Long) -> Unit,
        onError: (String) -> Unit
    ) {
        DebugLog.i("Action", "Fusionner $trackIds dans #$destinationTrackId « $mergedName »")
        // Barre à zéro avant même le lancement : l'écran d'attente ne doit pas
        // montrer, un instant, l'avancement de l'opération précédente.
        repository.resetOperationProgress()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val mergedId = repository.mergeAndSaveTracks(trackIds, destinationTrackId, mergedName)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    DebugLog.i("Action", "mergeTracks : terminé")
                    onSuccess(mergedId)
                }
            } catch (e: Exception) {
                DebugLog.e("Action", "mergeTracks : échec", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError(appContext.getString(R.string.err_merge_failed, e.userMessage(appContext, R.string.err_unknown)))
                }
            }
        }
    }

    /** Aperçu allégé d'un parcours, pour y choisir une portion sur la carte. */
    suspend fun loadPreviewPoints(trackId: Long): List<com.example.data.model.TrackPoint> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repository.getPreviewPoints(trackId)
        }

    /** Prolonge un parcours d'un tracé dessiné sur la carte. */
    fun extendTrack(
        trackId: Long,
        taps: List<Pair<Double, Double>>,
        atEnd: Boolean,
        /** Le point choisi sur le tracé, quand on prolonge depuis un point ; [atEnd] est alors ignoré. */
        from: com.example.util.PortionBound? = null,
        newName: String,
        deleteSource: Boolean,
        onSuccess: (Long) -> Unit,
        onError: (String) -> Unit
    ) {
        DebugLog.i("Action", "Prolonger #$trackId : ${taps.size} appuis, depuis $from, à la fin $atEnd, supprimer l'original $deleteSource")
        // Barre à zéro avant même le lancement : l'écran d'attente ne doit pas
        // montrer, un instant, l'avancement de l'opération précédente.
        repository.resetOperationProgress()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val wasShown = repository.getTrackById(trackId)?.isSelectedForMap == true
                val id = if (from != null) repository.extendFromPoint(trackId, from, taps, newName, deleteSource)
                else repository.extendTrack(trackId, taps, atEnd, newName, deleteSource)
                if (!guardToolResult(trackId, id, from?.let { setOf(it.point.placemarkId) }, wasShown)) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onError(appContext.getString(R.string.guard_cancelled)) }
                    return@launch
                }
                if (deleteSource) trimTrash()
                DebugLog.i("Action", "extendTrack : terminé")
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onSuccess(id) }
            } catch (e: Exception) {
                DebugLog.e("Action", "extendTrack : échec", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError(e.userMessage(appContext, R.string.err_extend_failed))
                }
            }
        }
    }

    /** Le détail d'un parcours dans la zone visible du sélecteur de portion. */
    suspend fun loadPickerPoints(
        trackId: Long,
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double
    ): List<com.example.data.model.TrackPoint> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val start = System.nanoTime()
            repository.getPickerPoints(trackId, minLat, maxLat, minLon, maxLon).also {
                DebugLog.d(
                    "Outils",
                    "carte de l'outil, #$trackId rechargé : ${it.size} points, ${(System.nanoTime() - start) / 1_000_000} ms, " +
                        "zone $minLat..$maxLat / $minLon..$maxLon"
                )
            }
        }

    /**
     * Où regarde la dernière carte, quelle qu'elle soit : les cartes des outils s'ouvrent
     * là, et la leur, en bougeant, la mémorise pour la carte principale. Demandé par
     * l'auteur : « si je suis à Paris sur la carte principale, l'outil s'ouvre sur Paris,
     * au même zoom ». Mêmes préférences que la carte principale.
     */
    var mapCamera: com.example.ui.component.MapCamera?
        get() {
            val lat = lastMapCenterLat ?: return null
            val lon = lastMapCenterLng ?: return null
            return com.example.ui.component.MapCamera(lat, lon, lastMapZoom ?: 16.5)
        }
        set(value) {
            if (value == null) return
            lastMapCenterLat = value.latitude
            lastMapCenterLng = value.longitude
            lastMapZoom = value.zoom
        }

    /** Les parcours affichés en fond dans « Prolonger », gardés tant que l'application vit. */
    val extendBackgroundIds = androidx.compose.runtime.mutableStateListOf<Long>()

    /** Les morceaux qu'une coupe entre deux appuis retirerait (voir [TrackRepository.planCut]). */
    suspend fun planCut(
        trackId: Long,
        from: com.example.util.PortionBound,
        to: com.example.util.PortionBound
    ): List<com.example.util.CutPiece> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repository.planCut(trackId, from, to)
        }

    /** Longueur des morceaux qu'une coupe retirerait. */
    suspend fun measurePortion(trackId: Long, pieces: List<com.example.util.CutPiece>): Double =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repository.measurePortion(trackId, pieces)
        }

    /** La borne exacte d'un appui sur le tracé (voir [TrackRepository.findPortionBound]). */
    suspend fun findPortionBound(
        trackId: Long,
        lowId: Long?,
        highId: Long?,
        lat: Double,
        lon: Double,
        radiusMeters: Double
    ): com.example.util.PortionBound? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repository.findPortionBound(trackId, lowId, highId, lat, lon, radiusMeters)
        }

    /** Le point d'où prolonger, rabattu sur le bout d'un tracé visé (voir [TrackRepository.findExtendAnchor]). */
    suspend fun findExtendAnchor(
        trackId: Long,
        lowId: Long?,
        highId: Long?,
        lat: Double,
        lon: Double,
        radiusMeters: Double
    ): com.example.util.PortionBound? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repository.findExtendAnchor(trackId, lowId, highId, lat, lon, radiusMeters)
        }

    /** Le tronçon touché d'un appui prolongé sur la carte (voir [TrackRepository.findSegment]). */
    suspend fun findSegment(trackId: Long, pointId: Long): TrackRepository.TrackSegment? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            repository.findSegment(trackId, pointId)
        }

    /** Retire un tronçon de son parcours (voir [TrackRepository.removeSegment]). */
    fun removeSegment(
        segment: TrackRepository.TrackSegment,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        DebugLog.i("Action", "Retirer un tronçon : $segment")
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val wasShown = repository.getTrackById(segment.trackId)?.isSelectedForMap == true
                val resultId = repository.removeSegment(segment)
                if (!guardToolResult(segment.trackId, resultId, setOf(segment.first.placemarkId), wasShown)) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onError(appContext.getString(R.string.guard_cancelled)) }
                    return@launch
                }
                trimTrash()
                DebugLog.i("Action", "removeSegment : terminé")
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onSuccess() }
            } catch (e: Exception) {
                DebugLog.e("Action", "removeSegment : échec", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError(e.userMessage(appContext, R.string.err_split_failed))
                }
            }
        }
    }

    /** Retire une portion choisie sur la carte (voir [TrackRepository.cutPortion]). */
    fun cutPortion(
        trackId: Long,
        from: com.example.util.PortionBound,
        to: com.example.util.PortionBound,
        baseName: String,
        deleteSource: Boolean,
        onSuccess: (List<Long>) -> Unit,
        onError: (String) -> Unit
    ) {
        DebugLog.i("Action", "Retirer une portion de #$trackId : de $from à $to, supprimer l'original $deleteSource")
        // Barre à zéro avant même le lancement : l'écran d'attente ne doit pas
        // montrer, un instant, l'avancement de l'opération précédente.
        repository.resetOperationProgress()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val pieces = repository.planCut(trackId, from, to)
                val wasShown = repository.getTrackById(trackId)?.isSelectedForMap == true
                val newTrackIds = repository.cutPortion(trackId, pieces, baseName, deleteSource)
                val touched = pieces.flatMap { listOfNotNull(it.low, it.high) }.map { it.point.placemarkId }.toSet()
                if (!guardToolResult(trackId, newTrackIds.single(), touched, wasShown)) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onError(appContext.getString(R.string.guard_cancelled)) }
                    return@launch
                }
                if (deleteSource) trimTrash()
                DebugLog.i("Action", "cutPortion : terminé")
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onSuccess(newTrackIds) }
            } catch (e: Exception) {
                DebugLog.e("Action", "cutPortion : échec", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError(e.userMessage(appContext, R.string.err_split_failed))
                }
            }
        }
    }

    /**
     * Découpe un parcours en plusieurs, et renvoie les identifiants créés.
     *
     * La lecture des points se fait sur [kotlinx.coroutines.Dispatchers.IO] comme
     * pour la fusion : elle relit tout le parcours et n'a rien à faire sur le thread
     * principal.
     */
    fun splitTrack(
        trackId: Long,
        mode: TrackRepository.SplitMode,
        gapMillis: Long,
        baseName: String,
        deleteSource: Boolean,
        onSuccess: (List<Long>) -> Unit,
        onError: (String) -> Unit
    ) {
        DebugLog.i("Action", "Découper #$trackId : mode $mode, écart $gapMillis ms, supprimer l'original $deleteSource")
        // Barre à zéro avant même le lancement : l'écran d'attente ne doit pas
        // montrer, un instant, l'avancement de l'opération précédente.
        repository.resetOperationProgress()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val newTrackIds = repository.splitTrack(
                    sourceTrackId = trackId,
                    mode = mode,
                    gapMillis = gapMillis,
                    baseName = baseName,
                    deleteSource = deleteSource
                )
                if (deleteSource) trimTrash()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    DebugLog.i("Action", "splitTrack : terminé")
                    onSuccess(newTrackIds)
                }
            } catch (e: Exception) {
                DebugLog.e("Action", "splitTrack : échec", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    // Le message porté par l'exception est déjà rédigé pour être lu
                    // (« il n'y a rien à découper »…) : le préfixer le rendrait moins
                    // clair, pas plus.
                    onError(e.userMessage(appContext, R.string.err_split_failed))
                }
            }
        }
    }

    /**
     * Copie un parcours sans ses points immobiles (voir
     * [TrackRepository.removeStationaryPoints]). Sur [kotlinx.coroutines.Dispatchers.IO]
     * comme le découpage : la lecture parcourt tous les points.
     */
    fun removeStationaryPoints(
        trackId: Long,
        minStopSeconds: Int,
        newName: String,
        deleteSource: Boolean,
        onSuccess: (TrackRepository.StationaryCleanup) -> Unit,
        onError: (String) -> Unit
    ) {
        DebugLog.i("Action", "Nettoyer #$trackId : arrêts de $minStopSeconds s et plus, supprimer l'original $deleteSource")
        // Barre à zéro avant même le lancement : l'écran d'attente ne doit pas
        // montrer, un instant, l'avancement de l'opération précédente.
        repository.resetOperationProgress()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val wasShown = repository.getTrackById(trackId)?.isSelectedForMap == true
                val result = repository.removeStationaryPoints(
                    sourceTrackId = trackId,
                    minStopSeconds = minStopSeconds,
                    newName = newName,
                    deleteSource = deleteSource
                )
                // Le nettoyage peut toucher tous les tracés : seuls leur présence et leur
                // ordre sont surveillés.
                if (!guardToolResult(trackId, result.newTrackId, null, wasShown)) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onError(appContext.getString(R.string.guard_cancelled)) }
                    return@launch
                }
                if (deleteSource) trimTrash()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    DebugLog.i("Action", "removeStationaryPoints : terminé")
                    onSuccess(result)
                }
            } catch (e: Exception) {
                DebugLog.e("Action", "removeStationaryPoints : échec", e)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onError(e.userMessage(appContext, R.string.err_clean_failed))
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Export
    //
    // L'export relit toujours la totalité des points en base, page par page. Il ne
    // dépend jamais de la liste affichée, qui est sous-échantillonnée hors de la
    // zone visible pour les traces denses. Un fichier exporté contient donc
    // exactement les points importés.
    // ------------------------------------------------------------------

    enum class ExportFormat(val extension: String) {
        GPX(".gpx"),
        KML(".kml")
    }

    /** Avancement de l'opération longue en cours (outil, export) : voir [TrackRepository.operationProgress]. */
    val operationProgress: StateFlow<Float?> = repository.operationProgress

    private val _exportingTrackId = MutableStateFlow<Long?>(null)

    /** Le parcours en cours d'export, null sinon : la fiche montre alors la barre d'avancement. */
    val exportingTrackId: StateFlow<Long?> = _exportingTrackId.asStateFlow()

    /** Pour les captures d'écran : un export figé en cours. */
    @androidx.annotation.VisibleForTesting
    internal fun showExportingForTesting(trackId: Long?) {
        _exportingTrackId.value = trackId
    }

    private suspend fun writeTrack(track: Track, out: Appendable, format: ExportFormat) {
        val progress = repository.beginOperation(track.id, readShare = 0f)
        // Le KML lit les points deux fois (voir Exporter.writeKml) : chaque lecture
        // fait la moitié de la barre ; le GPX, une seule, fait toute la barre.
        val passes = if (format == ExportFormat.KML) 2 else 1
        val perPass = progress.totalPoints.coerceAtLeast(1L)
        var done = 0L
        val counted: ((com.example.data.model.TrackPoint) -> Unit) -> ((com.example.data.model.TrackPoint) -> Unit) = { action ->
            { point ->
                action(point)
                done++
                if (done % 2_000L == 0L) progress.written(done.toFloat() / (perPass * passes))
            }
        }
        when (format) {
            ExportFormat.GPX -> {
                val writer = Exporter.GpxWriter(out)
                writer.start(track)
                repository.forEachPoint(track.id, action = counted { writer.add(it) })
                writer.finish()
            }
            ExportFormat.KML -> {
                Exporter.writeKml(
                    out,
                    track,
                    repository.getPlacemarks(track.id),
                    com.example.util.TrackStylePreferences.getThicknessDp(appContext)
                ) { range, action -> repository.forEachPoint(track.id, range = range, action = counted(action)) }
            }
        }
        DebugLog.i("Action", "Export écrit : $done points lus en $passes lecture(s)")
    }

    private fun exportToUri(
        context: Context,
        uri: android.net.Uri,
        track: Track,
        format: ExportFormat,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        DebugLog.i("Action", "Exporter « ${track.name} » (#${track.id}) en $format vers $uri")
        // Un export à la fois : deux exports se disputeraient l'avancement
        // (operationProgress) et le parcours marqué « en cours d'export ».
        if (_selectionExport.value != null || _exportingTrackId.value != null) {
            DebugLog.w("Action", "exportToUri : refusé, un export est déjà en cours")
            onError(context.getString(R.string.selection_export_busy))
            return
        }
        // Barre à zéro avant même le lancement : l'écran d'attente ne doit pas
        // montrer, un instant, l'avancement de l'opération précédente.
        repository.resetOperationProgress()
        _exportingTrackId.value = track.id
        viewModelScope.launch(Dispatchers.IO) {
            // Le fichier à effacer en cas d'échec : celui qui porte l'extension corrigée,
            // si ensureUriExtension l'a renommé.
            var target = uri
            var opened = false
            // Un fichier entier ne s'efface plus, même si l'annonce de la réussite échoue
            // (application refermée à cet instant).
            var complete = false
            try {
                target = ensureUriExtension(context, uri, format.extension)
                val stream = openTruncating(context, target)
                    ?: throw java.io.IOException(context.getString(R.string.err_export_open))
                opened = true
                stream.use { outputStream ->
                    outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                        writeTrack(track, writer, format)
                    }
                }
                complete = true
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    DebugLog.i("Action", "exportToUri : terminé")
                    onSuccess()
                }
            } catch (e: Exception) {
                DebugLog.e("Action", "exportToUri : échec", e)
                if (!complete) deleteUnfinished(context, target, opened)
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onError(e.userMessage(context, R.string.err_export_failed))
                }
            } finally {
                _exportingTrackId.compareAndSet(track.id, null)
            }
        }
    }

    /**
     * Ouvre la destination en la vidant d'abord (mode « wt »).
     *
     * Le mode par défaut, « w », ne tronque pas le fichier chez certains fournisseurs
     * de documents : écraser un ancien export plus long laissait sa fin derrière le
     * nouveau contenu, et le GPX obtenu n'était plus lisible. Un fournisseur qui ne
     * connaîtrait pas « wt » retombe sur « w », qui vaut toujours mieux qu'un échec.
     */
    private fun openTruncating(context: Context, uri: android.net.Uri): java.io.OutputStream? =
        try {
            context.contentResolver.openOutputStream(uri, "wt")
        } catch (e: java.io.FileNotFoundException) {
            context.contentResolver.openOutputStream(uri, "w")
        } catch (e: IllegalArgumentException) {
            context.contentResolver.openOutputStream(uri, "w")
        }

    fun saveGPXToUri(
        context: Context,
        uri: android.net.Uri,
        track: Track,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = exportToUri(context, uri, track, ExportFormat.GPX, onSuccess, onError)

    fun saveKMLToUri(
        context: Context,
        uri: android.net.Uri,
        track: Track,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = exportToUri(context, uri, track, ExportFormat.KML, onSuccess, onError)

    /** Avancement d'un export de plusieurs parcours : [done] écrits sur [total]. */
    data class SelectionExport(val done: Int, val total: Int)

    private val _selectionExport = MutableStateFlow<SelectionExport?>(null)

    /**
     * L'export de la sélection de l'historique en cours, null sinon : la barre de la
     * sélection montre alors l'avancement, parcours après parcours.
     */
    val selectionExport: StateFlow<SelectionExport?> = _selectionExport.asStateFlow()

    /** Pour les captures d'écran : un export de la sélection figé en cours. */
    @androidx.annotation.VisibleForTesting
    internal fun showSelectionExportForTesting(progress: SelectionExport?) {
        _selectionExport.value = progress
    }

    /**
     * Exporte plusieurs parcours d'un coup, demandé par l'auteur depuis la sélection de
     * l'historique : dans une seule archive ZIP ([uri] : le fichier choisi), ou en un
     * fichier par parcours dans un dossier ([uri] : le dossier choisi, accès par
     * `OpenDocumentTree`). Chaque parcours passe par [writeTrack], comme l'export d'une
     * fiche : tous ses points relus en base, jamais ceux de l'affichage (invariant 3),
     * et un seul parcours en mémoire à la fois.
     *
     * Un échec n'en laisse rien de trompeur : l'archive à moitié écrite est effacée,
     * et dans un dossier seul le fichier en cours l'est, ceux déjà écrits restent
     * entiers. [onSuccess] reçoit le nombre de fichiers écrits.
     */
    fun exportTracks(
        context: Context,
        uri: android.net.Uri,
        tracks: List<Track>,
        format: ExportFormat,
        asZip: Boolean,
        onSuccess: (Int) -> Unit,
        onError: (String) -> Unit
    ) {
        DebugLog.i(
            "Action",
            "Exporter ${tracks.size} parcours en $format (${if (asZip) "ZIP" else "fichiers séparés"}) vers $uri : " +
                tracks.joinToString { "#${it.id}" }
        )
        if (tracks.isEmpty()) return
        if (_selectionExport.value != null || _exportingTrackId.value != null) {
            DebugLog.w("Action", "exportTracks : refusé, un export est déjà en cours")
            onError(context.getString(R.string.selection_export_busy))
            return
        }
        repository.resetOperationProgress()
        _selectionExport.value = SelectionExport(0, tracks.size)
        viewModelScope.launch(Dispatchers.IO) {
            val names = exportFileNames(tracks.map { it.name }, format.extension)
            var written = 0
            try {
                if (asZip) {
                    // Le fichier à effacer en cas d'échec : celui qui porte l'extension
                    // corrigée, si ensureUriExtension l'a renommé.
                    var target = uri
                    var opened = false
                    try {
                        target = ensureUriExtension(context, uri, ".zip")
                        val stream = openTruncating(context, target)
                            ?: throw java.io.IOException(context.getString(R.string.err_export_open))
                        opened = true
                        java.util.zip.ZipOutputStream(stream.buffered()).use { zip ->
                            // Le rédacteur n'est jamais fermé avant la fin : le fermer
                            // fermerait l'archive. Il est vidé à la fin de chaque entrée.
                            val writer = zip.bufferedWriter(Charsets.UTF_8)
                            tracks.forEachIndexed { index, track ->
                                _exportingTrackId.value = track.id
                                zip.putNextEntry(java.util.zip.ZipEntry(names[index]))
                                writeTrack(track, writer, format)
                                writer.flush()
                                zip.closeEntry()
                                written++
                                repository.resetOperationProgress()
                                _selectionExport.value = SelectionExport(written, tracks.size)
                            }
                            writer.flush()
                        }
                    } catch (e: Exception) {
                        deleteUnfinished(context, target, opened)
                        throw e
                    }
                } else {
                    val resolver = context.contentResolver
                    val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        uri,
                        android.provider.DocumentsContract.getTreeDocumentId(uri)
                    )
                    tracks.forEachIndexed { index, track ->
                        _exportingTrackId.value = track.id
                        // « application/octet-stream » : le fournisseur garde alors le nom
                        // tel quel. Avec un type qu'il ne connaît pas (le GPX), il
                        // ajouterait une extension de son cru.
                        val doc = android.provider.DocumentsContract.createDocument(
                            resolver, parent, "application/octet-stream", names[index]
                        ) ?: throw java.io.IOException(context.getString(R.string.err_export_open))
                        try {
                            val stream = openTruncating(context, doc)
                                ?: throw java.io.IOException(context.getString(R.string.err_export_open))
                            stream.use { out ->
                                out.bufferedWriter(Charsets.UTF_8).use { writer -> writeTrack(track, writer, format) }
                            }
                        } catch (e: Exception) {
                            // Fichier créé à l'instant : rien d'antérieur à préserver.
                            deleteUnfinished(context, doc, opened = true)
                            throw e
                        }
                        written++
                        // Avancement de l'opération remis à zéro d'abord : sinon la barre
                        // compterait un parcours de plus tout en gardant les 100 % du
                        // précédent, et sauterait en avant puis en arrière.
                        repository.resetOperationProgress()
                        _selectionExport.value = SelectionExport(written, tracks.size)
                    }
                }
                DebugLog.i("Action", "exportTracks : terminé, $written fichier(s)")
                kotlinx.coroutines.withContext(Dispatchers.Main) { onSuccess(written) }
            } catch (e: Exception) {
                DebugLog.e("Action", "exportTracks : échec après $written fichier(s) sur ${tracks.size}", e)
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onError(e.userMessage(context, R.string.err_export_failed))
                }
            } finally {
                _exportingTrackId.value = null
                _selectionExport.value = null
            }
        }
    }

    /**
     * Efface le fichier d'un export qui a échoué, plutôt que de le laisser tronqué sous un
     * nom normal. Si l'écriture n'a pas commencé ([opened] faux), seul un fichier vide l'est :
     * l'utilisateur a pu désigner un ancien export, encore intact.
     */
    private fun deleteUnfinished(context: Context, uri: android.net.Uri, opened: Boolean) {
        DebugLog.d("Action", "deleteUnfinished(uri=$uri, opened=$opened)")
        runCatching {
            if (opened || isEmptyDocument(context, uri)) {
                android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri)
            }
        }.onFailure { DebugLog.w("Action", "Fichier inachevé non effacé : ${it.message}") }
    }

    /** Vrai seulement si le fournisseur annonce une taille, et qu'elle est nulle. */
    private fun isEmptyDocument(context: Context, uri: android.net.Uri): Boolean =
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
            index != -1 && cursor.moveToFirst() && !cursor.isNull(index) && cursor.getLong(index) == 0L
        } ?: false

    private fun ensureUriExtension(context: Context, uri: android.net.Uri, expectedExtension: String): android.net.Uri {
        try {
            var displayName: String? = null
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx != -1) {
                        displayName = cursor.getString(idx)
                    }
                }
            }
            val name = displayName
            if (name != null && !name.endsWith(expectedExtension, ignoreCase = true)) {
                val newName = "$name$expectedExtension"
                val renamedUri = android.provider.DocumentsContract.renameDocument(context.contentResolver, uri, newName)
                if (renamedUri != null) {
                    return renamedUri
                }
            }
        } catch (e: Exception) {
            com.example.util.DebugLog.e("Action", "Extension $expectedExtension non ajoutée au fichier", e)
        }
        return uri
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TrackViewModel::class.java)) {
                val repo = TrackRepository.getInstance(context.applicationContext)
                @Suppress("UNCHECKED_CAST")
                return TrackViewModel(repo, context.applicationContext) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}

/** Au-delà, le garde-fou résume (« … et n autres ») : la liste doit tenir à l'écran. */
private const val MAX_WARNING_LINES = 8

/**
 * Noms des fichiers d'un export de plusieurs parcours, un par nom de [names], dans
 * l'ordre : le nom du parcours débarrassé de ce qu'un système de fichiers refuserait
 * (comme pour l'export d'une fiche), puis numéroté s'il revient — deux parcours du même
 * nom ne doivent pas s'écraser dans l'archive ni dans le dossier. Comparaison sans
 * casse : la plupart des stockages d'Android ne distinguent pas « A.gpx » de « a.gpx ».
 */
internal fun exportFileNames(names: List<String>, extension: String): List<String> {
    DebugLog.d("Action", "exportFileNames(${names.size}, $extension)")
    val used = HashSet<String>()
    return names.map { raw ->
        val base = raw.replace("[\\\\/:*?\"<>|]".toRegex(), "_")
            .replace("\\s+".toRegex(), "_")
            .trim('.', '_')
            .take(120)
            // Un émoji coupé en deux par la limite laisserait une moitié illisible.
            .trimEnd { it.isHighSurrogate() }
            .ifEmpty { "parcours" }
        var candidate = base + extension
        var n = 2
        while (!used.add(candidate.lowercase())) {
            candidate = "$base ($n)$extension"
            n++
        }
        candidate
    }
}
