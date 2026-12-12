package io.github.omegadestroyer.pairfree.protocol.moondrop

/**
 * The reply to the on-device audio storage's file list (docs/moondrop/PROTOCOL.md section 14). The app tries eight layouts and keeps the best scoring one, because no
 * single format is established for every firmware: a header of nothing, the area, the count or the area and the count, then records of an index (LE16), a length byte
 * and the name, or of a length byte and the name. PairFree takes only a layout that reads every record and ends exactly at the last byte, and prefers one whose
 * declared count equals the records read, then the one with more records, then the order below; a reply that no layout reads whole gives no list.
 */
internal object MoondropFileList {
    class Entry(val index: Int?, val name: String)

    private class Layout(val header: Int, val area: Boolean, val count: Boolean, val indexed: Boolean)

    private val layouts: List<Layout> = buildList {
        for (indexed in listOf(true, false)) {
            add(Layout(2, area = true, count = true, indexed = indexed))
            add(Layout(1, area = false, count = true, indexed = indexed))
            add(Layout(1, area = true, count = false, indexed = indexed))
            add(Layout(0, area = false, count = false, indexed = indexed))
        }
    }

    fun decode(bytes: ByteArray): List<Entry>? = listing(bytes)?.first

    /** The list and, when the layout that read it carries the area in its header (the byte first), that area. */
    fun listing(bytes: ByteArray): Pair<List<Entry>, Int?>? {
        if (bytes.isEmpty()) return emptyList<Entry>() to null
        var best: Pair<List<Entry>, Int?>? = null
        var bestScore = -1
        for (layout in layouts) {
            val entries = parse(bytes, layout) ?: continue
            val declared = if (layout.count) bytes[layout.header - 1].toInt() and 0xFF else null
            val score = (if (declared != null && declared == entries.size) 1000 else 0) + entries.size
            if (score > bestScore) {
                bestScore = score
                best = entries to if (layout.area) bytes[0].toInt() and 0xFF else null
            }
        }
        return best
    }

    private fun parse(bytes: ByteArray, layout: Layout): List<Entry>? {
        if (bytes.size < layout.header) return null
        val out = mutableListOf<Entry>()
        var at = layout.header
        while (at < bytes.size) {
            var index: Int? = null
            if (layout.indexed) {
                if (at + 2 > bytes.size) return null
                index = (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
                at += 2
            }
            if (at >= bytes.size) return null
            val length = bytes[at].toInt() and 0xFF
            at++
            if (length == 0 || length > MAX_NAME || at + length > bytes.size) return null
            val raw = bytes.copyOfRange(at, at + length)
            if (raw.any { (it.toInt() and 0xFF) < 0x20 || (it.toInt() and 0xFF) == 0x7F }) return null
            val name = raw.decodeToString()
            if (name.contains('\uFFFD')) return null
            out += Entry(index, name)
            at += length
        }
        return out
    }

    private const val MAX_NAME = 240
}
