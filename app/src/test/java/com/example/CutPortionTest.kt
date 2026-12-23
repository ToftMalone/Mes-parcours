package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.repository.TrackRepository
import com.example.util.CutPiece
import com.example.util.PortionBound
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Le retrait d'une portion choisie sur la carte : ce qui reste avant et après devient
 * un morceau chacun, la portion disparaît, l'original reste intact sauf demande.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CutPortionTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: TrackRepository

    private val start = 1_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = TrackRepository.createForTesting(db)
        // Recopie en tranches de trois identifiants : chaque outil passe par plusieurs
        // tranches, comme sur un vrai fichier de millions de points.
        repository.copyChunkIds = 3
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Cent points vers le nord, un par seconde, cinq mètres d'écart. */
    private suspend fun createTrack(count: Int = 100): Pair<Long, List<TrackPoint>> {
        val trackId = db.trackDao.insertTrack(Track(name = "Sortie", startTime = start, displayColor = 0xFF445566.toInt()))
        db.trackDao.insertTrackPoints(
            (0 until count).map { i ->
                TrackPoint(
                    trackId = trackId,
                    latitude = 45.0 + i * 5 / 111_132.0,
                    longitude = 5.0,
                    timestamp = start + i * 1_000L
                )
            }
        )
        return trackId to db.trackDao.getPointsForTrack(trackId)
    }

    private fun at(point: TrackPoint) = PortionBound.at(point)

    @Test
    fun `la portion du milieu disparaît et le reste tient en un seul parcours`() = runBlocking {
        val (trackId, points) = createTrack()

        val ids = repository.cutPortion(trackId, at(points[40]), at(points[59]), "Sortie", false)

        assertEquals(1, ids.size)
        val kept = db.trackDao.getPointsForTrack(ids[0])
        assertEquals("les deux bornes restent, chacune au bout de son côté", 82, kept.size)
        assertEquals(points[40].timestamp, kept[40].timestamp)
        assertEquals(points[59].timestamp, kept[41].timestamp)
        assertFalse("le début n'ouvre pas de rupture", kept.first().isDiscontinuous)
        assertTrue("la suite ouvre un nouveau tronçon", kept[41].isDiscontinuous)
        assertEquals(1, kept.count { it.isDiscontinuous })
        assertEquals("Sortie", db.trackDao.getTrackById(ids[0])!!.name)
        // 40 + 40 intervalles de cinq mètres : rien n'est compté à travers le trou.
        assertEquals(400.0, db.trackDao.getTrackById(ids[0])!!.totalDistance, 1.0)
        assertEquals(0xFF445566.toInt(), db.trackDao.getTrackById(ids[0])!!.displayColor)
        assertEquals("l'original reste", 100, db.trackDao.getPointsForTrack(trackId).size)
    }

    @Test
    fun `une portion au bout ne laisse que le début, sans rupture`() = runBlocking {
        val (trackId, points) = createTrack()

        val ids = repository.cutPortion(trackId, at(points[80]), at(points[99]), "Sortie", true)

        assertEquals(1, ids.size)
        val kept = db.trackDao.getPointsForTrack(ids[0])
        assertEquals(81, kept.size)
        assertEquals(points[80].timestamp, kept.last().timestamp)
        assertEquals(0, kept.count { it.isDiscontinuous })
        assertNotNull("l'original part à la corbeille sur demande", db.trackDao.getTrackById(trackId)?.deletedAt)
    }

    @Test
    fun `une portion au début ne laisse que la fin, sans rupture`() = runBlocking {
        val (trackId, points) = createTrack()

        val ids = repository.cutPortion(trackId, at(points[0]), at(points[19]), "Sortie", false)

        val kept = db.trackDao.getPointsForTrack(ids[0])
        assertEquals(81, kept.size)
        assertEquals(points[19].timestamp, kept.first().timestamp)
        assertEquals(0, kept.count { it.isDiscontinuous })
    }

    @Test
    fun `les bornes peuvent être données dans les deux sens`() = runBlocking {
        val (trackId, points) = createTrack()

        val ids = repository.cutPortion(trackId, at(points[59]), at(points[40]), "Sortie", false)

        assertEquals(82, db.trackDao.getPointsForTrack(ids[0]).size)
    }

    @Test
    fun `tout retirer est refusé`() = runBlocking {
        val (trackId, points) = createTrack()

        val failure = runCatching {
            repository.cutPortion(trackId, at(points[0]), at(points[99]), "Sortie", true)
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals("rien n'est supprimé", 100, db.trackDao.getPointsForTrack(trackId).size)
    }

    @Test
    fun `la coupe tombe là où l'on a touché, même entre deux points`() = runBlocking {
        val (trackId, points) = createTrack()
        val step = 5 / 111_132.0

        // Deux appuis à mi-chemin entre deux points, un peu à côté du tracé.
        val from = repository.findPortionBound(trackId, points[38].id, points[45].id, 45.0 + 40.5 * step, 5.00002, 30.0)!!
        val to = repository.findPortionBound(trackId, points[55].id, points[62].id, 45.0 + 58.5 * step, 4.99998, 30.0)!!

        assertEquals(points[40].id, from.beforeId)
        assertEquals(points[41].id, from.afterId)
        assertEquals(0.5, from.fraction, 0.05)
        assertEquals(points[58].id, to.beforeId)

        val ids = repository.cutPortion(trackId, from, to, "Sortie", false)
        val kept = db.trackDao.getPointsForTrack(ids[0])
        assertEquals("deux points fabriqués aux bornes", 84, kept.size)
        assertEquals(45.0 + 40.5 * step, kept[41].latitude, 1e-7)
        assertEquals(5.0, kept[41].longitude, 1e-9)
        assertEquals(45.0 + 58.5 * step, kept[42].latitude, 1e-7)
        assertTrue("la suite repart de la fin, en ouvrant un tronçon", kept[42].isDiscontinuous)
        assertEquals(1, kept.count { it.isDiscontinuous })
        assertEquals(405.0, db.trackDao.getTrackById(ids[0])!!.totalDistance, 1.0)
        assertEquals(90.0, repository.measurePortion(trackId, listOf(CutPiece(from, to))), 0.5)
    }

    @Test
    fun `un appui tout près d'un point se pose sur lui`() = runBlocking {
        val (trackId, points) = createTrack()
        val step = 5 / 111_132.0

        val bound = repository.findPortionBound(trackId, points[10].id, points[20].id, 45.0 + 15.05 * step, 5.0, 30.0)!!

        assertTrue(bound.isVertex)
        assertEquals(points[15].id, bound.point.id)
    }

    /** Trois tronçons de dix points : 0–9, 10–19, 20–29, chacun ouvert par une rupture. */
    private suspend fun createSegmentedTrack(shown: Boolean = true): Pair<Long, List<TrackPoint>> {
        val trackId = db.trackDao.insertTrack(Track(name = "Voyage", startTime = start, isSelectedForMap = shown))
        db.trackDao.insertTrackPoints(
            (0 until 30).map { i ->
                TrackPoint(
                    trackId = trackId,
                    latitude = 45.0 + i * 5 / 111_132.0,
                    longitude = 5.0,
                    timestamp = start + i * 1_000L,
                    isDiscontinuous = i == 10 || i == 20
                )
            }
        )
        return trackId to db.trackDao.getPointsForTrack(trackId)
    }

    @Test
    fun `un appui sur un tronçon du milieu le retire tout entier`() = runBlocking {
        val (trackId, points) = createSegmentedTrack()

        val segment = repository.findSegment(trackId, points[14].id)!!
        assertEquals(points[10].id, segment.first.id)
        assertEquals(points[19].id, segment.last.id)
        assertEquals(9 * 5.0, segment.distanceMeters, 0.5)

        val newId = repository.removeSegment(segment)
        val kept = db.trackDao.getPointsForTrack(newId)
        assertEquals(20, kept.size)
        assertEquals(points[9].timestamp, kept[9].timestamp)
        assertEquals(points[20].timestamp, kept[10].timestamp)
        assertTrue("le tronçon suivant reste séparé", kept[10].isDiscontinuous)
        assertEquals(1, kept.count { it.isDiscontinuous })
        val track = db.trackDao.getTrackById(newId)!!
        assertEquals("Voyage", track.name)
        assertTrue("reste affiché sur la carte", track.isSelectedForMap)
        assertNotNull("l'original part à la corbeille", db.trackDao.getTrackById(trackId)?.deletedAt)
    }

    @Test
    fun `le premier et le dernier tronçon se retirent aussi`() = runBlocking {
        val (trackId, points) = createSegmentedTrack()
        val withoutFirst = repository.removeSegment(repository.findSegment(trackId, points[3].id)!!)
        val kept = db.trackDao.getPointsForTrack(withoutFirst)
        assertEquals(20, kept.size)
        assertEquals(points[10].timestamp, kept.first().timestamp)
        assertFalse(kept.first().isDiscontinuous)

        val lastPoints = kept
        val withoutLast = repository.removeSegment(repository.findSegment(withoutFirst, lastPoints[25 - 10].id)!!)
        val rest = db.trackDao.getPointsForTrack(withoutLast)
        assertEquals(10, rest.size)
        assertEquals(points[19].timestamp, rest.last().timestamp)
        assertEquals(0, rest.count { it.isDiscontinuous })
    }

    @Test
    fun `le seul tronçon d'un parcours ne se retire pas`() = runBlocking {
        val (trackId, points) = createTrack(20)
        val segment = repository.findSegment(trackId, points[5].id)!!
        val failure = runCatching { repository.removeSegment(segment) }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertNull(db.trackDao.getTrackById(trackId)?.deletedAt)
    }

    @Test
    fun `l'aperçu reste léger et garde le dernier point`() = runBlocking {
        val (trackId, points) = createTrack(10_000)

        val preview = repository.getPreviewPoints(trackId, maxPoints = 1_000)

        assertTrue(preview.size in 1_000..1_001)
        assertEquals(points.last().id, preview.last().id)
        assertEquals(points.first().id, preview.first().id)
    }

    @Test
    fun `l'aperçu marque un trou de temps comme une rupture`() = runBlocking {
        val trackId = db.trackDao.insertTrack(Track(name = "Trou", startTime = start))
        db.trackDao.insertTrackPoints(
            (0 until 1_000).map { i ->
                // Un trou de dix minutes au point 500, sans rupture déclarée.
                val delay = if (i >= 500) 600_000L else 0L
                TrackPoint(
                    trackId = trackId,
                    latitude = 45.0 + i * 5 / 111_132.0,
                    longitude = 5.0,
                    timestamp = start + i * 1_000L + delay
                )
            }
        )
        val points = db.trackDao.getPointsForTrack(trackId)

        val preview = repository.getPreviewPoints(trackId, maxPoints = 100)

        val after = preview.first { it.id == points[500].id }
        assertTrue("le point après le trou ouvre un tronçon", after.isDiscontinuous)
        assertEquals(
            "le point d'avant le trou est gardé",
            points[499].id,
            preview[preview.indexOf(after) - 1].id
        )
    }

    @Test
    fun `zoomé, le sélecteur rend tous les points de la zone`() = runBlocking {
        val (trackId, points) = createTrack(10_000)
        // Une zone de cent points, au milieu : le détail doit en rendre cent, pas une silhouette.
        val zone = points.subList(5_000, 5_100)

        val detail = repository.getPickerPoints(
            trackId, zone.first().latitude, zone.last().latitude, 4.99, 5.01
        )

        // La zone, plus une moitié de marge de chaque côté et le voisin de chaque bout.
        assertTrue(detail.map { it.id }.containsAll(zone.map { it.id }))
        assertTrue(detail.size in 200..202)
        assertFalse(detail.drop(1).any { it.isDiscontinuous })
    }

    @Test
    fun `zoomé au milieu d'un long segment, le trait reste dessiné`() = runBlocking {
        val trackId = db.trackDao.insertTrack(Track(name = "Earth", startTime = start))
        // Deux points à un kilomètre l'un de l'autre, comme un tracé dessiné dans Earth.
        db.trackDao.insertTrackPoints(
            listOf(45.0, 45.009).mapIndexed { i, lat ->
                TrackPoint(trackId = trackId, latitude = lat, longitude = 5.0, timestamp = start + i * 1_000L)
            }
        )

        val detail = repository.getPickerPoints(trackId, 45.0045, 45.0046, 4.9999, 5.0001)

        assertEquals(2, detail.size)
        assertFalse(detail[1].isDiscontinuous)
    }

    @Test
    fun `un appui loin du tracé ne pose rien, un appui sur un long segment s'y pose`() = runBlocking {
        val trackId = db.trackDao.insertTrack(Track(name = "Earth", startTime = start))
        db.trackDao.insertTrackPoints(
            listOf(45.0, 45.009).mapIndexed { i, lat ->
                TrackPoint(trackId = trackId, latitude = lat, longitude = 5.0, timestamp = start + i * 1_000L)
            }
        )
        val points = db.trackDao.getPointsForTrack(trackId)

        assertNull(repository.findPortionBound(trackId, points[0].id, points[1].id, 45.0045, 5.01, 30.0))
        val bound = repository.findPortionBound(trackId, points[0].id, points[1].id, 45.0045, 5.0001, 30.0)!!
        assertEquals(0.5, bound.fraction, 0.01)
    }

    @Test
    fun `sans segment affiché, l'appui trouve quand même le tracé tout près`() = runBlocking {
        val (trackId, _) = createTrack()
        val step = 5 / 111_132.0

        val bound = repository.findPortionBound(trackId, null, null, 45.0 + 70.5 * step, 5.00001, 30.0)!!

        assertEquals(0.5, bound.fraction, 0.1)
    }

    @Test
    fun `découper un parcours affiché le laisse affiché`() = runBlocking {
        val trackId = db.trackDao.insertTrack(Track(name = "Vu", startTime = start, isSelectedForMap = true))
        db.trackDao.insertTrackPoints((0 until 20).map { i ->
            TrackPoint(trackId = trackId, latitude = 45.0 + i * 5 / 111_132.0, longitude = 5.0, timestamp = start + i * 1_000L)
        })
        val points = db.trackDao.getPointsForTrack(trackId)

        val replaced = repository.cutPortion(trackId, at(points[5]), at(points[9]), "Vu", true).single()
        assertTrue(db.trackDao.getTrackById(replaced)!!.isSelectedForMap)
        val kept = repository.cutPortion(replaced, at(db.trackDao.getPointsForTrack(replaced)[2]), at(db.trackDao.getPointsForTrack(replaced)[4]), "Vu", false).single()
        assertFalse("l'original gardé reste seul affiché", db.trackDao.getTrackById(kept)!!.isSelectedForMap)
    }

    @Test
    fun `le sélecteur coupe le trait là où le tracé sort de la zone`() = runBlocking {
        val trackId = db.trackDao.insertTrack(Track(name = "Aller-retour", startTime = start))
        // Le tracé monte vers le nord, sort de la zone, puis y revient plus loin : les deux
        // morceaux visibles ne doivent pas être reliés.
        val lats = (0 until 30).map { 45.0 + it * 5 / 111_132.0 } +
            (0 until 30).map { 45.5 + it * 5 / 111_132.0 } +
            (0 until 30).map { 45.0 + (30 + it) * 5 / 111_132.0 }
        db.trackDao.insertTrackPoints(
            lats.mapIndexed { i, lat ->
                TrackPoint(trackId = trackId, latitude = lat, longitude = 5.0, timestamp = start + i * 1_000L)
            }
        )

        val detail = repository.getPickerPoints(trackId, 44.99, 45.01, 4.99, 5.01)

        // Les deux passages, chacun avec le point par lequel il quitte ou rejoint la zone.
        assertEquals(62, detail.size)
        assertEquals("le premier point de la reprise ouvre un tronçon", 1, detail.count { it.isDiscontinuous })
    }

    @Test
    fun `la distance d'une portion s'additionne point à point`() = runBlocking {
        val (trackId, points) = createTrack()

        val meters = repository.measurePortion(trackId, listOf(CutPiece(at(points[40]), at(points[59]))))

        assertEquals(19 * 5.0, meters, 1.0)
    }

    /**
     * Trois tracés d'un fichier Google Earth, dans l'ordre du fichier : [order] donne
     * chacun par son nom. « A » monte vers le nord et finit là où « B » commence ; « M »
     * est ailleurs. Vingt points chacun, cinq mètres d'écart.
     */
    private suspend fun createKml(order: List<String>): Pair<Long, Map<String, List<TrackPoint>>> {
        val trackId = db.trackDao.insertTrack(Track(name = "Mes traces", startTime = start, isImported = true))
        val starts = mapOf("A" to (45.0 to 5.0), "B" to (45.0 + 20 * 5 / 111_132.0 to 5.0), "M" to (46.0 to 6.0))
        var t = start
        for (name in order) {
            val pm = db.trackDao.insertPlacemarkBlocking(com.example.data.model.TrackPlacemark(name = name, folderPath = "France"))
            val (lat0, lon0) = starts.getValue(name)
            db.trackDao.insertTrackPoints((0 until 20).map { i ->
                TrackPoint(
                    trackId = trackId, latitude = lat0 + i * 5 / 111_132.0, longitude = lon0,
                    timestamp = t + i * 1_000L, isDiscontinuous = i == 0, placemarkId = pm
                )
            })
            t += 60_000L
        }
        val all = db.trackDao.getPointsForTrack(trackId)
        val names = db.trackDao.getPlacemarksForTrack(trackId).associate { it.id to it.name }
        return trackId to all.groupBy { names[it.placemarkId]!! }
    }

    private suspend fun countsByTrace(trackId: Long): Map<String, Int> {
        val names = db.trackDao.getPlacemarksForTrack(trackId).associate { it.id to it.name }
        return db.trackDao.getPointsForTrack(trackId).groupingBy { names[it.placemarkId]!! }.eachCount()
    }

    /**
     * Demandé par l'auteur après la 2.6.2 : deux appuis sur deux tracés différents ne
     * retirent que ce qui est entre eux, chacun restant un tracé à part. Retirer tout ce
     * qui les séparait dans l'ordre du fichier emportait aussi « M », rangé entre eux.
     */
    @Test
    fun `deux appuis sur deux traces ne retirent que ce qui est entre eux`() = runBlocking {
        val (trackId, traces) = createKml(listOf("A", "M", "B"))
        val inA = at(traces.getValue("A")[14])
        val inB = at(traces.getValue("B")[5])

        val pieces = repository.planCut(trackId, inA, inB)
        val id = repository.cutPortion(trackId, pieces, "Mes traces", false).single()

        val counts = countsByTrace(id)
        assertEquals("M, rangé entre les deux, est intact", 20, counts["M"])
        assertEquals("A garde son début jusqu'à l'appui", 15, counts["A"])
        assertEquals("B repart de l'appui", 15, counts["B"])
        // Retirés : la fin de A après l'appui, le début de B avant l'appui, à vol d'oiseau
        // 5 + 5 points de cinq mètres de chaque côté de la jonction.
        assertEquals(50.0, repository.measurePortion(trackId, pieces), 1.0)
        val kept = db.trackDao.getPointsForTrack(id)
        assertEquals("trois tracés, trois lignes", 3, kept.count { it.isDiscontinuous } + 1)
    }

    @Test
    fun `la jonction se trouve meme quand le fichier range les traces dans l'autre sens`() = runBlocking {
        val (trackId, traces) = createKml(listOf("B", "M", "A"))
        val inA = at(traces.getValue("A")[14])
        val inB = at(traces.getValue("B")[5])

        val id = repository.cutPortion(trackId, repository.planCut(trackId, inB, inA), "Mes traces", false).single()

        val counts = countsByTrace(id)
        assertEquals(20, counts["M"])
        assertEquals("A garde son début", 15, counts["A"])
        assertEquals("B garde sa fin", 15, counts["B"])
    }

    @Test
    fun `sur un meme trace, la coupe reste celle d'avant`() = runBlocking {
        val (trackId, traces) = createKml(listOf("A", "M", "B"))
        val a = traces.getValue("A")
        val pieces = repository.planCut(trackId, at(a[5]), at(a[10]))
        assertEquals(1, pieces.size)
        val id = repository.cutPortion(trackId, pieces, "Mes traces", false).single()
        assertEquals(mapOf("A" to 16, "M" to 20, "B" to 20), countsByTrace(id))
    }

    @Test
    fun `couper depuis le premier point d'un trace ne laisse pas de point seul`() = runBlocking {
        val (trackId, traces) = createKml(listOf("A", "M", "B"))
        val m = traces.getValue("M")
        val id = repository.cutPortion(trackId, at(m[0]), at(m[5]), "Mes traces", false).single()
        val kept = db.trackDao.getPointsForTrack(id)
        val names = db.trackDao.getPlacemarksForTrack(id).associate { it.id to it.name }
        val mKept = kept.filter { names[it.placemarkId] == "M" }
        assertEquals("M repart du sixième point, sans point isolé avant", 15, mKept.size)
        assertTrue(mKept.first().isDiscontinuous)
    }

    /**
     * Le garde-fou (après la 2.6.2) : un outil dont le résultat touche une trace qu'il ne
     * visait pas est signalé, et l'annulation remet tout comme avant. Ici l'ancienne coupe
     * « tout ce qui est entre les deux appuis », qui emportait M.
     */
    @Test
    fun `le garde-fou signale une trace emportee, et l'annulation remet tout`() = runBlocking {
        val (trackId, traces) = createKml(listOf("A", "M", "B"))
        val a = traces.getValue("A")[14]
        val b = traces.getValue("B")[5]
        db.trackDao.setShownOnMap(listOf(trackId), true)

        val id = repository.cutPortion(trackId, at(a), at(b), "Mes traces", true).single()
        val changes = repository.checkToolResult(trackId, id, setOf(a.placemarkId, b.placemarkId))
        val change = changes.single()
        assertEquals(com.example.util.TraceGuard.TraceChange.Kind.REMOVED, change.kind)
        assertEquals("M", change.name)
        assertEquals(listOf("France"), change.folders)

        repository.undoToolResult(trackId, id, sourceWasShown = true)
        val source = db.trackDao.getTrackById(trackId)!!
        assertEquals("l'original sort de la corbeille", null, source.deletedAt)
        assertTrue("et revient sur la carte", source.isSelectedForMap)
        assertEquals(mapOf("A" to 20, "M" to 20, "B" to 20), countsByTrace(trackId))
        assertEquals("le résultat est effacé", null, db.trackDao.getTrackById(id))
        assertTrue(db.trackDao.getPointsForTrack(id).isEmpty())
    }

    @Test
    fun `la coupe entre deux traces ne declenche pas le garde-fou`() = runBlocking {
        val (trackId, traces) = createKml(listOf("A", "M", "B"))
        val a = traces.getValue("A")[14]
        val b = traces.getValue("B")[5]
        val id = repository.cutPortion(trackId, repository.planCut(trackId, at(a), at(b)), "Mes traces", true).single()
        assertTrue(repository.checkToolResult(trackId, id, setOf(a.placemarkId, b.placemarkId)).isEmpty())
    }

    @Test
    fun `un parcours enregistre n'a pas de garde-fou`() = runBlocking {
        val (trackId, points) = createTrack()
        val id = repository.cutPortion(trackId, at(points[10]), at(points[20]), "Coupé", false).single()
        assertTrue(repository.checkToolResult(trackId, id, null).isEmpty())
    }
}
