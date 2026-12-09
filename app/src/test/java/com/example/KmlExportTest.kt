package com.example

import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.util.Exporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Un parcours fusionné réunit plusieurs traces en une. Le fichier exporté doit le
 * refléter : **une seule entrée**, dont la géométrie regroupe autant de
 * `<LineString>` qu'il y a de tronçons.
 *
 * Les deux propriétés se contredisent si on n'y prend pas garde : tout mettre dans
 * un bloc de coordonnées unique donne bien une entrée, mais relie les tronçons par
 * une ligne droite à la réimportation ; un Placemark par tronçon garde les ruptures,
 * mais présente dix entrées là où l'utilisateur venait d'en fabriquer une.
 */
class KmlExportTest {

    private val track = Track(id = 1L, name = "Voyages", startTime = 1_000_000L)

    private fun point(index: Int, discontinuous: Boolean = false, color: Int? = null) = TrackPoint(
        id = index.toLong(),
        trackId = 1L,
        latitude = 45.0 + index / 1000.0,
        longitude = 6.0,
        altitude = 100.0,
        timestamp = 1_000_000L + index * 1000L,
        isDiscontinuous = discontinuous,
        segmentColor = color
    )

    private fun export(points: List<TrackPoint>, of: Track = track): String {
        val out = StringBuilder()
        Exporter.writeKml(out, of, placemarks, 5f) { range, action -> points.filter { range == null || it.id in range }.forEach(action) }
        return out.toString()
    }

    private var placemarks: Map<Long, com.example.data.model.TrackPlacemark> = emptyMap()

    private fun String.countOf(needle: String) = split(needle).size - 1

    @Test
    fun `trois troncons donnent une entree et trois lignes`() {
        val points = listOf(
            point(1), point(2),
            point(3, discontinuous = true), point(4),
            point(5, discontinuous = true), point(6)
        )

        val kml = export(points)

        assertEquals("une seule entrée attendue", 1, kml.countOf("<Placemark>"))
        assertEquals(1, kml.countOf("<MultiGeometry>"))
        assertEquals("un LineString par tronçon", 3, kml.countOf("<LineString>"))
        assertEquals(3, kml.countOf("<coordinates>"))
    }

    @Test
    fun `les pauses d un enregistrement ne creent pas d entrees separees`() {
        // Une pause, une reprise et une fusion produisent le même signal : le point
        // suivant ouvre un tronçon. Aucun des trois ne doit donner une entrée de plus
        // dans le fichier — un parcours enregistré en trois fois reste un parcours.
        val points = listOf(
            point(1), point(2), point(3),
            point(4, discontinuous = true), point(5),   // sortie de première pause
            point(6, discontinuous = true), point(7)    // sortie de seconde pause
        )

        val kml = export(points)

        assertEquals("un enregistrement reste une entrée", 1, kml.countOf("<Placemark>"))
        assertEquals("une ligne par morceau enregistré", 3, kml.countOf("<LineString>"))
    }

    @Test
    fun `un troncon unique reste une ligne simple`() {
        // Rapporté par le père de l'auteur : tout ressortait en « multi-géométrie »
        // dans Google Earth, qui ne laisse plus modifier un tel tracé à la main.
        val kml = export(listOf(point(1), point(2), point(3)))

        assertEquals(1, kml.countOf("<Placemark>"))
        assertEquals(0, kml.countOf("<MultiGeometry>"))
        assertEquals(1, kml.countOf("<LineString>"))
        assertEquals(kml.countOf("<LineString>"), kml.countOf("</LineString>"))
    }

    @Test
    fun `un trace multi-geometrie d'origine le reste, meme d'une seule ligne`() {
        placemarks = mapOf(
            1L to com.example.data.model.TrackPlacemark(id = 1, name = "Belgique", multiGeometry = true),
            2L to com.example.data.model.TrackPlacemark(id = 2, name = "Luxembourg", multiGeometry = false)
        )
        val kml = export(listOf(
            point(1).copy(placemarkId = 1), point(2).copy(placemarkId = 1),
            point(3, discontinuous = true).copy(placemarkId = 2), point(4).copy(placemarkId = 2)
        ))

        assertEquals(2, kml.countOf("<Placemark>"))
        val belgique = kml.substringAfter("<name>Belgique</name>").substringBefore("</Placemark>")
        val luxembourg = kml.substringAfter("<name>Luxembourg</name>").substringBefore("</Placemark>")
        assertTrue("multi-géométrie d'origine gardée", belgique.contains("<MultiGeometry>"))
        assertFalse("ligne simple d'origine gardée", luxembourg.contains("<MultiGeometry>"))
    }

    @Test
    fun `un trace simple coupe en deux devient une multi-geometrie`() {
        // Retirer une portion au milieu laisse deux lignes sous le même nom : seule une
        // multi-géométrie les garde dans une seule entrée.
        placemarks = mapOf(1L to com.example.data.model.TrackPlacemark(id = 1, name = "France", multiGeometry = false))
        val kml = export(listOf(
            point(1).copy(placemarkId = 1), point(2).copy(placemarkId = 1),
            point(3, discontinuous = true).copy(placemarkId = 1), point(4).copy(placemarkId = 1)
        ))

        assertEquals(1, kml.countOf("<Placemark>"))
        assertEquals(1, kml.countOf("<MultiGeometry>"))
        assertEquals(2, kml.countOf("<LineString>"))
    }

    @Test
    fun `le parcours ne porte plus de noms numerotes`() {
        // « Voyages (2) », « Voyages (3) »… trahissaient le découpage en plusieurs
        // entrées, ce que la fusion cherchait précisément à supprimer.
        val kml = export(listOf(point(1), point(2, discontinuous = true)))

        // Compté dans le Placemark seul : l'en-tête <Document> porte lui aussi le nom
        // du parcours, et le compter sur le fichier entier ferait échouer un test que
        // le code satisfait pourtant.
        val placemark = kml.substringAfter("<Placemark>").substringBefore("</Placemark>")
        assertEquals(1, placemark.countOf("<name>Voyages</name>"))
        assertTrue("aucun nom numéroté attendu", !kml.contains("Voyages ("))
    }

    @Test
    fun `les coordonnees restent en longitude latitude altitude`() {
        // L'ordre inverse de celui qu'on lit partout ailleurs : c'est la convention
        // KML, et l'intervertir enverrait les tracés à l'autre bout du monde.
        val kml = export(listOf(point(0)))

        assertTrue(kml.contains("6,45,100"))
    }

    @Test
    fun `les coordonnees tiennent sur une ligne, sans notation scientifique`() {
        // Un point par ligne, indenté, gonflait le fichier de moitié par rapport à celui
        // de Google Earth ; 1.0E-4 n'est pas un nombre que KML prévoit.
        val kml = export(listOf(point(0), point(1)).map { it.copy(longitude = 0.0001, latitude = 45.123456789012, altitude = 0.0) })

        assertTrue(kml.contains("<coordinates>0.0001,45.123456789012,0 0.0001,45.123456789012,0</coordinates>"))
        assertFalse(kml.contains("E-"))
    }

    @Test
    fun `une trace vide ne produit aucune entree`() {
        val kml = export(emptyList())

        assertEquals(0, kml.countOf("<Placemark>"))
        assertTrue(kml.contains("</kml>"))
    }

    @Test
    fun `chaque troncon ferme sa ligne avant d ouvrir la suivante`() {
        // Un </LineString> manquant produit un fichier que Google Earth refuse
        // d'ouvrir — et l'erreur ne se voit qu'à l'usage, pas à l'export.
        val kml = export(listOf(point(1), point(2, discontinuous = true)))

        assertEquals(kml.countOf("<LineString>"), kml.countOf("</LineString>"))
        assertEquals(kml.countOf("<coordinates>"), kml.countOf("</coordinates>"))
        assertEquals(kml.countOf("<MultiGeometry>"), kml.countOf("</MultiGeometry>"))
    }

    private val france = 0xFF2F7DE1.toInt()   // bleu
    private val belgique = 0xFFE8505B.toInt() // rouge

    @Test
    fun `chaque couleur de troncon garde la sienne`() {
        // Un voyage importé de Google Earth : un pays par couleur.
        val points = listOf(
            point(1, color = france), point(2, color = france),
            point(3, discontinuous = true, color = belgique), point(4, color = belgique)
        )

        val kml = export(points, track.copy(isImported = true))

        assertEquals("une entrée par couleur", 2, kml.countOf("<Placemark>"))
        assertTrue("bleu en AABBGGRR", kml.contains("<color>ffe17d2f</color>"))
        assertTrue("rouge en AABBGGRR", kml.contains("<color>ff5b50e8</color>"))
        assertEquals(2, kml.countOf("<LineString>"))
    }

    @Test
    fun `sans trace d'origine, les couleurs restent dans leur ordre`() {
        // Un enregistrement (ou une fusion de GPX) n'a pas de dossier à ranger : bleu,
        // rouge, bleu restent trois entrées, dans cet ordre, sans regroupement.
        val points = listOf(
            point(1, color = france), point(2, color = france),
            point(3, discontinuous = true, color = belgique), point(4, color = belgique),
            point(5, discontinuous = true, color = france), point(6, color = france)
        )

        val kml = export(points)

        assertEquals(3, kml.countOf("<Placemark>"))
        val colors = Regex("<color>([0-9a-f]{8})</color>").findAll(kml).map { it.groupValues[1] }.toList()
        assertEquals(listOf("ffe17d2f", "ff5b50e8", "ffe17d2f"), colors)
        assertEquals("aucune multi-géométrie", 0, kml.countOf("<MultiGeometry>"))
    }

    @Test
    fun `la couleur choisie pour le parcours s'impose a tout le trace`() {
        val points = listOf(point(1, color = france), point(2, discontinuous = true, color = belgique))

        val kml = export(points, track.copy(displayColor = 0xFF13A38A.toInt(), displayWidthDp = 8f))

        assertEquals(1, kml.countOf("<Placemark>"))
        assertTrue(kml.contains("<color>ff8aa313</color>"))
        assertTrue("l'épaisseur du parcours", kml.contains("<width>8</width>"))
        assertTrue("plus jamais le rouge d'office", !kml.contains("ff0000ff"))
    }

    @Test
    fun `l'epaisseur choisie dans l'application passe devant celle du fichier`() {
        val placemark = com.example.data.model.TrackPlacemark(id = 3, name = "Belgique", folderPath = null, color = null, width = 5f)
        val points = listOf(point(1).copy(placemarkId = 3), point(2).copy(placemarkId = 3))

        fun write(of: Track, default: Float): String {
            val out = StringBuilder()
            val writer = Exporter.KmlWriter(out, mapOf(3L to placemark), default)
            writer.start(of)
            points.forEach { writer.add(it) }
            writer.finish()
            return out.toString()
        }

        assertTrue(write(track.copy(displayWidthDp = 2f), 4f).contains("<width>2</width>"))
        assertTrue("sinon celle du fichier", write(track, 4f).contains("<width>5</width>"))
        val bare = StringBuilder().also { out ->
            Exporter.KmlWriter(out, emptyMap(), 3f).apply { start(track); points.forEach { add(it.copy(placemarkId = null)) }; finish() }
        }.toString()
        assertTrue("sinon l'épaisseur générale", bare.contains("<width>3</width>"))
    }

    @Test
    fun `la couleur exportee se relit telle quelle`() {
        val written = com.example.util.KmlColor.format(france)
        assertEquals(france, com.example.util.KmlColor.parse(written))
    }

    @Test
    fun `le GPX n'ecrit jamais de notation scientifique`() {
        // Près du méridien de Greenwich, qui traverse la France : Kotlin écrivait
        // « 5.0E-4 », que le schéma GPX (xsd:decimal) refuse.
        val out = StringBuilder()
        val writer = Exporter.GpxWriter(out)
        writer.start(track)
        writer.add(point(1).copy(latitude = 44.5, longitude = 0.0005, altitude = 0.0001, speed = 0.0002f))
        writer.finish()
        val gpx = out.toString()

        assertFalse(gpx, gpx.contains("E-"))
        assertTrue(gpx, gpx.contains("lat=\"44.5\" lon=\"0.0005\""))
        assertTrue(gpx, gpx.contains("<ele>0.0001</ele>"))
        assertTrue(gpx, gpx.contains("<speed>0.0002</speed>"))
    }

    @Test
    fun `un caractere interdit par XML dans un nom ne casse pas le fichier`() {
        val nom = "Tour\u0001 du lac\u0008 & <retour> \uD83D\uDEB2 \uD800fin"
        val kml = export(listOf(point(1), point(2)), track.copy(name = nom))

        assertTrue(kml, kml.contains("<name>Tour du lac &amp; &lt;retour&gt; \uD83D\uDEB2 fin</name>"))
        // Le fichier entier doit se relire.
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(org.xml.sax.InputSource(java.io.StringReader(kml)))
    }

    /**
     * Rapporté par le père de l'auteur après la 2.6.2 : « arrêtez de créer un nouveau
     * dossier France ». Des points d'un tracé rangé dans « France » arrivés plus loin dans
     * le parcours (fusion, prolongement) rouvraient un second dossier « France » à la fin.
     */
    @Test
    fun `un dossier n'est jamais ouvert deux fois`() {
        val sep = com.example.data.model.TrackPlacemark.FOLDER_SEPARATOR
        placemarks = mapOf(
            10L to com.example.data.model.TrackPlacemark(id = 10L, name = "Haybes", folderPath = "France${sep}Ardennes", multiGeometry = false),
            11L to com.example.data.model.TrackPlacemark(id = 11L, name = "Londres", folderPath = "Etranger", multiGeometry = false),
            12L to com.example.data.model.TrackPlacemark(id = 12L, name = "Reims", folderPath = "France${sep}Marne", multiGeometry = false),
            13L to com.example.data.model.TrackPlacemark(id = 13L, name = "Sedan", folderPath = "France${sep}Ardennes", multiGeometry = false)
        )
        fun p(i: Int, pm: Long, first: Boolean = false) = point(i, discontinuous = first).copy(placemarkId = pm)
        val points = listOf(
            p(1, 10, true), p(2, 10),
            p(3, 11, true), p(4, 11),
            // Arrivés plus loin : un tracé des Ardennes, une branche de « Haybes », la Marne.
            p(5, 13, true), p(6, 13),
            p(7, 10, true), p(8, 10),
            p(9, 12, true), p(10, 12)
        )

        val kml = export(points)

        assertEquals("un seul dossier France", 1, kml.countOf("<name>France</name>"))
        assertEquals("un seul dossier Ardennes", 1, kml.countOf("<name>Ardennes</name>"))
        assertEquals("Haybes reste une seule entrée", 1, kml.countOf("<name>Haybes</name>"))
        val order = Regex("<name>([^<]+)</name>").findAll(kml).map { it.groupValues[1] }.toList()
        assertEquals(
            listOf("Voyages", "France", "Ardennes", "Haybes", "Sedan", "Marne", "Reims", "Etranger", "Londres"),
            order
        )
        // La branche de Haybes est une seconde ligne de Haybes, à sa place.
        val haybes = kml.substringAfter("<name>Haybes</name>").substringBefore("</Placemark>")
        assertEquals(2, haybes.countOf("<LineString>"))
        assertTrue(haybes.contains("<MultiGeometry>"))
        assertEquals("aucun point perdu", points.size, kml.split("<coordinates>").drop(1).sumOf { it.substringBefore("</coordinates>").trim().split(' ').size })
    }

    @Test
    fun `un fichier deja range ressort a l'identique`() {
        val sep = com.example.data.model.TrackPlacemark.FOLDER_SEPARATOR
        placemarks = mapOf(
            10L to com.example.data.model.TrackPlacemark(id = 10L, name = "Haybes", folderPath = "France${sep}Ardennes"),
            11L to com.example.data.model.TrackPlacemark(id = 11L, name = "Londres", folderPath = "Etranger")
        )
        val points = listOf(
            point(1, true).copy(placemarkId = 10L), point(2).copy(placemarkId = 10L),
            point(3, true).copy(placemarkId = 11L), point(4).copy(placemarkId = 11L)
        )
        val streamed = StringBuilder()
        val writer = Exporter.KmlWriter(streamed, placemarks, 5f)
        writer.prepare(track)
        points.forEach(writer::survey)
        writer.start(track)
        points.forEach(writer::add)
        writer.finish()

        assertEquals(streamed.toString(), export(points))
    }
}
