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
            out.append("    <desc>Activité : ${escapeXml(track.activityType)}</desc>\n")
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

        /**
         * Les suites de points d'un même tracé et d'une même couleur, dans l'ordre du
         * parcours, relevées par [survey] : chacune deviendrait un Placemark si l'on
         * écrivait dans cet ordre. Voir [plan].
         */
        private val runs = ArrayList<Run>()
        private var idsIncreasing = true
        private var lastSurveyId = Long.MIN_VALUE

        /** Une suite de points consécutifs d'un même tracé, de [firstId] à [lastId]. */
        class Run(val key: Long?, val color: Int, val firstId: Long) {
            var lastId = firstId
                internal set
            var lines = 1
                internal set
        }

        /** Un Placemark à écrire : un tracé, une couleur, et ses suites de points. */
        class Item(val key: Long?, val color: Int, val folders: List<String>) {
            val runs = ArrayList<Run>()
        }

        /** Un dossier, et ce qu'il contient dans l'ordre où cela est apparu. */
        private class Node {
            val children = ArrayList<Any>()
            val folders = HashMap<String, Node>()
        }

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
            if (pt.id <= lastSurveyId) idsIncreasing = false
            lastSurveyId = pt.id
            if (lineCounts.isEmpty() || color != surveyColor || pt.placemarkId != surveyKey) {
                lineCounts += 1
                surveyColor = color
                surveyKey = pt.placemarkId
                runs += Run(pt.placemarkId, color, pt.id)
            } else {
                if (pt.isDiscontinuous) {
                    lineCounts[lineCounts.lastIndex] = lineCounts.last() + 1
                    runs.last().lines++
                }
                runs.last().lastId = pt.id
            }
        }

        /**
         * L'ordre d'écriture, ou null si celui du parcours convient.
         *
         * **Un dossier n'est jamais ouvert deux fois.** L'écriture suit l'ordre des points ;
         * or les outils et la fusion peuvent ajouter, plus loin dans le parcours, des
         * points d'un tracé rangé plus haut (un tracé fusionné rangé dans « France »,
         * ajouté après « Étranger »). Écrits dans l'ordre, ils rouvraient un second
         * dossier « France » à la fin du fichier : rapporté par le père de l'auteur
         * (après la 2.6.2), « arrêtez de créer un nouveau dossier France ». Ici, chaque
         * dossier et chaque tracé prend la place de sa première apparition, et ce qui
         * réapparaît plus loin le rejoint : dans son dossier déjà ouvert, et dans son
         * Placemark s'il s'agit du même tracé (une ligne de plus). Seules les suites
         * déplacées changent de place ; un fichier déjà bien rangé ressort à l'identique.
         *
         * Il faut pour cela relire les suites dans le nouvel ordre, par plages
         * d'identifiants : sans identifiants croissants (points construits en mémoire),
         * l'ordre du parcours est gardé.
         */
        fun plan(): List<Item>? {
            if (runs.size < 2 || !idsIncreasing) return null
            val root = Node()
            val items = HashMap<Pair<Long?, Int>, Item>()
            for (run in runs) {
                // Des points sans tracé d'origine (un enregistrement) n'ont rien à
                // rejoindre : chaque changement de couleur reste un Placemark, à sa place.
                val known = run.key?.let { items[it to run.color] }
                if (known != null) {
                    known.runs += run
                    continue
                }
                val folders = run.key?.let { placemarks[it] }?.folders.orEmpty()
                val item = Item(run.key, run.color, folders).also { it.runs += run }
                if (run.key != null) items[run.key to run.color] = item
                var node = root
                for (name in folders) {
                    node = node.folders.getOrPut(name) { Node().also { node.children += it } }
                }
                node.children += item
            }
            val order = ArrayList<Item>()
            fun walk(node: Node) {
                for (child in node.children) if (child is Item) order += child else walk(child as Node)
            }
            walk(root)
            val natural = order.flatMap { it.runs }
            return if (natural.indices.all { natural[it] === runs[it] }) null else order
        }

        /** Ouvre le Placemark de [item] (écriture réordonnée, voir [plan]). */
        fun openItem(item: Item) {
            if (lineOpen) closeLine()
            if (placemarkOpen) closePlacemark()
            val placemark = item.key?.let { placemarks[it] }
            moveToFolders(placemark?.folders.orEmpty())
            openPlacemark(placemark, item.color, lines = item.runs.sumOf { it.lines })
            placemarkKey = item.key
            runStarted = true
        }

        /** Une suite suivante du même Placemark commence : elle ouvre une ligne neuve. */
        fun startRun() {
            runStarted = true
        }

        /** Un point du Placemark ouvert par [openItem]. */
        fun addInItem(pt: TrackPoint) {
            if (lineOpen && (runStarted || pt.isDiscontinuous)) closeLine()
            runStarted = false
            if (!lineOpen) openLine()
            writeCoordinate(pt)
        }

        private var runStarted = false

        fun start(track: Track) {
            prepare(track)
            out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            out.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n")
            out.append("  <Document>\n")
            out.append("    <name>${escapeXml(track.name)}</name>\n")
            // La mention de l'application n'a rien à faire dans un fichier qu'on rend
            // à Google Earth tel qu'il en venait.
            if (!track.isImported) {
                out.append("    <description>Parcours enregistré avec Mes parcours - ${escapeXml(track.activityType)}</description>\n")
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
            writeCoordinate(pt)
        }

        private fun writeCoordinate(pt: TrackPoint) {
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

        private fun openPlacemark(placemark: TrackPlacemark?, color: Int, lines: Int? = null) {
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
            val count = lines ?: lineCounts.getOrNull(placemarkIndex)
            multiOpen = count == null || count > 1 || placemark?.multiGeometry == true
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
     * nombre de lignes de chaque tracé et l'ordre des dossiers ([KmlWriter.survey],
     * [KmlWriter.plan]), la seconde écrit. [forEachPoint] livre tous les points dans
     * l'ordre (plage nulle), ou ceux dont l'identifiant est dans la plage donnée, dans
     * l'ordre : c'est ce qui permet de ranger dans son dossier un tracé apparu plus loin.
     * Inline pour que l'appelant puisse y relire la base (fonction suspendue).
     */
    inline fun writeKml(
        out: Appendable,
        track: Track,
        placemarks: Map<Long, TrackPlacemark>,
        defaultWidth: Float,
        forEachPoint: (LongRange?, (TrackPoint) -> Unit) -> Unit
    ) {
        val writer = KmlWriter(out, placemarks, defaultWidth)
        writer.prepare(track)
        forEachPoint(null) { writer.survey(it) }
        writer.start(track)
        val order = writer.plan()
        if (order == null) {
            forEachPoint(null) { writer.add(it) }
        } else {
            for (item in order) {
                writer.openItem(item)
                for ((i, run) in item.runs.withIndex()) {
                    if (i > 0) writer.startRun()
                    forEachPoint(run.firstId..run.lastId) { writer.addInItem(it) }
                }
            }
        }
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
