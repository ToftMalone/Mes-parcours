package com.example

import com.example.util.TraceGuard
import com.example.util.TraceGuard.TraceChange.Kind
import com.example.util.TraceGuard.TraceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Le garde-fou des outils (voir TraceGuard) : ce qu'un outil change en dehors des
 * tracés qu'il visait, demandé par l'auteur après la 2.6.2.
 */
class TraceGuardTest {

    private fun trace(key: Long, name: String, folders: String, firstId: Long, count: Int = 10) =
        TraceInfo(key, name, folders.split("/").filter { it.isNotEmpty() }, firstId, count)

    private val avant = listOf(
        trace(1, "Belgique", "Etranger", 1),
        trace(2, "Haybes", "France/Ardennes", 11),
        trace(3, "Sedan", "France/Ardennes", 21),
        trace(4, "Reims", "France/Marne", 31)
    )

    @Test
    fun `rien de change, rien a signaler`() {
        assertTrue(TraceGuard.compare(avant, avant, setOf(2L)).isEmpty())
    }

    @Test
    fun `le trace vise peut perdre des points ou disparaitre`() {
        val apres = listOf(avant[0], avant[2], avant[3])
        assertTrue(TraceGuard.compare(avant, apres, setOf(2L)).isEmpty())
        val raccourci = avant.map { if (it.key == 2L) it.copy(count = 4) else it }
        assertTrue(TraceGuard.compare(avant, raccourci, setOf(2L)).isEmpty())
    }

    @Test
    fun `un trace non vise qui disparait est signale`() {
        val apres = listOf(avant[0], avant[1], avant[3])
        val changes = TraceGuard.compare(avant, apres, setOf(2L))
        assertEquals(1, changes.size)
        assertEquals(Kind.REMOVED, changes[0].kind)
        assertEquals("Sedan", changes[0].name)
        assertEquals(listOf("France", "Ardennes"), changes[0].folders)
    }

    @Test
    fun `un trace non vise qui perd des points est signale avec le compte`() {
        val apres = avant.map { if (it.key == 4L) it.copy(count = 7) else it }
        val change = TraceGuard.compare(avant, apres, setOf(2L)).single()
        assertEquals(Kind.CHANGED, change.kind)
        assertEquals(-3, change.delta)
    }

    @Test
    fun `un trace sorti de son dossier est signale comme deplace`() {
        // Reims passe en fin de parcours, mais reste seul dans France / Marne, après
        // Ardennes : l'export l'écrit au même endroit, rien ne bouge dans le fichier.
        val rangeAilleurs = listOf(avant[0], avant[1], avant[2], avant[3].copy(firstId = 41))
        assertTrue(TraceGuard.compare(avant, rangeAilleurs, setOf(2L)).isEmpty())
        // Haybes passe après Sedan : dans le fichier aussi.
        val inverse = listOf(avant[0], avant[2], avant[3], avant[1].copy(firstId = 41))
        assertEquals(Kind.MOVED, TraceGuard.compare(avant, inverse, setOf(4L)).single().kind)
        // Reims passe avant la Belgique : le dossier France sort avant Etranger.
        val devant = listOf(avant[3].copy(firstId = 0), avant[0], avant[1], avant[2])
        val changes = TraceGuard.compare(avant, devant, setOf(1L))
        assertTrue(changes.isNotEmpty())
        assertTrue(changes.all { it.kind == Kind.MOVED })
    }

    @Test
    fun `un trace qui apparait est signale`() {
        val apres = avant + trace(9, "Inconnu", "", 51)
        val change = TraceGuard.compare(avant, apres, setOf(2L)).single()
        assertEquals(Kind.ADDED, change.kind)
        assertEquals("Inconnu", change.name)
    }

    @Test
    fun `sans trace vise, seuls presence et ordre comptent`() {
        // Le nettoyage peut retirer des points de chaque tracé.
        val apres = avant.map { it.copy(count = it.count - 2) }
        assertTrue(TraceGuard.compare(avant, apres, null).isEmpty())
    }

    @Test
    fun `l'ordre d'export suit les dossiers, comme le fichier ecrit`() {
        val melange = listOf(
            trace(1, "Haybes", "France/Ardennes", 1),
            trace(2, "Londres", "Etranger", 11),
            trace(3, "Sedan", "France/Ardennes", 21),
            trace(4, "Reims", "France/Marne", 31)
        )
        assertEquals(listOf("Haybes", "Sedan", "Reims", "Londres"), TraceGuard.exportOrder(melange).map { it.name })
    }
}
