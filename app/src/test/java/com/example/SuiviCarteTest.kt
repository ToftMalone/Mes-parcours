package com.example

import android.content.Context
import android.os.Looper
import android.preference.PreferenceManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.TrackPoint
import com.example.ui.component.MapViewContainer
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.cos
import kotlin.math.hypot

/**
 * La carte suit la position sans à-coups. Rapporté par le père de l'auteur après la 2.6 :
 * « en se déplaçant, la carte avance de façon saccadée, Waze c'est fluide ». Filmé image par
 * image avant correction, à 50 km/h au zoom 17 : le point bleu sautait d'environ 17 px à
 * chaque position puis la carte le rattrapait en accélérant et en freinant, la carte du mode
 * Direction pivotait d'une dizaine de degrés d'un coup une fois par seconde dans un virage,
 * chaque position reconstruisait les calques, et la zone visible était republiée à chaque
 * image (222 fois en 14 s), donc les tracés affichés relus deux fois par seconde.
 *
 * Les six premiers tests échouent sur le code d'avant (vérifié) ; les trois derniers
 * verrouillent le bout de trace qui relie la trace en direct au point bleu, nouveau.
 *
 * Les deux horloges sont arrêtées puis avancées ensemble, 16 ms à la fois : celle de Compose
 * (effets, boucle d'images du glissement) et celle des images d'Android (les animations
 * d'osmdroid, dont dépendait l'ancien suivi). Rien n'est dessiné : les positions se lisent
 * sur la carte et ses repères.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class SuiviCarteTest {

    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val lat0 = 45.76
    private val lon0 = 1.86

    /** Mètres par pixel au zoom [zoom] (tuiles de 256 px, comme sur le téléphone). */
    private fun metersPerPixel(zoom: Double) = 156_543.03392 * cos(Math.toRadians(lat0)) / Math.pow(2.0, zoom)

    private fun findMap(v: android.view.View): MapView? = when (v) {
        is MapView -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findMap(v.getChildAt(it)) }
        else -> null
    }

    /** Ce qu'on relève à chaque image. */
    private class Frame(
        val t: Long,
        val center: GeoPoint,
        val dot: GeoPoint?,
        val trailEnd: GeoPoint?,
        val orientation: Float,
        val startMarker: Any?,
        val viewports: Int
    )

    /** Une carte de l'onglet Enregistrer, pilotée image par image. */
    private inner class Scene(
        mapMode: String,
        val zoom: Double,
        tracking: Boolean = true,
        follow: Boolean = true
    ) {
        val location = mutableStateOf<TrackPoint?>(null)
        val points = mutableStateOf(listOf<TrackPoint>())
        val paused = mutableStateOf(false)
        val following = mutableStateOf(follow)
        val recenter = mutableIntStateOf(0)
        val viewports = AtomicInteger()
        val map: MapView
        var t = 0L
        private var lat = lat0
        private var lon = lon0
        private var pendingPoint: TrackPoint? = null

        init {
            val context = ApplicationProvider.getApplicationContext<Context>()
            PreferenceManager.getDefaultSharedPreferences(context).edit().putString("pref_map_mode", mapMode).commit()
            val first = TrackPoint(trackId = 1, latitude = lat0, longitude = lon0, timestamp = 1_000L, isDiscontinuous = true)
            location.value = first
            if (tracking) points.value = listOf(first)
            compose.setContent {
                MyApplicationTheme {
                    MapViewContainer(
                        points = points.value,
                        modifier = Modifier.fillMaxSize(),
                        currentUserLocation = location.value,
                        isCurrentTracking = tracking,
                        isPaused = paused.value,
                        recenterTrigger = recenter.intValue,
                        isAutoFollowActive = following.value,
                        onAutoFollowChanged = { following.value = it },
                        initialCenterLat = lat0,
                        initialCenterLng = lon0,
                        initialZoom = zoom,
                        onViewportChanged = { viewports.incrementAndGet() }
                    )
                }
            }
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            ShadowChoreographer.setPaused(true)
            ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
            map = compose.runOnUiThread { findMap(compose.activity.window.decorView)!! }
            repeat(60) { step() }
        }

        fun step() {
            compose.mainClock.advanceTimeBy(16)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            t += 16
        }

        /**
         * Roule [seconds] secondes à [speed] m/s, cap donné par [heading] (degrés, selon le
         * temps), une position par seconde à quelques dizaines de millisecondes près, comme le
         * fournisseur de position fusionné. Enregistré : le service publie la position, puis
         * écrit le même point en base une image plus tard. Relève chaque image.
         */
        fun drive(
            seconds: Int,
            speed: Double,
            heading: (Long) -> Double = { 90.0 },
            record: Boolean = true,
            discontinuousFirst: Boolean = false
        ): List<Frame> {
            val jitter = longArrayOf(0, 40, -30, 70, -50, 20, 90, -60, 10, -20, 50, -40, 30, 0, -70, 60)
            val frames = mutableListOf<Frame>()
            val end = t + seconds * 1000L
            var nextFix = t + 1000L
            var fix = 0
            var firstFix = discontinuousFirst
            while (t < end) {
                pendingPoint?.let { points.value = points.value + it; pendingPoint = null }
                if (t >= nextFix) {
                    val rad = Math.toRadians(heading(t))
                    lat += speed * cos(rad) / 111_320.0
                    lon += speed * kotlin.math.sin(rad) / (111_320.0 * cos(Math.toRadians(lat)))
                    val p = TrackPoint(trackId = 1, latitude = lat, longitude = lon, timestamp = 1_000L + t, isDiscontinuous = firstFix)
                    firstFix = false
                    location.value = p
                    if (record) pendingPoint = p
                    fix++
                    nextFix += 1000L + jitter[fix % jitter.size]
                }
                step()
                frames += compose.runOnUiThread { frame() }
            }
            return frames
        }

        private fun frame(): Frame {
            val c = map.mapCenter
            val dot = map.overlays.filterIsInstance<Marker>().lastOrNull()?.position
            val trailEnd = map.overlays.filterIsInstance<Polyline>().lastOrNull()?.actualPoints?.lastOrNull()
            return Frame(t, GeoPoint(c.latitude, c.longitude), dot?.let { GeoPoint(it.latitude, it.longitude) },
                trailEnd?.let { GeoPoint(it.latitude, it.longitude) }, map.mapOrientation,
                map.overlays.filterIsInstance<Marker>().firstOrNull(), viewports.get())
        }

        fun pixels(a: GeoPoint, b: GeoPoint): Double {
            val dy = (b.latitude - a.latitude) * 111_320.0
            val dx = (b.longitude - a.longitude) * 111_320.0 * cos(Math.toRadians((a.latitude + b.latitude) / 2))
            return hypot(dx, dy) / metersPerPixel(zoom)
        }
    }

    /** Images d'après le démarrage : le glissement a trouvé son allure. */
    private fun List<Frame>.steady() = drop(3 * 62)

    @Test
    fun le_point_bleu_reste_au_centre_de_la_carte_qui_le_suit() {
        val scene = Scene("2d", zoom = 18.0)
        val frames = scene.drive(seconds = 10, speed = 13.9).steady()
        val worst = frames.maxOf { scene.pixels(it.center, it.dot!!) }
        // Avant : 34 px au zoom 18 à chaque position (17 px au zoom 17), puis rattrapé.
        assertTrue("point bleu à $worst px du centre", worst <= 2.0)
    }

    @Test
    fun le_point_bleu_avance_d_un_mouvement_continu() {
        val scene = Scene("2d", zoom = 18.0)
        val frames = scene.drive(seconds = 10, speed = 13.9).steady()
        val steps = frames.zipWithNext { a, b -> scene.pixels(a.dot!!, b.dot!!) }
        val mean = steps.average()
        // Avant : immobile entre deux positions, puis un bond d'une seconde de trajet d'un coup.
        assertTrue("arrêt : ${steps.min()} px pour $mean", steps.min() > mean * 0.6)
        assertTrue("bond : ${steps.max()} px pour $mean", steps.max() < mean * 1.6)
    }

    @Test
    fun en_mode_direction_la_carte_tourne_sans_a_coups() {
        val scene = Scene("3d", zoom = 18.0)
        // Tout droit vers l'est, puis un virage à gauche de 90° en cinq secondes.
        val frames = scene.drive(seconds = 14, speed = 13.9, heading = { t ->
            val inTurn = ((t - 5_000L).coerceIn(0L, 5_000L)) / 5_000.0
            90.0 - 90.0 * inTurn
        }).steady()
        val turns = frames.zipWithNext { a, b -> kotlin.math.abs(((b.orientation - a.orientation) + 540f) % 360f - 180f) }
        // Avant : une dizaine de degrés d'un coup, une fois par seconde.
        assertTrue("rotation de ${turns.max()}° en une image", turns.max() < 1f)
        assertTrue("la carte a bien tourné", kotlin.math.abs(frames.last().orientation - frames.first().orientation) > 30f)
    }

    @Test
    fun une_position_ne_reconstruit_pas_les_calques() {
        val scene = Scene("2d", zoom = 18.0)
        val frames = scene.drive(seconds = 8, speed = 13.9)
        // Le repère de départ reste le même objet : les calques n'ont pas été refaits. Avant,
        // chaque position les refaisait tous, trace en direct recopiée en entier comprise.
        val distinct = frames.map { System.identityHashCode(it.startMarker) }.distinct()
        assertEquals("calques refaits ${distinct.size - 1} fois", 1, distinct.size)
    }

    @Test
    fun le_suivi_ne_republie_pas_la_zone_a_chaque_image() {
        val scene = Scene("2d", zoom = 18.0)
        val frames = scene.drive(seconds = 10, speed = 13.9)
        val published = frames.last().viewports - frames.first().viewports
        // Avant : à chaque image de l'animation d'osmdroid (222 fois en 14 s), d'où une relecture
        // des tracés affichés toutes les demi-secondes. Le sondage du suivi republie quand on
        // s'est assez déplacé.
        assertTrue("zone publiée $published fois en 10 s", published <= 5)
    }

    @Test
    fun localiser_ramene_la_carte_en_douceur() {
        val scene = Scene("2d", zoom = 18.0, follow = false)
        scene.drive(seconds = 6, speed = 13.9)
        // Le point bleu est parti hors du centre ; « localiser » ramène la carte sur lui.
        scene.following.value = true
        scene.recenter.intValue++
        val frames = scene.drive(seconds = 2, speed = 13.9)
        val gaps = frames.map { scene.pixels(it.center, it.dot!!) }
        assertTrue("au départ, la carte est loin du point : ${gaps.first()} px", gaps.first() > 50.0)
        // Une demi-seconde plus tard, elle le suit.
        assertTrue(gaps.drop(40).all { it <= 2.0 })
        // Sans saut : aucune image ne déplace la carte de plus d'un dixième du chemin.
        val moves = frames.zipWithNext { a, b -> scene.pixels(a.center, b.center) }
        assertTrue("saut de ${moves.max()} px", moves.max() < gaps.first() / 10)
    }

    @Test
    fun la_trace_en_direct_s_arrete_au_point_bleu() {
        val scene = Scene("2d", zoom = 18.0)
        val frames = scene.drive(seconds = 8, speed = 25.0).steady()
        // La trace va jusqu'au point bleu, qui a un peu plus d'une position de retard sur la
        // dernière reçue : elle ne le dépasse jamais, et ne s'arrête jamais avant lui.
        val worst = frames.maxOf { scene.pixels(it.trailEnd!!, it.dot!!) }
        assertTrue("fin de trace à $worst px du point bleu", worst < 0.5)
    }

    @Test
    fun en_pause_la_trace_ne_suit_pas_le_point_bleu() {
        val scene = Scene("2d", zoom = 18.0)
        scene.drive(seconds = 4, speed = 13.9)
        val lastRecorded = scene.points.value.last()
        scene.paused.value = true
        val frames = scene.drive(seconds = 4, speed = 13.9, record = false).steady()
        val end = frames.last()
        // Le point bleu continue d'avancer, la trace reste au dernier point enregistré.
        assertTrue(scene.pixels(end.trailEnd!!, GeoPoint(lastRecorded.latitude, lastRecorded.longitude)) < 0.5)
        assertTrue(scene.pixels(end.dot!!, end.trailEnd) > 20.0)
    }

    @Test
    fun a_la_reprise_aucun_trait_ne_relie_la_pause() {
        val scene = Scene("2d", zoom = 18.0)
        scene.drive(seconds = 4, speed = 13.9)
        scene.paused.value = true
        scene.drive(seconds = 3, speed = 13.9, record = false)
        val pausedAt = scene.points.value.last()
        scene.paused.value = false
        // Premier point après la reprise : il ouvre un nouveau tronçon.
        val frames = scene.drive(seconds = 2, speed = 13.9, discontinuousFirst = true)
        for (frame in frames) {
            // Rien ne part du point de la pause vers le point bleu.
            val tail = frame.trailEnd!!
            assertTrue(scene.pixels(tail, GeoPoint(pausedAt.latitude, pausedAt.longitude)) < 0.5)
        }
    }
}
