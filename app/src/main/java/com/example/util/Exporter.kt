package com.example.util

import com.example.data.model.Track
import com.example.data.model.TrackPlacemark
import com.example.data.model.TrackPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Génère les fichiers GPX/KML.
 *
 * L'écriture est incrémentale ([GpxWriter], [KmlWriter]) : l'appelant pousse les
 * points au fur et à mesure qu'il les lit en base, et rien n'est accumulé en
 * mémoire. Indispensable pour réexporter une trace importée de plusieurs millions
 * de points, qui ne tiendrait pas dans une String.
 */
object Exporter {

    private fun newIso8601Formatter() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    class GpxWriter(private val out: Appendable) {
        private val formatter = newIso8601Formatter()
        private val date = Date()
        private var inSeg = false

        fun start(track: Track) {
            out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            out.append("<gpx version=\"1.1\" creator=\"Mes parcours\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
            out.append("  <metadata>\n")
            out.append("    <name>${escapeXml(track.name)}</name>\n")
            out.append("    <desc>Activity: ${escapeXml(track.activityType)}</desc>\n")
            out.append("    <time>${formatTime(track.startTime)}</time>\n")
            out.append("  </metadata>\n")
            out.append("  <trk>\n")
            out.append("    <name>${escapeXml(track.name)}</name>\n")
            out.append("    <type>${escapeXml(track.activityType)}</type>\n")
        }

        fun add(pt: TrackPoint) {
            if (pt.isDiscontinuous && inSeg) {
                out.append("    </trkseg>\n")
                out.append("    <trkseg>\n")
            } else if (!inSeg) {
                out.append("    <trkseg>\n")
                inSeg = true
            }
            // Jamais `${pt.latitude}` : Kotlin écrit « 5.0E-4 » sous le millième, ce que
            // le schéma GPX (xsd:decimal) refuse. Tout point à moins de 70 m du méridien
            // de Greenwich — qui traverse la France — ressortait ainsi illisible ailleurs.
            out.append("      <trkpt lat=\"${coordinate(pt.latitude)}\" lon=\"${coordinate(pt.longitude)}\">\n")
            out.append("        <ele>${coordinate(pt.altitude)}</ele>\n")
            out.append("        <time>${formatTime(pt.timestamp)}</time>\n")
            if (pt.speed > 0f) {
                out.append("        <speed>${plain(pt.speed.toString())}</speed>\n")
            }
            out.append("      </trkpt>\n")
        }

        fun finish() {
            if (inSeg) {
                out.append("    </trkseg>\n")
            }
            out.append("  </trk>\n")
            out.append("</gpx>")
        }

        private fun formatTime(millis: Long): String {
            date.time = millis
            return formatter.format(date)
        }
    }

    /**
     * Le KML d'un parcours, rangé comme dans Google Earth : un Placemark par tracé,
     * dont la géométrie est un `<MultiGeometry>` réunissant un `<LineString>` par
     * tronçon continu, et ces Placemarks dans leurs `<Folder>`.
     *
     * Exigences à tenir ensemble :
     *
     * - **Les ruptures doivent survivre.** Tout écrire dans un unique bloc
     *   `<coordinates>` les perdrait : après une pause, une reprise ou une fusion,
     *   réimporter le fichier relierait les tronçons par une ligne droite.
     * - **Un parcours enregistré reste d'un seul tenant.** Un Placemark par tronçon
     *   présentait un parcours fusionné à partir de dix traces comme dix entrées
     *   distinctes dans Google Earth. D'où `<MultiGeometry>` : une entrée, des lignes.
     * - **Mais un tracé d'une seule ligne reste une ligne simple.** Le père de l'auteur,
     *   après un découpage : chaque tracé ressortait en « multi-géométrie » dans Google
     *   Earth, qui ne le laisse plus modifier comme un tracé ordinaire. `<MultiGeometry>`
     *   n'est écrit que si le Placemark a plusieurs lignes, ou s'il en était une dans le
     *   fichier d'origine (`TrackPlacemark.multiGeometry`). L'écriture étant en flux, le
     *   nombre de lignes de chaque Placemark est relevé par une première passe
     *   ([survey]) : [writeKml] relit donc les points deux fois.
     * - **Un KML importé ressort tel qu'il est entré** : demandé par le père de
     *   l'auteur, dont le fichier rangé en dossiers (France, Étranger, À refaire…) et
     *   en tracés nommés ressortait en une liste plate de « Mes traces », tout en
     *   rouge et d'une seule épaisseur. Les points portent leur tracé d'origine
     *   (`TrackPoint.placemarkId`, voir `TrackPlacemark`) : chacun redevient un
     *   Placemark à son nom, dans ses dossiers, à sa couleur et à son épaisseur.
     *   L'écriture étant en flux, un dossier est ouvert à l'arrivée de son premier
     *   tracé et refermé quand vient un tracé qui n'y est plus.
     * - **Les couleurs suivent l'écran** : celle choisie pour le parcours, sinon celle
     *   du tronçon (`TrackPoint.segmentColor`), sinon celle du fichier ou de la
     *   catégorie. Un `<Style>` ne vaut que pour tout un Placemark : un changement de
     *   couleur en ouvre donc un nouveau, style écrit dedans. La réimportation relit
     *   ces styles en ligne, ces noms et ces dossiers.
     */
    class KmlWriter(
        private val out: Appendable,
        /** Les tracés KML d'origine du parcours, par identifiant (`TrackDao.getPlacemarksForTrack`). */
        private val placemarks: Map<Long, TrackPlacemark> = emptyMap(),
        /**
         * Épaisseur d'un tracé qui n'en a aucune : l'épaisseur générale des Paramètres,
         * celle que l'application lui donne à l'écran.
         */
        private val defaultWidth: Float = DEFAULT_KML_WIDTH
    ) {
        private var trackName = ""
        private var placemarkOpen = false
        private var lineOpen = false
        private var forcedColor: Int? = null
        private var fallbackColor = 0
        private var trackWidth: Float? = null
        private var placemarkColor: Int? = null
        private var placemarkKey: Long? = null
        private var coordinatesWritten = false
        private val openFolders = ArrayList<String>()
        private var multiOpen = false

        /**
         * Nombre de lignes de chaque Placemark, dans l'ordre d'écriture, relevé par
         * [survey]. Vide si la première passe n'a pas eu lieu : chaque Placemark est
         * alors enveloppé dans un `<MultiGeometry>`, ce qui vaut pour tous les cas.
         */
        private val lineCounts = ArrayList<Int>()
        private var surveyColor: Int? = null
        private var surveyKey: Long? = null
        private var placemarkIndex = -1

        /** Lit l'apparence du parcours. Appelé par [start] ; à appeler avant [survey]. */
        fun prepare(track: Track) {
            trackName = track.name
            forcedColor = track.displayColor
            fallbackColor = TrackStylePreferences.resolveTrackColor(null, track.sourceColor, track.isImported, track.isMerged)
            trackWidth = track.displayWidthDp
        }

        /**
         * Première passe, sans rien écrire : chaque point, dans l'ordre où [add] les
         * recevra. Mêmes règles de coupure que [add] — un Placemark change avec la
         * couleur ou le tracé d'origine, une ligne avec une rupture.
         */
        fun survey(pt: TrackPoint) {
            val color = forcedColor ?: pt.segmentColor ?: fallbackColor
            if (lineCounts.isEmpty() || color != surveyColor || pt.placemarkId != surveyKey) {
                lineCounts += 1
                surveyColor = color
                surveyKey = pt.placemarkId
            } else if (pt.isDiscontinuous) {
                lineCounts[lineCounts.lastIndex] = lineCounts.last() + 1
            }
        }

        fun start(track: Track) {
            prepare(track)
            out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            out.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n")
            out.append("  <Document>\n")
            out.append("    <name>${escapeXml(track.name)}</name>\n")
            // La mention de l'application n'a rien à faire dans un fichier qu'on rend
            // à Google Earth tel qu'il en venait.
            if (!track.isImported) {
                out.append("    <description>Track recorded with Mes parcours - ${escapeXml(track.activityType)}</description>\n")
            }
        }

        fun add(pt: TrackPoint) {
            val color = forcedColor ?: pt.segmentColor ?: fallbackColor
            val key = pt.placemarkId
            // Le Placemark n'est ouvert qu'à l'arrivée du premier point : une trace
            // vide ne doit pas produire une entrée sans géométrie.
            if (placemarkOpen && (color != placemarkColor || key != placemarkKey)) {
                if (lineOpen) closeLine()
                closePlacemark()
            }
            if (!placemarkOpen) {
                val placemark = key?.let { placemarks[it] }
                moveToFolders(placemark?.folders.orEmpty())
                openPlacemark(placemark, color)
                placemarkKey = key
            }
            if (pt.isDiscontinuous && lineOpen) {
                closeLine()
            }
            if (!lineOpen) {
                openLine()
            }
            // Format des coordonnées KML : longitude,latitude,altitude, séparées d'une
            // espace sur une seule ligne, comme les écrit Google Earth. Un point par ligne,
            // indenté, pesait près d'une fois et demie le fichier d'origine : un KML de
            // 71 Mo ressortait à 108 Mo, sans un point de plus.
            if (coordinatesWritten) out.append(' ')
            out.append(coordinate(pt.longitude)).append(',')
                .append(coordinate(pt.latitude)).append(',')
                .append(coordinate(pt.altitude))
            coordinatesWritten = true
        }

        fun finish() {
            if (lineOpen) {
                closeLine()
            }
            if (placemarkOpen) {
                closePlacemark()
            }
            moveToFolders(emptyList())
            out.append("  </Document>\n")
            out.append("</kml>")
        }

        /** Referme les dossiers qui ne contiennent plus le tracé suivant, ouvre les siens. */
        private fun moveToFolders(target: List<String>) {
            var common = 0
            while (common < openFolders.size && common < target.size && openFolders[common] == target[common]) common++
            while (openFolders.size > common) {
                openFolders.removeAt(openFolders.lastIndex)
                out.append("${indent()}    </Folder>\n")
            }
            for (i in common until target.size) {
                out.append("${indent()}    <Folder>\n")
                out.append("${indent()}      <name>${escapeXml(target[i])}</name>\n")
                openFolders += target[i]
            }
        }

        private fun indent() = "  ".repeat(openFolders.size)

        private fun openPlacemark(placemark: TrackPlacemark?, color: Int) {
            val pad = indent()
            out.append("$pad    <Placemark>\n")
            out.append("$pad      <name>${escapeXml(placemark?.name ?: trackName)}</name>\n")
            out.append("$pad      <Style>\n")
            out.append("$pad        <LineStyle>\n")
            out.append("$pad          <color>${KmlColor.format(color)}</color>\n")
            // Même ordre que la couleur : l'épaisseur choisie dans l'application pour
            // ce parcours, sinon celle du fichier d'origine, sinon l'épaisseur générale.
            out.append("$pad          <width>${formatWidth(trackWidth ?: placemark?.width ?: defaultWidth)}</width>\n")
            out.append("$pad        </LineStyle>\n")
            out.append("$pad      </Style>\n")
            placemarkIndex++
            val lines = lineCounts.getOrNull(placemarkIndex)
            multiOpen = lines == null || lines > 1 || placemark?.multiGeometry == true
            if (multiOpen) out.append("$pad      <MultiGeometry>\n")
            placemarkOpen = true
            placemarkColor = color
        }

        private fun closePlacemark() {
            if (multiOpen) out.append("${indent()}      </MultiGeometry>\n")
            out.append("${indent()}    </Placemark>\n")
            placemarkOpen = false
        }

        /** Une ligne dans un `<MultiGeometry>` est décalée d'un cran de plus. */
        private fun linePad() = indent() + if (multiOpen) "  " else ""

        private fun openLine() {
            val pad = linePad()
            out.append("$pad      <LineString>\n")
            out.append("$pad        <extrude>0</extrude>\n")
            out.append("$pad        <tessellate>1</tessellate>\n")
            out.append("$pad        <altitudeMode>clampToGround</altitudeMode>\n")
            out.append("$pad        <coordinates>")
            coordinatesWritten = false
            lineOpen = true
        }

        private fun closeLine() {
            out.append("</coordinates>\n")
            out.append("${linePad()}      </LineString>\n")
            lineOpen = false
        }

        private fun formatWidth(width: Float): String =
            if (width % 1f == 0f) width.toInt().toString() else String.format(Locale.ROOT, "%.1f", width)

        private companion object {
            /** Épaisseur écrite à défaut de mieux, quand l'appelant n'a pas de contexte. */
            const val DEFAULT_KML_WIDTH = 5f
        }
    }

    /**
     * Écrit le KML complet d'un parcours : une première lecture des points relève le
     * nombre de lignes de chaque tracé ([KmlWriter.survey]), la seconde écrit.
     * [forEachPoint] doit donc livrer deux fois les mêmes points, dans le même ordre.
     * Inline pour que l'appelant puisse y relire la base (fonction suspendue).
     */
    inline fun writeKml(
        out: Appendable,
        track: Track,
        placemarks: Map<Long, TrackPlacemark>,
        defaultWidth: Float,
        forEachPoint: ((TrackPoint) -> Unit) -> Unit
    ) {
        val writer = KmlWriter(out, placemarks, defaultWidth)
        writer.prepare(track)
        forEachPoint { writer.survey(it) }
        writer.start(track)
        forEachPoint { writer.add(it) }
        writer.finish()
    }

    /**
     * Un nombre tel que le fichier l'a donné : la représentation la plus courte qui le
     * relise à l'identique, sans « .0 » inutile — l'altitude nulle de Google Earth ressort
     * « 0 » — et jamais en notation scientifique (« 1.0E-4 »), que ni KML ni GPX ne
     * prévoient.
     */
    internal fun coordinate(value: Double): String {
        if (value == Math.rint(value) && kotlin.math.abs(value) < 1e15) return value.toLong().toString()
        return plain(value.toString())
    }

    /** [text], un nombre écrit par Kotlin, sans notation scientifique. */
    private fun plain(text: String): String =
        if ('E' in text) java.math.BigDecimal(text).stripTrailingZeros().toPlainString() else text

    /**
     * Échappe [str] pour XML et **retire ce que XML 1.0 interdit** : caractères de
     * contrôle (hors tabulation et fins de ligne), U+FFFE / U+FFFF et moitiés de paires
     * de substitution orphelines. Un seul d'entre eux dans un nom — collé depuis une
     * autre application au renommage, par exemple — rendait tout le fichier exporté
     * illisible, sauvegarde automatique comprise.
     */
    internal fun escapeXml(str: String): String {
        val out = StringBuilder(str.length + 16)
        var i = 0
        while (i < str.length) {
            val c = str[i]
            when {
                Character.isHighSurrogate(c) && i + 1 < str.length && Character.isLowSurrogate(str[i + 1]) -> {
                    out.append(c).append(str[i + 1]); i++
                }
                Character.isSurrogate(c) -> Unit
                c < ' ' && c != '\t' && c != '\n' && c != '\r' -> Unit
                c == '\uFFFE' || c == '\uFFFF' -> Unit
                c == '&' -> out.append("&amp;")
                c == '<' -> out.append("&lt;")
                c == '>' -> out.append("&gt;")
                c == '"' -> out.append("&quot;")
                c == '\'' -> out.append("&apos;")
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }
}
