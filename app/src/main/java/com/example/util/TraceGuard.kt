package com.example.util

/**
 * Le garde-fou des outils sur un fichier Google Earth, demandé par l'auteur après la
 * 2.6.2 : « que ça touche uniquement à ce qu'on voit sur la carte, et que ça ne change
 * pas l'arborescence du fichier ou l'ordre ». Les outils copient le parcours entier ;
 * avant de garder la copie, on compare ses tracés (présence, nombre de points, place
 * dans le fichier exporté) à ceux de l'original. Ce qui change en dehors des tracés que
 * l'outil visait est montré à l'utilisateur, qui annule ou applique quand même.
 *
 * Pur, sans Android : les tracés arrivent déjà résumés (`TrackRepository.traceSummary`).
 */
object TraceGuard {

    /** Un tracé d'un parcours : son identifiant d'origine, où il est rangé, sa taille. */
    data class TraceInfo(
        /** `TrackPoint.placemarkId` ; null pour des points sans tracé d'origine. */
        val key: Long?,
        val name: String?,
        val folders: List<String>,
        /** Son premier point dans le parcours : c'est ce qui décide de sa place. */
        val firstId: Long,
        val count: Int
    )

    data class TraceChange(val kind: Kind, val name: String?, val folders: List<String>, val delta: Int = 0) {
        enum class Kind {
            /** Le tracé n'existe plus. */
            REMOVED,
            /** Le tracé n'existait pas. */
            ADDED,
            /** Le tracé a gagné ou perdu des points ([delta]). */
            CHANGED,
            /** Le tracé n'est plus à sa place dans le fichier. */
            MOVED
        }
    }

    /**
     * Les changements de [after] par rapport à [before] qui ne portent pas sur les tracés
     * [touched], que l'outil visait. [touched] null : l'outil peut toucher tous les tracés
     * (le nettoyage), seuls leur présence et leur ordre comptent alors.
     */
    fun compare(before: List<TraceInfo>, after: List<TraceInfo>, touched: Set<Long?>?): List<TraceChange> {
        fun aimed(key: Long?) = touched == null || key in touched
        val beforeOrder = exportOrder(before)
        val afterOrder = exportOrder(after)
        val afterByKey = after.associateBy { it.key }
        val beforeKeys = before.map { it.key }.toSet()
        val changes = ArrayList<TraceChange>()
        for (b in beforeOrder) {
            val a = afterByKey[b.key]
            when {
                a == null -> if (!aimed(b.key)) changes += TraceChange(TraceChange.Kind.REMOVED, b.name, b.folders)
                !aimed(b.key) && a.count != b.count ->
                    changes += TraceChange(TraceChange.Kind.CHANGED, b.name, b.folders, a.count - b.count)
            }
        }
        for (a in afterOrder) {
            if (a.key !in beforeKeys) changes += TraceChange(TraceChange.Kind.ADDED, a.name, a.folders)
        }
        // L'ordre des tracés présents des deux côtés : ceux qui sortent de la plus longue
        // suite commune ont changé de place.
        val common = beforeOrder.map { it.key }.filter { it in afterByKey }
        val now = afterOrder.filter { it.key in beforeKeys }
        if (common != now.map { it.key }) {
            val kept = longestCommon(common, now.map { it.key })
            for (a in now) if (a.key !in kept) changes += TraceChange(TraceChange.Kind.MOVED, a.name, a.folders)
        }
        return changes
    }

    /**
     * Les tracés dans l'ordre où l'export les écrit : chaque dossier à la place de son
     * premier tracé, et ce qui le rejoint plus loin rangé dedans (voir `KmlWriter.plan`).
     */
    fun exportOrder(traces: List<TraceInfo>): List<TraceInfo> {
        class Node {
            val children = ArrayList<Any>()
            val folders = HashMap<String, Node>()
        }
        val root = Node()
        for (trace in traces.sortedBy { it.firstId }) {
            var node = root
            for (name in trace.folders) {
                node = node.folders.getOrPut(name) { Node().also { node.children += it } }
            }
            node.children += trace
        }
        val order = ArrayList<TraceInfo>()
        fun walk(node: Node) {
            for (child in node.children) if (child is TraceInfo) order += child else walk(child as Node)
        }
        walk(root)
        return order
    }

    /** Les éléments de la plus longue suite commune à [a] et [b] (quelques centaines au plus). */
    private fun longestCommon(a: List<Long?>, b: List<Long?>): Set<Long?> {
        val lengths = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            lengths[i][j] = if (a[i] == b[j]) lengths[i + 1][j + 1] + 1 else maxOf(lengths[i + 1][j], lengths[i][j + 1])
        }
        val kept = HashSet<Long?>()
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> { kept += a[i]; i++; j++ }
                lengths[i + 1][j] >= lengths[i][j + 1] -> i++
                else -> j++
            }
        }
        return kept
    }
}
