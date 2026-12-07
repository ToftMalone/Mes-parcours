package com.example

import com.example.ui.component.PositionGlide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Le point de position glisse d'une position GPS à la suivante (voir [PositionGlide]) : à
 * allure régulière il avance à vitesse constante, sans s'arrêter à chaque position comme le
 * faisait la carte avant (rapporté après la 2.6 : « la carte se déplace de façon saccadée »).
 */
class PositionGlideTest {

    private val lat0 = 45.76
    private val lon0 = 1.86

    /** Longitude atteinte après [meters] vers l'est. */
    private fun east(meters: Double) = lon0 + meters / (111_320.0 * Math.cos(Math.toRadians(lat0)))

    /**
     * Roule vers l'est à [speed] m/s, une position toutes les secondes à [jitterMs] près, et
     * relève le chemin parcouru par le point affiché à chaque image de 16 ms.
     */
    private fun drive(glide: PositionGlide, seconds: Int, speed: Double, jitterMs: LongArray): List<Double> {
        val frame = 16_000_000L
        val steps = mutableListOf<Double>()
        var nextFix = 0L
        var fix = 0
        var now = 0L
        var lastLon = Double.NaN
        while (now < seconds * 1_000_000_000L) {
            if (now >= nextFix) {
                glide.moveTo(lat0, east(speed * fix), now)
                fix++
                nextFix += 1_000_000_000L + jitterMs[fix % jitterMs.size] * 1_000_000L
            }
            glide.advance(now)
            if (!lastLon.isNaN()) {
                steps += PositionGlide.metersBetween(lat0, lastLon, lat0, glide.longitude)
            }
            lastLon = glide.longitude
            now += frame
        }
        return steps
    }

    @Test
    fun `a allure reguliere le point avance a vitesse constante`() {
        val steps = drive(PositionGlide(), seconds = 12, speed = 13.9, jitterMs = longArrayOf(0))
        // Passé le démarrage, chaque image avance de la même longueur : 13,9 m/s × 16 ms.
        val steady = steps.drop(4 * 62)
        val expected = 13.9 * 0.016
        for ((i, step) in steady.withIndex()) {
            assertEquals("image $i", expected, step, expected * 0.05)
        }
    }

    @Test
    fun `un fournisseur de position irregulier n arrete jamais le point`() {
        // Écarts réels du fournisseur fusionné : quelques dizaines de millisecondes.
        val jitter = longArrayOf(0, 40, -30, 70, -50, 20, 90, -60, 10, -20, 50, -40, 30, 0, -70, 60)
        val steps = drive(PositionGlide(), seconds = 20, speed = 13.9, jitterMs = jitter)
        val steady = steps.drop(4 * 62)
        val expected = 13.9 * 0.016
        // L'ancienne carte s'arrêtait presque à chaque position (vitesse nulle), puis
        // repartait à 1,6 fois la vitesse moyenne. Ici, ni arrêt ni coup d'accélérateur.
        assertTrue("arrêt : ${steady.min()}", steady.min() > expected * 0.75)
        assertTrue("à-coup : ${steady.max()}", steady.max() < expected * 1.25)
    }

    @Test
    fun `le point ne depasse jamais la derniere position recue`() {
        val glide = PositionGlide()
        var now = 0L
        var lastFixLon = lon0
        for (fix in 0 until 10) {
            lastFixLon = east(13.9 * fix)
            glide.moveTo(lat0, lastFixLon, now)
            repeat(62) {
                now += 16_000_000L
                glide.advance(now)
                assertTrue(glide.longitude <= lastFixLon + 1e-12)
            }
        }
    }

    @Test
    fun `a l arret le point rejoint la position et s immobilise`() {
        val glide = PositionGlide()
        var now = 0L
        for (fix in 0 until 5) {
            glide.moveTo(lat0, east(13.9 * fix), now)
            now += 1_000_000_000L
        }
        // Plus de nouvelle position : le glissement en cours s'achève sur la dernière.
        now += 2_000_000_000L
        assertFalse(glide.advance(now))
        assertEquals(east(13.9 * 4), glide.longitude, 1e-12)
        assertEquals(lat0, glide.latitude, 1e-12)
    }

    @Test
    fun `une position deja atteinte ne relance aucune image`() {
        val glide = PositionGlide()
        glide.moveTo(lat0, lon0, 0L)
        // Téléphone posé : le fournisseur répète la même position chaque seconde.
        for (second in 1..5) {
            glide.moveTo(lat0, lon0, second * 1_000_000_000L)
            assertFalse(glide.advance(second * 1_000_000_000L + 16_000_000L))
        }
    }

    @Test
    fun `la premiere position est posee telle quelle`() {
        val glide = PositionGlide()
        glide.moveTo(lat0, lon0, 5_000_000_000L)
        assertEquals(lon0, glide.longitude, 0.0)
        assertFalse(glide.advance(5_016_000_000L))
    }

    @Test
    fun `un saut lointain est pose sans glisser`() {
        val glide = PositionGlide()
        glide.moveTo(lat0, lon0, 0L)
        // Sortie d'un tunnel : deux kilomètres plus loin.
        glide.moveTo(lat0, east(2_000.0), 1_000_000_000L)
        assertEquals(east(2_000.0), glide.longitude, 1e-12)
    }

    @Test
    fun `le cap tourne par l arc le plus court`() {
        val glide = PositionGlide()
        glide.turnTo(350f, 0L)
        glide.turnTo(10f, 0L)
        var now = 0L
        val seen = mutableListOf<Float>()
        while (glide.advance(now)) {
            seen += glide.bearing!!
            now += 16_000_000L
        }
        seen += glide.bearing!!
        assertEquals(10f, glide.bearing!!, 0.001f)
        // Vingt degrés en passant par le nord, jamais par le sud.
        assertTrue(seen.all { it >= 350f || it <= 10f })
        // Et d'un mouvement continu : aucune image ne tourne de plus d'un degré.
        val turns = seen.zipWithNext { a, b -> ((b - a + 540f) % 360f) - 180f }
        assertTrue(turns.all { kotlin.math.abs(it) < 1f })
    }
}
