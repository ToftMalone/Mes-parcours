package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Track
import com.example.data.model.TrackPlacemark
import com.example.data.model.TrackPoint
import com.example.util.Exporter
import com.example.util.Importer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Un KML exporté puis réimporté retrouve ses couleurs de tronçon et ses ruptures :
 * rapporté par le père de l'auteur, dont le voyage colorié pays par pays ressortait
 * d'une seule couleur.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KmlRoundTripTest {

    @Test
    fun `les couleurs de troncon survivent a l'export puis a l'import`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val france = 0xFF2F7DE1.toInt()
        val belgique = 0xFFE8505B.toInt()
        val points = (0 until 6).map { i ->
            TrackPoint(
                trackId = 1L,
                latitude = 45.0 + i / 1000.0,
                longitude = 6.0,
                timestamp = 1_000_000L + i * 1000L,
                isDiscontinuous = i == 3,
                segmentColor = if (i < 3) france else belgique
            )
        }
        val file = File(context.cacheDir, "voyage.kml")
        file.bufferedWriter().use { out ->
            val writer = Exporter.KmlWriter(out)
            writer.start(Track(id = 1L, name = "Voyage", startTime = 1_000_000L, isImported = true))
            points.forEach(writer::add)
            writer.finish()
        }

        val read = mutableListOf<TrackPoint>()
        Importer.importFromUri(context, Uri.fromFile(file), 7L) { read += it }

        assertEquals(6, read.size)
        assertEquals(points.map { it.segmentColor }, read.map { it.segmentColor })
        assertEquals("la rupture entre les deux pays est gardée", listOf(3), read.indices.filter { i -> i > 0 && read[i].isDiscontinuous })
    }

    /** Un fichier comme celui du père de l'auteur : dossiers imbriqués, styles partagés, tracés nommés. */
    private val googleEarthKml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <kml xmlns="http://www.opengis.net/kml/2.2" xmlns:gx="http://www.google.com/kml/ext/2.2">
        <Document>
          <name>Mes traces</name>
          <Style id="bleu"><LineStyle><color>ffe17d2f</color><width>4</width></LineStyle></Style>
          <Style id="rouge"><LineStyle><color>ff5b50e8</color><width>2.5</width></LineStyle></Style>
          <StyleMap id="carte"><Pair><key>normal</key><styleUrl>#rouge</styleUrl></Pair></StyleMap>
          <Folder>
            <name>France</name>
            <Placemark><name>France</name><styleUrl>#bleu</styleUrl>
              <LineString><coordinates>6.0,45.0,0 6.001,45.001,0</coordinates></LineString></Placemark>
            <Folder>
              <name>A refaire</name>
              <Placemark><name>Col</name><styleUrl>#bleu</styleUrl>
                <LineString><coordinates>6.1,45.1,0 6.101,45.101,0</coordinates></LineString></Placemark>
            </Folder>
            <GroundOverlay><name>Plan du port</name><Icon><href>plan.jpg</href></Icon>
              <gx:LatLonQuad><coordinates>6.0,43.0,0 6.1,43.0,0 6.1,43.1,0 6.0,43.1,0</coordinates></gx:LatLonQuad>
            </GroundOverlay>
          </Folder>
          <Folder>
            <name>Etranger</name>
            <Placemark><name>Belgique</name><styleUrl>#carte</styleUrl>
              <MultiGeometry>
                <LineString><coordinates>4.0,50.0,0 4.001,50.001,0</coordinates></LineString>
                <LineString><coordinates>4.1,50.1,0 4.101,50.101,0</coordinates></LineString>
              </MultiGeometry></Placemark>
            <Placemark><name>Luxembourg</name>
              <Style><LineStyle><color>ff13a38a</color><width>6</width></LineStyle></Style>
              <LineString><coordinates>6.1,49.6,0 6.101,49.601,0</coordinates></LineString></Placemark>
          </Folder>
        </Document>
        </kml>
    """.trimIndent()

    private class Imported(val points: List<TrackPoint>, val placemarks: Map<Long, TrackPlacemark>, val name: String)

    private fun import(context: Context, text: String, fileName: String): Imported {
        val file = File(context.cacheDir, fileName)
        file.writeText(text)
        val placemarks = LinkedHashMap<Long, TrackPlacemark>()
        val points = mutableListOf<TrackPoint>()
        val summary = Importer.importFromUri(
            context, Uri.fromFile(file), 7L,
            onPlacemark = { p -> (placemarks.size + 1L).also { placemarks[it] = p.copy(id = it) } }
        ) { points += it }
        return Imported(points, placemarks, summary!!.name)
    }

    @Test
    fun `dossiers, noms, couleurs et epaisseurs ressortent comme ils sont entres`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = import(context, googleEarthKml, "mes-traces.kml")

        assertEquals("Mes traces", first.name)
        // L'image superposée n'est pas un tracé : ses quatre coins ne sont pas des points.
        assertEquals(10, first.points.size)
        assertTrue("aucun point sans tracé d'origine", first.points.all { it.placemarkId != null })
        assertEquals(listOf("France", "Col", "Belgique", "Luxembourg"), first.placemarks.values.map { it.name })
        assertEquals(
            listOf(listOf("France"), listOf("France", "A refaire"), listOf("Etranger"), listOf("Etranger")),
            first.placemarks.values.map { it.folders }
        )
        assertEquals(listOf(4f, 4f, 2.5f, 6f), first.placemarks.values.map { it.width })

        assertEquals("seule la Belgique était une multi-géométrie", listOf(false, false, true, false), first.placemarks.values.map { it.multiGeometry })

        val out = StringBuilder()
        Exporter.writeKml(out, Track(id = 7L, name = first.name, startTime = 0L, isImported = true), first.placemarks, 5f) { _, action ->
            first.points.forEach(action)
        }
        val kml = out.toString()
        assertEquals("les tracés simples ressortent simples", 1, kml.split("<MultiGeometry>").size - 1)

        assertEquals("une entrée par tracé", 4, kml.split("<Placemark>").size - 1)
        assertEquals("France, A refaire, Etranger", 3, kml.split("<Folder>").size - 1)
        assertTrue("pas de mention de l'application dans un fichier rendu", !kml.contains("Mes parcours"))
        assertTrue(kml.contains("<width>2.5</width>"))

        val second = import(context, kml, "export.kml")
        assertEquals(first.placemarks.values.map { it.copy(id = 0) }, second.placemarks.values.map { it.copy(id = 0) })
        assertEquals(first.points.map { it.segmentColor }, second.points.map { it.segmentColor })
        assertEquals(first.points.map { it.isDiscontinuous }, second.points.map { it.isDiscontinuous })
    }

    @Test
    fun `l'avancement de l'import monte de zero a un sans jamais reculer`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Assez de points pour que l'avancement passe par de nombreux pour cent.
        val coordinates = (0 until 20_000).joinToString(" ") { "6.${it.toString().padStart(5, '0')},45.0,0" }
        val file = File(context.cacheDir, "gros.kml")
        file.writeText(
            "<?xml version=\"1.0\"?><kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document><Placemark>" +
                "<LineString><coordinates>$coordinates</coordinates></LineString></Placemark></Document></kml>"
        )
        val steps = mutableListOf<Float?>()
        Importer.importFromUri(context, Uri.fromFile(file), 7L, onProgress = { steps += it }) { }

        val known = steps.filterNotNull()
        assertTrue("taille connue : jamais d'indéterminé", steps.none { it == null })
        assertTrue("plusieurs pas : ${known.size}", known.size >= 5)
        assertTrue("jamais en arrière", known.zipWithNext().all { (a, b) -> b >= a })
        assertTrue("la première lecture ne passe pas le dixième", known.any { it <= 0.1f })
        assertTrue("finit au bout", known.last() >= 0.99f)
    }

    @Test
    fun `un KML aux noms de dossiers recopies a l'exces est refuse`() {
        // Soixante dossiers imbriqués aux noms de 500 caractères, puis des milliers de
        // tracés d'un point : chaque tracé recopierait 30 000 caractères de chemin.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "d".repeat(500)
        val open = (1..60).joinToString("") { "<Folder><name>$name</name>" }
        val close = "</Folder>".repeat(60)
        val placemarks = (0 until 1_200).joinToString("") {
            "<Placemark><LineString><coordinates>6.${it.toString().padStart(4, '0')},45,0</coordinates></LineString></Placemark>"
        }
        val file = File(context.cacheDir, "chemins.kml")
        file.writeText("<?xml version=\"1.0\"?><kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>$open$placemarks$close</Document></kml>")
        var stored = 0L
        val result = runCatching {
            Importer.importFromUri(context, Uri.fromFile(file), 7L, onPlacemark = { stored += it.folderPath?.length ?: 0; 1L }) { }
        }
        assertTrue("import refusé", result.isFailure)
        assertTrue("arrêté à la borne : $stored", stored <= com.example.util.MAX_PLACEMARK_META_CHARS)
    }

    @Test
    fun `les coordonnees impossibles sont ecartees, le reste est importe`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val kml = File(context.cacheDir, "absurde.kml")
        kml.writeText(
            "<?xml version=\"1.0\"?><kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document><Placemark><LineString><coordinates>" +
                "6,45,0 NaN,45,0 Infinity,45,0 500,45,0 6,1000,0 6.001,45.001,1e400 6.002,45.002,NaN" +
                "</coordinates></LineString></Placemark></Document></kml>"
        )
        val points = mutableListOf<TrackPoint>()
        val summary = Importer.importFromUri(context, Uri.fromFile(kml), 7L) { points += it }!!
        assertEquals(listOf(45.0, 45.001, 45.002), points.map { it.latitude })
        assertEquals("altitudes impossibles ramenées à zéro", listOf(0.0, 0.0, 0.0), points.map { it.altitude })
        assertTrue("distance finie : ${summary.totalDistance}", summary.totalDistance > 0 && summary.totalDistance < 1_000)
        // Dates calées sur les seuls points gardés : la trace finit maintenant, pas dans le futur.
        assertTrue(points.last().timestamp <= System.currentTimeMillis())

        val gpx = File(context.cacheDir, "absurde.gpx")
        gpx.writeText(
            "<?xml version=\"1.0\"?><gpx><trk><trkseg>" +
                "<trkpt lat=\"45\" lon=\"6\"><ele>Infinity</ele><speed>NaN</speed></trkpt>" +
                "<trkpt lat=\"NaN\" lon=\"6\"/><trkpt lat=\"45\" lon=\"-999\"/>" +
                "<trkpt lat=\"45.001\" lon=\"6.001\"><ele>120</ele></trkpt>" +
                "</trkseg></trk></gpx>"
        )
        val gpxPoints = mutableListOf<TrackPoint>()
        Importer.importFromUri(context, Uri.fromFile(gpx), 7L) { gpxPoints += it }
        assertEquals(listOf(45.0, 45.001), gpxPoints.map { it.latitude })
        assertEquals(listOf(0.0, 120.0), gpxPoints.map { it.altitude })
        assertTrue(gpxPoints.all { it.speed == 0f })
    }

    @Test
    fun `un KML aux dossiers imbriques a l'exces est refuse`() {
        // Chaque dossier ouvert allonge le chemin recopié dans chaque tracé : un
        // fichier piégé faisait écrire des mégaoctets par tracé, jusqu'à remplir le
        // téléphone.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val depth = com.example.util.MAX_KML_DEPTH + 10
        val kml = buildString {
            append("<kml><Document><name>Piège</name>")
            repeat(depth) { append("<Folder><name>").append("d".repeat(500)).append("</name>") }
            append("<Placemark><LineString><coordinates>6,45 6.001,45.001</coordinates></LineString></Placemark>")
            repeat(depth) { append("</Folder>") }
            append("</Document></kml>")
        }
        val refus = runCatching { import(context, kml, "piege.kml") }.exceptionOrNull()
        assertTrue("refus attendu, obtenu : $refus", refus is org.xml.sax.SAXException)

        // Une imbrication ordinaire passe toujours.
        val ordinaire = kml.replace("<Folder><name>" + "d".repeat(500) + "</name>", "")
            .replace("</Folder>", "")
        assertEquals("Piège", import(context, ordinaire, "ordinaire.kml").name)
    }

    @Test
    fun `un nom importe est rendu sur et borne`() {
        assertEquals("Tour du lac Annecy", com.example.util.cleanImportedName("  Tour\n du\u202E lac\u0007   Annecy  "))
        assertEquals(512, com.example.util.cleanImportedName("a".repeat(5_000_000)).length)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val kml = "<kml><Document><name>Ligne 1\nLigne\u2066 2</name><Placemark><LineString>" +
            "<coordinates>6,45 6.001,45.001</coordinates></LineString></Placemark></Document></kml>"
        assertEquals("Ligne 1 Ligne 2", import(context, kml, "noms.kml").name)
    }

    @Test
    fun `un saut de plus de 100 km ouvre un troncon et n'est pas compte`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val kml = import(
            context,
            "<?xml version=\"1.0\"?><kml><Document><Placemark><name>Saut</name><LineString><coordinates>" +
                "6.0,45.0,0 6.001,45.0,0 8.0,47.0,0 8.001,47.0,0</coordinates></LineString></Placemark></Document></kml>",
            "saut.kml"
        )
        assertEquals(4, kml.points.size)
        assertEquals("seul le point après le saut ouvre un tronçon", listOf(2), kml.points.indices.filter { kml.points[it].isDiscontinuous })

        val gpx = File(context.cacheDir, "vol.gpx")
        gpx.writeText(
            "<?xml version=\"1.0\"?><gpx><trk><trkseg>" +
                "<trkpt lat=\"45.0\" lon=\"6.0\"><time>2026-01-01T10:00:00Z</time></trkpt>" +
                "<trkpt lat=\"47.0\" lon=\"8.0\"><time>2026-01-01T10:30:00Z</time></trkpt>" +
                "<trkpt lat=\"47.0\" lon=\"8.001\"><time>2026-01-01T10:30:01Z</time></trkpt>" +
                "<trkpt lat=\"52.0\" lon=\"20.0\"><time>2026-01-01T10:30:02Z</time></trkpt>" +
                "</trkseg></trk></gpx>"
        )
        val read = mutableListOf<TrackPoint>()
        Importer.importFromUri(context, Uri.fromFile(gpx), 7L) { read += it }
        assertEquals(4, read.size)
        assertEquals(
            "un vol aux heures plausibles reste continu ; un bond en une seconde est coupé",
            listOf(3), read.indices.filter { read[it].isDiscontinuous }
        )
    }
}
