package io.github.omegadestroyer.pairfree.protocol.xiaomi

/**
 * One frame of Xiaomi's variant of Jieli's RCSP: `FE DC BA`, a flag byte, the opcode, the payload's length (2 bytes, big endian), the payload and `EF`.
 * The flag byte: bit 7 is set on a command, bit 6 when the sender wants an answer, the low bits name the app the frame is for (1 the authentication,
 * 4 the earphone app's settings). A command's payload starts with its sequence number; an answer's with a status (0 is success) and then the
 * sequence number it answers (read from the Xiaomi Earbuds app's `va/f`, written to PairFree's own code).
 */
public class XiaomiFrame(public val flags: Int, public val opcode: Int, public val payload: ByteArray) {
    public val isCommand: Boolean get() = flags and 0x80 != 0
    public val wantsAnswer: Boolean get() = flags and 0x40 != 0
    public val app: Int get() = flags and 0x0F

    /** A command's sequence number, or an answer's (after its status). */
    public val sequence: Int get() = (if (isCommand) payload.getOrNull(0) else payload.getOrNull(1))?.toInt()?.and(0xFF) ?: -1

    /** An answer's status, or -1 for a command. */
    public val status: Int get() = if (isCommand) -1 else payload.getOrNull(0)?.toInt()?.and(0xFF) ?: -1

    /** What follows the sequence number. */
    public val body: ByteArray get() = payload.copyOfRange(minOf(if (isCommand) 1 else 2, payload.size), payload.size)

    public fun bytes(): ByteArray {
        val out = ByteArray(payload.size + 8)
        out[0] = HEAD[0]
        out[1] = HEAD[1]
        out[2] = HEAD[2]
        out[3] = flags.toByte()
        out[4] = opcode.toByte()
        out[5] = (payload.size shr 8).toByte()
        out[6] = payload.size.toByte()
        payload.copyInto(out, 7)
        out[out.size - 1] = END
        return out
    }

    public companion object {
        public val HEAD: ByteArray = byteArrayOf(0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte())
        public const val END: Byte = 0xEF.toByte()
        public const val APP_AUTH: Int = 1
        public const val APP_SETTINGS: Int = 4

        public const val GET_TARGET_INFO: Int = 0x02
        public const val SET_TARGET_INFO: Int = 0x08
        public const val GET_RUN_INFO: Int = 0x09
        public const val AUTH_CHECK: Int = 0x50
        public const val AUTH_SEND_RESULT: Int = 0x51
        public const val SET_CONFIG: Int = 0xF2
        public const val GET_CONFIG: Int = 0xF3
        public const val NOTIFY_CONFIG: Int = 0xF4

        /** A command that wants an answer. */
        public fun command(app: Int, opcode: Int, sequence: Int, params: ByteArray = ByteArray(0)): XiaomiFrame =
            XiaomiFrame(0xC0 or app, opcode, byteArrayOf(sequence.toByte()) + params)

        /** The answer to [to]: success, its sequence number and [params]. */
        public fun answer(to: XiaomiFrame, params: ByteArray = ByteArray(0), status: Int = 0): XiaomiFrame =
            XiaomiFrame(to.app, to.opcode, byteArrayOf(status.toByte(), to.sequence.toByte()) + params)

        /** The frame in [bytes] (one whole frame), or null. */
        public fun parse(bytes: ByteArray): XiaomiFrame? = XiaomiParser().feed(bytes).singleOrNull()
    }
}

/** Puts the bytes a read of the channel gives back into frames: a read may hold part of one, or several. */
public class XiaomiParser {
    private var pending = ByteArray(0)

    public fun feed(bytes: ByteArray): List<XiaomiFrame> {
        pending += bytes
        val frames = mutableListOf<XiaomiFrame>()
        while (true) {
            val start = findHead(pending)
            if (start < 0) {
                // Keep a possible start of the head at the end.
                pending = pending.copyOfRange(maxOf(0, pending.size - 2), pending.size)
                break
            }
            if (start > 0) pending = pending.copyOfRange(start, pending.size)
            if (pending.size < 7) break
            val length = (pending[5].toInt() and 0xFF shl 8) or (pending[6].toInt() and 0xFF)
            val total = 7 + length + 1
            if (pending.size < total) break
            if (pending[total - 1] != XiaomiFrame.END) {
                // Not a frame after all: look for the next head.
                pending = pending.copyOfRange(1, pending.size)
                continue
            }
            frames += XiaomiFrame(pending[3].toInt() and 0xFF, pending[4].toInt() and 0xFF, pending.copyOfRange(7, 7 + length))
            pending = pending.copyOfRange(total, pending.size)
        }
        return frames
    }

    private fun findHead(data: ByteArray): Int {
        for (i in 0..data.size - 3) {
            if (data[i] == XiaomiFrame.HEAD[0] && data[i + 1] == XiaomiFrame.HEAD[1] && data[i + 2] == XiaomiFrame.HEAD[2]) return i
        }
        return -1
    }
}

/** One setting the earbuds hold: the app's "config item", `[length = value size + 2, id (2 bytes, big endian), value]`. */
public class XiaomiItem(public val id: Int, public val value: ByteArray) {
    public fun bytes(): ByteArray = byteArrayOf((value.size + 2).toByte(), (id shr 8).toByte(), id.toByte()) + value

    public companion object {
        /** The items in [data]; an item with no value (length 2) says nothing and is left out. */
        public fun parse(data: ByteArray): List<XiaomiItem> {
            val items = mutableListOf<XiaomiItem>()
            var at = 0
            while (at < data.size) {
                val length = data[at].toInt() and 0xFF
                if (length < 2 || at + 1 + length > data.size) break
                if (length > 2) {
                    val id = (data[at + 1].toInt() and 0xFF shl 8) or (data[at + 2].toInt() and 0xFF)
                    items += XiaomiItem(id, data.copyOfRange(at + 3, at + 1 + length))
                }
                at += 1 + length
            }
            return items
        }
    }
}

/** The answer to GET_TARGET_INFO: items `[length = value size + 1, type, value]`. */
public class XiaomiTargetInfo(public val items: Map<Int, ByteArray>) {
    public val name: String? get() = items[0]?.let { it.decodeToString().trimEnd('\u0000') }

    /** The version, a decimal digit to a nibble ("20 22 20 22" is 2.0.2.2.2.0.2.2). */
    public val version: String?
        get() = items[1]?.takeIf { it.isNotEmpty() }?.joinToString(".") { b ->
            val v = b.toInt() and 0xFF
            "${v shr 4}.${v and 0x0F}"
        }

    public val vendor: Int? get() = items[3]?.takeIf { it.size >= 4 }?.let { (it[0].toInt() and 0xFF shl 8) or (it[1].toInt() and 0xFF) }
    public val product: Int? get() = items[3]?.takeIf { it.size >= 4 }?.let { (it[2].toInt() and 0xFF shl 8) or (it[3].toInt() and 0xFF) }

    /** Left, right and case as the earbuds report them (bit 7 charging, the rest the percentage, 255 unknown), or null for what they did not send. */
    public val batteries: List<XiaomiBattery?>
        get() {
            val raw = items[7] ?: return listOf(null, null, null)
            return List(3) { raw.getOrNull(it)?.let(XiaomiBattery::of) }
        }

    public companion object {
        public fun parse(data: ByteArray): XiaomiTargetInfo {
            val items = LinkedHashMap<Int, ByteArray>()
            var at = 0
            while (at < data.size) {
                val length = data[at].toInt() and 0xFF
                if (length < 1 || at + 1 + length > data.size) break
                items[data[at + 1].toInt() and 0xFF] = data.copyOfRange(at + 2, at + 1 + length)
                at += 1 + length
            }
            return XiaomiTargetInfo(items)
        }
    }
}

public class XiaomiBattery(public val percent: Int, public val charging: Boolean) {
    public companion object {
        public fun of(raw: Byte): XiaomiBattery? {
            val value = raw.toInt() and 0xFF
            if (value == 0xFF) return null
            val percent = value and 0x7F
            return if (percent in 0..100) XiaomiBattery(percent, value and 0x80 != 0) else null
        }
    }
}
