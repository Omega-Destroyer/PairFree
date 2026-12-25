package io.github.omegadestroyer.pairfree.protocol.lenovo

/**
 * One item of a "BN" frame's payload: `type LE16, length LE16, value`. Smart Wearable+ 1.2.6 (`O.a`, `Q.b`) reads every reply as a run of these, one after
 * another, from the byte after the header to the checksum; the result item (type [LenovoWire.BN_ITEM_RESULT]) comes first on a reply, absent on an unasked
 * report (docs/lenovo/PROTOCOL.md, Smart Wearable+).
 */
public class LenovoBnItem(public val type: Int, public val value: ByteArray) {
    public fun bytes(): ByteArray {
        val out = ByteArray(4 + value.size)
        out[0] = (type and 0xFF).toByte()
        out[1] = ((type shr 8) and 0xFF).toByte()
        out[2] = (value.size and 0xFF).toByte()
        out[3] = ((value.size shr 8) and 0xFF).toByte()
        value.copyInto(out, 4)
        return out
    }

    /** The value as an unsigned 32-bit little-endian number, or null when it does not hold four bytes. */
    public fun u32(): Long? {
        if (value.size != 4) return null
        return (value[0].toLong() and 0xFF) or ((value[1].toLong() and 0xFF) shl 8) or ((value[2].toLong() and 0xFF) shl 16) or ((value[3].toLong() and 0xFF) shl 24)
    }

    public companion object {
        public fun u32(type: Int, v: Long): LenovoBnItem = LenovoBnItem(type, byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
    }
}

/**
 * A "BN" frame: `42 4E | flags | 01 | len LE16 | cmd LE16 | items... | sum LE32` (docs/lenovo/PROTOCOL.md, Smart Wearable+ frame). [len] is the item bytes'
 * length plus 6; the whole frame is [len] plus 6. The checksum is the 32-bit sum of every byte before it, little-endian.
 */
public class LenovoBnFrame(public val flags: Int, public val command: Int, public val items: List<LenovoBnItem>) {
    public fun bytes(): ByteArray {
        val payload = items.fold(ByteArray(0)) { acc, item -> acc + item.bytes() }
        val len = payload.size + 6
        val header = byteArrayOf(
            LenovoWire.BN_MAGIC0.toByte(), LenovoWire.BN_MAGIC1.toByte(), flags.toByte(), LenovoWire.BN_VERSION.toByte(),
            (len and 0xFF).toByte(), ((len shr 8) and 0xFF).toByte(),
            (command and 0xFF).toByte(), ((command shr 8) and 0xFF).toByte(),
        )
        val body = header + payload
        var sum = 0L
        for (b in body) sum += (b.toLong() and 0xFF)
        val checksum = byteArrayOf((sum and 0xFF).toByte(), ((sum shr 8) and 0xFF).toByte(), ((sum shr 16) and 0xFF).toByte(), ((sum shr 24) and 0xFF).toByte())
        return body + checksum
    }

    public companion object {
        /** A read with no payload: flags [LenovoWire.BN_FLAG_GET]. */
        public fun get(command: Int): LenovoBnFrame = LenovoBnFrame(LenovoWire.BN_FLAG_GET, command, emptyList())

        /** A write with one or more items: flags [LenovoWire.BN_FLAG_SET]. */
        public fun set(command: Int, vararg items: LenovoBnItem): LenovoBnFrame = LenovoBnFrame(LenovoWire.BN_FLAG_SET, command, items.toList())

        /**
         * Reads as many complete frames as [buffer] holds, each cut by its own `len` field (the app waits for the buffer to equal `len` + 6 exactly; PairFree
         * cuts by length instead of waiting for an exact match, so a frame that arrives split over more than one read is still read). Returns the frames
         * found and the bytes left over (an incomplete frame, kept for the next read). A frame whose checksum does not match is dropped.
         */
        public fun feed(buffer: ByteArray): Pair<List<LenovoBnFrame>, ByteArray> {
            val out = ArrayList<LenovoBnFrame>()
            var at = 0
            while (at + 6 <= buffer.size) {
                if ((buffer[at].toInt() and 0xFF) != LenovoWire.BN_MAGIC0 || (buffer[at + 1].toInt() and 0xFF) != LenovoWire.BN_MAGIC1) {
                    at++
                    continue
                }
                val len = (buffer[at + 4].toInt() and 0xFF) or ((buffer[at + 5].toInt() and 0xFF) shl 8)
                val total = len + 6
                if (total < 12 || at + total > buffer.size) break
                decode(buffer.copyOfRange(at, at + total))?.let { out += it }
                at += total
            }
            return out to buffer.copyOfRange(at, buffer.size)
        }

        /** Decodes one complete frame (header, items, checksum), or null when the checksum does not match or it is too short. */
        public fun decode(frame: ByteArray): LenovoBnFrame? {
            if (frame.size < 12) return null
            var sum = 0L
            for (i in 0 until frame.size - 4) sum += (frame[i].toLong() and 0xFF)
            val given = (frame[frame.size - 4].toLong() and 0xFF) or ((frame[frame.size - 3].toLong() and 0xFF) shl 8) or
                ((frame[frame.size - 2].toLong() and 0xFF) shl 16) or ((frame[frame.size - 1].toLong() and 0xFF) shl 24)
            if ((sum and 0xFFFFFFFFL) != (given and 0xFFFFFFFFL)) return null
            val flags = frame[2].toInt() and 0xFF
            val command = (frame[6].toInt() and 0xFF) or ((frame[7].toInt() and 0xFF) shl 8)
            val items = ArrayList<LenovoBnItem>()
            var at = 8
            val end = frame.size - 4
            while (at + 4 <= end) {
                val type = (frame[at].toInt() and 0xFF) or ((frame[at + 1].toInt() and 0xFF) shl 8)
                val length = (frame[at + 2].toInt() and 0xFF) or ((frame[at + 3].toInt() and 0xFF) shl 8)
                if (at + 4 + length > end) break
                items += LenovoBnItem(type, frame.copyOfRange(at + 4, at + 4 + length))
                at += 4 + length
            }
            return LenovoBnFrame(flags, command, items)
        }

        /** True when [flags] marks an unasked report (bit 7 set, bit 6 clear). */
        public fun isUnaskedReport(flags: Int): Boolean = (flags and 0x80) != 0 && (flags and 0x40) == 0
    }

    /** The item of [type], or null. */
    public fun item(type: Int): LenovoBnItem? = items.firstOrNull { it.type == type }

    /** Every item of [type] (a "list" reply: cmd 8's supported actions, 18/19's favourites, 20's supported languages, 16's key/action pairs). */
    public fun itemsOf(type: Int): List<LenovoBnItem> = items.filter { it.type == type }

    /** [LenovoWire.BN_ITEM_RESULT]'s value, or null when there is none (an unasked report has none). */
    public fun result(): Int? = item(LenovoWire.BN_ITEM_RESULT)?.value?.firstOrNull()?.toInt()?.and(0xFF)
}
