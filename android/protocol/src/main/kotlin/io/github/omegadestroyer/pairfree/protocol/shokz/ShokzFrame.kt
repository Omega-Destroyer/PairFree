package io.github.omegadestroyer.pairfree.protocol.shokz

/**
 * Shokz's own TLV frame (family A; docs/shokz/PROTOCOL.md, data/shokz/research/FINDINGS.md section 1), read from `CMD.getFinalCmd`,
 * `getLayerCmd`, `getTransferLayerCmd`, `getTLVCmd`:
 *
 * ```
 * 0  A5 5A
 * 2  u16 LE   n + 44          (n = value length)
 * 4  01 00 00 00              (the Dart page of OpenFit 2 AI writes 01 01 00 00; the classic path always 01 00 00 00)
 * 8  u16 LE   n + 40          payload length
 * 10 u16 LE   CRC-16/MAXIM of the bytes from offset 12 on
 * 12 u32 1, u32 n+32, u32 2, u32 4, u32 direction, u32 3, u32 4, u32 command, u32 4, u32 n, value
 * ```
 *
 * Verified against the findings' two vectors (battery GET, EQ vocal SET): the CRC covers bytes 12 onward, not the header, and matches
 * CRC-16/MAXIM (poly 0x8005 reflected = 0xA001, init 0x0000, xorout 0xFFFF) exactly both times.
 */
public object ShokzFrame {
    public const val GET: Int = 2
    public const val SET: Int = 1
    public const val NOTIFY: Int = 3
    public const val TEST: Int = 4

    private const val HEADER: Int = 12
    private const val BODY: Int = 40 // the ten u32 fields from offset 12, minus the value bytes
    public const val MIN_SIZE: Int = HEADER + BODY

    private fun crc16Maxim(data: ByteArray, from: Int, to: Int): Int {
        var crc = 0x0000
        for (i in from until to) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 }
        }
        return crc xor 0xFFFF
    }

    private fun u16(v: Int): ByteArray = byteArrayOf(v.toByte(), (v ushr 8).toByte())
    private fun u32(v: Int): ByteArray = byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())

    /** Builds a frame for [direction] (one of [GET], [SET], [TEST]) of [command] carrying [value]. */
    public fun build(direction: Int, command: Int, value: ByteArray = ByteArray(0)): ByteArray {
        val n = value.size
        val body = u32(1) + u32(n + 32) + u32(2) + u32(4) + u32(direction) + u32(3) + u32(4) + u32(command) + u32(4) + u32(n) + value
        val crc = crc16Maxim(body, 0, body.size)
        return byteArrayOf(0xA5.toByte(), 0x5A) + u16(n + 44) + byteArrayOf(1, 0, 0, 0) + u16(n + 40) + u16(crc) + body
    }

    public fun getFrame(command: Int): ByteArray = build(GET, command)
    public fun setFrame(command: Int, value: ByteArray): ByteArray = build(SET, command, value)

    /** One decoded frame: [direction], [command] (with bit 15 cleared for a reply), [isReply] (bit 15 of the raw command was set) and [value]. */
    public class Parsed(public val direction: Int, public val command: Int, public val isReply: Boolean, public val value: ByteArray)

    private fun readU32(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)

    private fun readU16(b: ByteArray, at: Int): Int = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    /** The length this frame claims (offset 2, minus the header's 44), or -1 while [bytes] does not yet hold a full header. */
    public fun claimedLength(bytes: ByteArray): Int {
        if (bytes.size < 4) return -1
        val n = readU16(bytes, 2) - 44
        return if (n < 0) -1 else MIN_SIZE + n
    }

    /** Cuts one frame's worth of bytes from the front of [bytes], or null while there are not enough yet. */
    public fun take(bytes: ByteArray): Pair<ByteArray, ByteArray>? {
        if (bytes.size < 2 || bytes[0] != 0xA5.toByte() || bytes[1] != 0x5A.toByte()) return null
        val total = claimedLength(bytes)
        if (total < 0 || bytes.size < total) return null
        return bytes.copyOfRange(0, total) to bytes.copyOfRange(total, bytes.size)
    }

    /** Decodes a frame already known to be the right length and to start with the magic bytes; null when it is too short or malformed. */
    public fun parse(frame: ByteArray): Parsed? {
        if (frame.size < MIN_SIZE) return null
        val direction = readU32(frame, 28)
        val rawCommand = readU32(frame, 40)
        val n = readU32(frame, 48)
        if (frame.size < MIN_SIZE + n) return null
        val value = if (n > 0) frame.copyOfRange(52, 52 + n) else ByteArray(0)
        val isReply = rawCommand and 0x8000 != 0
        return Parsed(direction, rawCommand and 0x7FFF, isReply, value)
    }
}

/** The ids the earbuds use for a change they report unasked (`CMD.getCmdRespType`), a numbering of its own, separate from the GET/SET command ids. */
public object ShokzNotify {
    public const val ALL_STATUS: Int = 1
    public const val CHARGING: Int = 2
    public const val BATTERY: Int = 3
    public const val CONNECTED: Int = 4
    public const val VOLUME: Int = 5
    public const val PLAYING: Int = 6
    public const val CASE_BATTERY: Int = 7
    public const val BUTTONS: Int = 8
    public const val EQ: Int = 9
    public const val PAIRED_LIST: Int = 10
    public const val PAIRED_DEVICE_UPDATE: Int = 11
    public const val SOURCE_MODE: Int = 12
    public const val PLAYBACK_ORDER: Int = 13
    public const val WEARING: Int = 14
    public const val RINGING: Int = 15
    public const val NOISE_REDUCTION: Int = 23
    public const val HEAD_TRACKING: Int = 24
    public const val SWIMMING_STATE: Int = 34
}
