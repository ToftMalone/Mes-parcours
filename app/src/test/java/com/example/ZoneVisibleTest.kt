package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.MapViewport
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.repository.TrackRepository
import com.example.ui.component.startsNewSegment
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.tan

/**
 * Ce que la carte dessine d'un gros parcours (plus de 60 000 points) dans la zone visible.
 *
 * Rapporté par l'auteur après la 2.6.5, vidéo à l'appui : sur le KML « Mes traces » de son
 * père, des traits droits traversaient les immeubles au zoom fort, apparaissaient ou
 * disparaissaient selon le zoom. La carte réunit la silhouette du parcours (un point sur
 * quelques centaines) et le détail de la zone ; là où le tracé sortait de la zone, son
 * dernier point était relié au point suivant de la silhouette, des centaines de points plus
 * loin, par une ligne droite qui ne suit rien.
 *
 * Deux règles, vérifiées sur la géométrie elle-même (projection de la carte) :
 * - tout trait dessiné qui touche la zone relie deux points qui se suivent vraiment ;
 * - tout vrai segment qui touche la zone est dessiné, même sans aucun point dedans (deux
 *   points d'un tracé dessiné dans Google Earth, à des kilomètres l'un de l'autre).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZoneVisibleTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: TrackRepository

    private val start = 1_000_000L
    private val metersPerDegLat = 111_132.0
    private val metersPerDegLon = 111_320.0 * cos(Math.toRadians(45.0))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = TrackRepository.createForTesting(db)
        repository.waitForPointBounds = true
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun insert(points: List<Pair<Double, Double>>, breaks: Set<Int> = emptySet()): Long {
        val trackId = db.trackDao.insertTrack(Track(name = "Mes traces", startTime = start, isImported = true))
        points.chunked(5_000).forEachIndexed { c, chunk ->
            db.trackDao.insertTrackPoints(chunk.mapIndexed { k, (lat, lon) ->
                val i = c * 5_000 + k
                TrackPoint(
                    trackId = trackId,
                    latitude = lat,
                    longitude = lon,
                    timestamp = start + i * 1_000L,
                    isDiscontinuous = i in breaks
                )
            })
        }
        return trackId
    }

    /**
     * 70 000 points en boucles de 200 m de rayon, 40 points par tour, dont le centre avance
     * de 5 m à chaque tour : un tracé qui tourne sans cesse, comme une ville parcourue en
     * tous sens. Un point de la silhouette sur dix-huit coupe donc chaque boucle en travers.
     */
    private fun loops(): List<Pair<Double, Double>> = (0 until 70_000).map { i ->
        val loop = i / 40
        val angle = 2 * PI * (i % 40) / 40
        val centerLon = 5.0 + loop * 5.0 / metersPerDegLon
        Pair(
            45.0 + 200.0 * sin(angle) / metersPerDegLat,
            centerLon + 200.0 * cos(angle) / metersPerDegLon
        )
    }

    private fun zoneAround(lat: Double, lon: Double, halfMeters: Double) = MapViewport(
        minLat = lat - halfMeters / metersPerDegLat,
        maxLat = lat + halfMeters / metersPerDegLat,
        minLon = lon - halfMeters / metersPerDegLon,
        maxLon = lon + halfMeters / metersPerDegLon,
        zoom = 17.0
    )

    // --- Géométrie du test, indépendante de celle du dépôt : échantillonnage du trait. ---

    private fun mercY(lat: Double) = ln(tan(PI / 4 + Math.toRadians(lat) / 2))

    private fun inZone(lat: Double, lon: Double, z: MapViewport) =
        lat in z.minLat..z.maxLat && lon in z.minLon..z.maxLon

    /** Le trait droit de la carte (en projection de Mercator) entre a et b touche-t-il la zone ? */
    private fun touches(a: TrackPoint, b: TrackPoint, z: MapViewport): Boolean {
        val ya = mercY(a.latitude)
        val yb = mercY(b.latitude)
        for (s in 0..2_000) {
            val t = s / 2_000.0
            val y = ya + (yb - ya) * t
            val lat = Math.toDegrees(2 * kotlin.math.atan(kotlin.math.exp(y)) - PI / 2)
            val lon = a.longitude + (b.longitude - a.longitude) * t
            if (inZone(lat, lon, z)) return true
        }
        return false
    }

    /** Les traits que la carte tire entre deux points affichés, comme `buildSegmentsFromPoints`. */
    private fun drawnPieces(shown: List<TrackPoint>): List<Pair<TrackPoint, TrackPoint>> {
        val pieces = ArrayList<Pair<TrackPoint, TrackPoint>>()
        for (i in 1 until shown.size) {
            val prev = shown[i - 1]
            val pt = shown[i]
            if (pt.isDiscontinuous || startsNewSegment(prev, pt)) continue
            pieces += prev to pt
        }
        return pieces
    }

    private suspend fun check(trackId: Long, zone: MapViewport) {
        val real = db.trackDao.getPointsForTrack(trackId)
        val shown = repository.getDisplayPoints(trackId, zone)
        val pieces = drawnPieces(shown)

        // Deux points qui se suivent dans le parcours, même si leurs identifiants sautent.
        val next = (1 until real.size).associate { real[it - 1].id to real[it].id }
        val false_ = pieces.filter { (a, b) -> next[a.id] != b.id && touches(a, b, zone) }
        assertTrue(
            "${false_.size} traits droits traversent la zone sans suivre le tracé, " +
                "par exemple ${false_.take(3).map { (a, b) -> "${a.id}→${b.id}" }}",
            false_.isEmpty()
        )

        // L'écran est au milieu de la zone, qui le déborde de 60 % de chaque côté
        // (`VIEWPORT_MARGIN`) : tout ce qui y passe doit être dessiné.
        val screen = screenOf(zone)
        val drawn = pieces.map { (a, b) -> a.id to b.id }.toHashSet()
        val missing = (1 until real.size).filter { i ->
            val a = real[i - 1]
            val b = real[i]
            !b.isDiscontinuous && touches(a, b, screen) && (a.id to b.id) !in drawn
        }
        assertTrue(
            "${missing.size} vrais segments à l'écran ne sont pas dessinés, " +
                "par exemple ${missing.take(3).map { real[it - 1].id }}",
            missing.isEmpty()
        )
    }

    private fun screenOf(zone: MapViewport): MapViewport {
        val latPad = zone.latSpan * 0.6 / 2.2
        val lonPad = zone.lonSpan * 0.6 / 2.2
        return MapViewport(zone.minLat + latPad, zone.maxLat - latPad, zone.minLon + lonPad, zone.maxLon - lonPad, zone.zoom)
    }

    @Test
    fun `aucun trait droit ne traverse la zone au zoom fort`() = runBlocking {
        val trackId = insert(loops())
        val centerLon = 5.0 + 875 * 5.0 / metersPerDegLon
        // Au centre d'une boucle, sur son anneau, puis une zone plus large.
        check(trackId, zoneAround(45.0, centerLon, 60.0))
        check(trackId, zoneAround(45.0 + 200.0 / metersPerDegLat, centerLon, 60.0))
        check(trackId, zoneAround(45.0, centerLon, 400.0))
    }

    @Test
    fun `un long segment sans point dans la zone reste dessine`() = runBlocking {
        // 70 000 points ailleurs, puis un tracé de Google Earth : deux points à 3 km l'un
        // de l'autre, qui traversent la zone sans y poser un seul point.
        val far = loops().map { (lat, lon) -> Pair(lat + 1.0, lon + 1.0) }
        val trackId = insert(far + listOf(45.0 to 4.98, 45.0 to 5.02), breaks = setOf(far.size))
        check(trackId, zoneAround(45.0, 5.0, 150.0))
    }

    @Test
    fun `un long segment au fond d un virage reste dessine meme si la silhouette passe a cote`() = runBlocking {
        // Un tracé en U : il descend à l'ouest, traverse la zone d'un seul long segment, puis
        // remonte à l'est. Les deux points de la silhouette qui l'encadrent sont haut sur
        // les deux branches : leur corde passe à deux kilomètres de la zone.
        val far = loops().map { (lat, lon) -> Pair(lat + 1.0, lon + 1.0) }
        val west = (0 until 100).map { k -> Pair(45.2 + (99 - k) * 0.002, 4.9) }
        val east = (0 until 100).map { k -> Pair(45.2 + k * 0.002, 5.1) }
        val trackId = insert(far + west + east, breaks = setOf(far.size))
        check(trackId, zoneAround(45.2, 5.0, 150.0))
    }

    @Test
    fun `des identifiants entrecoupes par un autre parcours ne coupent pas le trace`() = runBlocking {
        // Un import fait pendant un enregistrement ou un nettoyage : les points de l'autre
        // parcours se glissent entre les lots, un par un ou par centaines, et les
        // identifiants de celui-ci ne se suivent plus. À mi-parcours, un trou de deux
        // milliards d'identifiants (des centaines de coupes faites entre-temps) : les
        // emprises suivent le nombre de points, pas l'écart des identifiants.
        val trackId = db.trackDao.insertTrack(Track(name = "Mes traces", startTime = start, isImported = true))
        val other = db.trackDao.insertTrack(Track(name = "En cours", startTime = start))
        fun foreign() = TrackPoint(trackId = other, latitude = 10.0, longitude = 10.0, timestamp = start)
        loops().chunked(100).forEachIndexed { c, chunk ->
            db.trackDao.insertTrackPoints(chunk.mapIndexed { k, (lat, lon) ->
                TrackPoint(trackId = trackId, latitude = lat, longitude = lon, timestamp = start + (c * 100 + k) * 1_000L)
            })
            when {
                c == 350 -> db.trackDao.insertTrackPoint(foreign().copy(id = 2_000_000_000L))
                c % 2 == 0 -> db.trackDao.insertTrackPoint(foreign())
                else -> db.trackDao.insertTrackPoints(List(150) { foreign() })
            }
        }
        val centerLon = 5.0 + 875 * 5.0 / metersPerDegLon
        check(trackId, zoneAround(45.0, centerLon, 60.0))
        check(trackId, zoneAround(45.0 + 200.0 / metersPerDegLat, centerLon, 60.0))
        check(trackId, zoneAround(45.0, centerLon, 400.0))
        // Là où passe le trou de deux milliards : la boucle 350 × 100 / 40 = 875, la même.
        check(trackId, zoneAround(45.0 - 200.0 / metersPerDegLat, centerLon, 60.0))
    }

    @Test
    fun `le detail sous-echantillonne d une zone tres dense reste continu`() = runBlocking {
        // Plus de 40 000 points dans la zone : le détail est pris à pas régulier, et les
        // traits entre deux points retenus de la zone doivent rester, sans quoi tout
        // disparaîtrait au zoom large.
        val dense = (0 until 90_000).map { i ->
            val angle = 2 * PI * i / 400
            Pair(45.0 + 300.0 * sin(angle) / metersPerDegLat, 5.0 + (300.0 * cos(angle) + i * 0.001) / metersPerDegLon)
        }
        // Un dernier point à 100 km : la zone ne couvre plus l'emprise du parcours, la
        // carte ne se contente donc pas de la silhouette.
        val trackId = insert(dense + listOf(46.0 to 6.0), breaks = setOf(dense.size))
        val zone = zoneAround(45.0, 5.0, 2_000.0)
        val shown = repository.getDisplayPoints(trackId, zone)
        val pieces = drawnPieces(shown)
        val inside = pieces.count { (a, b) -> inZone(a.latitude, a.longitude, zone) && inZone(b.latitude, b.longitude, zone) }
        assertTrue("le détail de la zone n'est plus dessiné ($inside traits)", inside > shown.size * 9 / 10)
    }
}
