package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.repository.TrackRepository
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
 * Le prolongement dessiné à la main : les points ajoutés se raccordent sans rupture,
 * restent assez rapprochés pour que le trait ne soit jamais coupé, et comptent dans
 * les statistiques.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExtendTrackTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: TrackRepository

    private val start = 1_000_000L
    private val metersPerDegLat = 111_132.0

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

    /** Cent points vers le nord, un par seconde, à 1,5 m/s ; le premier ouvre le tracé. */
    private suspend fun createTrack(): Long {
        val trackId = db.trackDao.insertTrack(
            Track(name = "Sortie", startTime = start, endTime = start + 99_000L, avgSpeed = 1.5, displayColor = 0xFF445566.toInt())
        )
        db.trackDao.insertTrackPoints(
            (0 until 100).map { i ->
                TrackPoint(
                    trackId = trackId,
                    latitude = 45.0 + i * 1.5 / metersPerDegLat,
                    longitude = 5.0,
                    altitude = 300.0,
                    speed = 1.5f,
                    timestamp = start + i * 1_000L,
                    isDiscontinuous = i == 0
                )
            }
        )
        return trackId
    }

    private fun assertNoVisibleGap(points: List<TrackPoint>) {
        assertEquals("aucune rupture", 0, points.count { it.isDiscontinuous })
        points.zipWithNext().forEach { (a, b) ->
            assertTrue("heures croissantes", b.timestamp > a.timestamp)
            assertTrue("moins de quinze secondes entre voisins", b.timestamp - a.timestamp <= 15_000L)
        }
    }

    @Test
    fun `prolonger à la fin ajoute la suite, raccordée et sans trou`() = runBlocking {
        val trackId = createTrack()
        val last = db.trackDao.getPointsForTrack(trackId).last()
        // 300 m plus au nord, en deux appuis.
        val taps = listOf(
            last.latitude + 150 / metersPerDegLat to 5.0,
            last.latitude + 300 / metersPerDegLat to 5.0
        )

        val newId = repository.extendTrack(trackId, taps, atEnd = true, newName = "Sortie", deleteSource = true)

        val points = db.trackDao.getPointsForTrack(newId)
        assertTrue("les appuis ont été redécoupés", points.size > 102)
        assertEquals(taps.last().first, points.last().latitude, 1e-9)
        assertEquals(300.0, points.last().altitude, 0.0)
        assertNoVisibleGap(points)
        val track = db.trackDao.getTrackById(newId)!!
        assertEquals("148,5 m enregistrés + 300 m dessinés", 448.5, track.totalDistance, 2.0)
        assertEquals("300 m à 1,5 m/s : 200 s de plus", 299.0, track.duration.toDouble(), 1.0)
        assertEquals(0xFF445566.toInt(), track.displayColor)
        assertNotNull("l'original part à la corbeille", db.trackDao.getTrackById(trackId)?.deletedAt)
    }

    @Test
    fun `prolonger au début place les points avant et efface l'ancienne rupture`() = runBlocking {
        val trackId = createTrack()
        val first = db.trackDao.getPointsForTrack(trackId).first()
        val taps = listOf(first.latitude - 100 / metersPerDegLat to 5.0)

        val newId = repository.extendTrack(trackId, taps, atEnd = false, newName = "Sortie", deleteSource = false)

        val points = db.trackDao.getPointsForTrack(newId)
        assertEquals(taps.first().first, points.first().latitude, 1e-9)
        assertEquals(first.latitude, points.first { it.timestamp == start }.latitude, 1e-12)
        assertNoVisibleGap(points)
        assertEquals(248.5, db.trackDao.getTrackById(newId)!!.totalDistance, 2.0)
        assertNull("l'original est gardé sur demande", db.trackDao.getTrackById(trackId)!!.deletedAt)
    }

    @Test
    fun `sans appui, rien n'est créé`() = runBlocking {
        val trackId = createTrack()

        val failure = runCatching {
            repository.extendTrack(trackId, emptyList(), atEnd = true, newName = "Sortie", deleteSource = true)
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals("aucun point ajouté à l'original", 100, db.trackDao.getPointsForTrack(trackId).size)
    }

    @Test
    fun `prolonger depuis un point du milieu ajoute une branche, sans toucher au reste`() = runBlocking {
        val trackId = createTrack()
        val points = db.trackDao.getPointsForTrack(trackId)
        val middle = points[50]
        // 150 m vers l'est depuis le milieu.
        val east = 5.0 + 150 / (111_320.0 * kotlin.math.cos(Math.toRadians(middle.latitude)))

        val newId = repository.extendFromPoint(
            trackId, com.example.util.PortionBound.at(middle), listOf(middle.latitude to east), "Branche", true
        )

        val result = db.trackDao.getPointsForTrack(newId)
        assertEquals("le parcours d'origine, intact", points.map { it.timestamp }, result.take(100).map { it.timestamp })
        val branch = result.drop(100)
        assertTrue("la branche part du point choisi, en rupture", branch.first().isDiscontinuous)
        assertEquals(middle.latitude, branch.first().latitude, 1e-9)
        assertEquals(east, branch.last().longitude, 1e-7)
        assertEquals("une seule rupture : celle de la branche", 1, result.count { it.isDiscontinuous })
        result.zipWithNext().forEach { (a, b) -> assertTrue("heures croissantes", b.timestamp > a.timestamp) }
        assertEquals(99 * 1.5 + 150.0, db.trackDao.getTrackById(newId)!!.totalDistance, 2.0)
    }

    @Test
    fun `depuis le dernier point, c'est un prolongement ordinaire`() = runBlocking {
        val trackId = createTrack()
        val points = db.trackDao.getPointsForTrack(trackId)
        val last = points.last()

        val newId = repository.extendFromPoint(
            trackId, com.example.util.PortionBound.at(last), listOf(last.latitude + 100 / metersPerDegLat to 5.0), "Suite", true
        )

        assertNoVisibleGap(db.trackDao.getPointsForTrack(newId).drop(1))
    }

    /**
     * Un fichier Google Earth de deux tracés dans un seul parcours : « Belgique », cinquante
     * points vers le nord, puis « Luxembourg », cinquante autres ailleurs. Heures
     * synthétiques, une seconde d'un point au suivant, comme à l'import d'un KML.
     */
    private suspend fun createTwoTraces(): Long {
        val belgium = db.trackDao.insertPlacemarkBlocking(com.example.data.model.TrackPlacemark(name = "Belgique", folderPath = "Étranger"))
        val luxembourg = db.trackDao.insertPlacemarkBlocking(com.example.data.model.TrackPlacemark(name = "Luxembourg", folderPath = "Étranger"))
        val trackId = db.trackDao.insertTrack(
            Track(name = "Mes traces", startTime = start, endTime = start + 99_000L, isImported = true)
        )
        db.trackDao.insertTrackPoints(
            (0 until 100).map { i ->
                val inBelgium = i < 50
                TrackPoint(
                    trackId = trackId,
                    latitude = (if (inBelgium) 50.0 else 49.6) + (i % 50) * 1.5 / metersPerDegLat,
                    longitude = if (inBelgium) 5.0 else 6.0,
                    timestamp = start + i * 1_000L,
                    isDiscontinuous = i == 0 || i == 50,
                    placemarkId = if (inBelgium) belgium else luxembourg
                )
            }
        )
        return trackId
    }

    private suspend fun exportKml(trackId: Long): String {
        val track = db.trackDao.getTrackById(trackId)!!
        val out = StringBuilder()
        com.example.util.Exporter.writeKml(out, track, repository.getPlacemarks(trackId), 3f) { range, action ->
            runBlocking { repository.forEachPoint(trackId, range = range, action = action) }
        }
        return out.toString()
    }

    private fun placemarkNames(kml: String) =
        Regex("<Placemark>\\s*<name>([^<]*)</name>").findAll(kml).map { it.groupValues[1] }.toList()

    @Test
    fun `le bout d'un tracé au milieu du fichier s'allonge à sa place`() = runBlocking {
        // Rapporté par le père de l'auteur : « l'outil prolonger ne prolonge pas mais crée
        // une nouvelle portion quand j'ouvre Earth ». Le prolongement de « Belgique »
        // ressortait en second tracé « Belgique », au bout du fichier.
        val trackId = createTwoTraces()
        val points = db.trackDao.getPointsForTrack(trackId)
        val endOfBelgium = points[49]
        val taps = listOf(endOfBelgium.latitude + 150 / metersPerDegLat to 5.0)

        val newId = repository.extendFromPoint(trackId, com.example.util.PortionBound.at(endOfBelgium), taps, "Mes traces", true)

        val result = db.trackDao.getPointsForTrack(newId)
        val added = result.subList(50, result.size - 50)
        assertTrue("le prolongement suit la Belgique", added.isNotEmpty())
        assertTrue("dans le tracé « Belgique »", added.all { it.placemarkId == endOfBelgium.placemarkId })
        assertEquals(taps.last().first, added.last().latitude, 1e-9)
        assertEquals("le Luxembourg ensuite, intact", points.drop(50).map { it.latitude }, result.takeLast(50).map { it.latitude })
        assertEquals("une seule rupture : l'entrée au Luxembourg", listOf(result.size - 50),
            result.indices.filter { result[it].isDiscontinuous })
        result.zipWithNext().forEach { (a, b) -> assertTrue("le temps ne recule jamais", b.timestamp > a.timestamp) }
        val track = db.trackDao.getTrackById(newId)!!
        assertEquals("deux fois 73,5 m, plus 150 m dessinés", 297.0, track.totalDistance, 2.0)
        assertEquals("la durée du fichier ne bouge pas", 99L, track.duration)

        val kml = exportKml(newId)
        assertEquals("pas de second « Belgique »", listOf("Belgique", "Luxembourg"), placemarkNames(kml))
        assertFalse("ni multi-géométrie", kml.contains("<MultiGeometry>"))
    }

    @Test
    fun `le début d'un tracé au milieu du fichier s'allonge à sa place`() = runBlocking {
        val trackId = createTwoTraces()
        val points = db.trackDao.getPointsForTrack(trackId)
        val startOfLuxembourg = points[50]
        val taps = listOf(startOfLuxembourg.latitude - 100 / metersPerDegLat to 6.0)

        val newId = repository.extendFromPoint(trackId, com.example.util.PortionBound.at(startOfLuxembourg), taps, "Mes traces", true)

        val result = db.trackDao.getPointsForTrack(newId)
        assertEquals("la Belgique d'abord, intacte", points.take(50).map { it.latitude }, result.take(50).map { it.latitude })
        val added = result.subList(50, result.size - 50)
        assertTrue("dans le tracé « Luxembourg »", added.all { it.placemarkId == startOfLuxembourg.placemarkId })
        assertEquals(taps.first().first, added.first().latitude, 1e-9)
        assertEquals("le premier point ajouté ouvre le tracé, à la place de l'ancien", listOf(50),
            result.indices.filter { result[it].isDiscontinuous })
        result.zipWithNext().forEach { (a, b) -> assertTrue("le temps ne recule jamais", b.timestamp > a.timestamp) }
        assertEquals(listOf("Belgique", "Luxembourg"), placemarkNames(exportKml(newId)))
    }

    @Test
    fun `un appui près du bout d'un tracé choisit ce bout, un appui au milieu non`() = runBlocking {
        val trackId = createTwoTraces()
        val points = db.trackDao.getPointsForTrack(trackId)
        val endOfBelgium = points[49]

        // Au doigt, on vise le bout un peu avant lui : 10 m plus au sud, sur le tracé.
        val nearEnd = repository.findExtendAnchor(trackId, null, null, endOfBelgium.latitude - 10 / metersPerDegLat, 5.0, 40.0)
        assertTrue("rabattu sur le bout", nearEnd!!.isVertex)
        assertEquals(endOfBelgium.id, nearEnd.point.id)

        val middle = points[25]
        val inMiddle = repository.findExtendAnchor(trackId, null, null, middle.latitude, 5.0, 10.0)
        assertTrue("au milieu, le point touché reste", inMiddle!!.point.id != endOfBelgium.id && inMiddle.point.id != points[0].id)
    }

    /**
     * Demandé par l'auteur après la 2.6.2 : une branche dessinée depuis le milieu de
     * « Belgique » partait à la fin du parcours, après « Luxembourg », et rouvrait le
     * dossier « Étranger » tout en bas du fichier exporté. Elle reste désormais dans
     * « Belgique », juste après sa fin : une ligne de plus du même tracé.
     */
    @Test
    fun `une branche depuis le milieu d'un trace reste dans ce trace`() = runBlocking {
        val trackId = createTwoTraces()
        val points = db.trackDao.getPointsForTrack(trackId)
        val middle = points[25]

        val newId = repository.extendFromPoint(
            trackId, com.example.util.PortionBound.at(middle),
            listOf(middle.latitude to 5.0 + 100 / (metersPerDegLat * 0.64)), "Mes traces", true
        )

        val result = db.trackDao.getPointsForTrack(newId)
        val names = db.trackDao.getPlacemarksForTrack(newId).associate { it.id to it.name }
        val order = result.map { names[it.placemarkId] }
        val firstLux = order.indexOf("Luxembourg")
        assertTrue("toute la Belgique, branche comprise, avant le Luxembourg", order.take(firstLux).all { it == "Belgique" })
        assertTrue("rien de la Belgique après", order.drop(firstLux).all { it == "Luxembourg" })
        assertTrue("la branche ouvre une ligne", result[50].isDiscontinuous)
        result.zipWithNext().forEach { (a, b) -> assertTrue("heures croissantes", b.timestamp > a.timestamp) }
        val kml = exportKml(newId)
        assertEquals("un seul dossier Étranger", 1, kml.split("<name>Étranger</name>").size - 1)
        assertEquals(listOf("Belgique", "Luxembourg"), placemarkNames(kml))
    }
}
