package io.github.omegadestroyer.pairfree.protocol.xiaomi

/**
 * Xiaomi's big-data transfer, device config 52 (docs/xiaomi/PROTOCOL.md, personal spatial audio): what the app's `DeviceConfigBigDataTransfer` builds and parses, a
 * message of a length (16 bits, the rest of the message), a scene, a source (1 left earbud, 2 right) and a sub-command, then the sub-command's own fields, all big-endian.
 * Personal spatial audio's measuring (scene 4) downloads each earbud's recording of the sweep; the result goes back to the earbuds as scene 5.
 *
 * Only the message layer is here: what the recordings hold (LC3) and what the measuring makes of them are separate (docs/xiaomi/PROTOCOL.md says what is built and what is not).
 */
internal object XiaomiBigData {
    const val SCENE_LOCAL_RECORD = 2
    const val SCENE_REALTIME_RECORD = 3
    const val SCENE_PERSONAL_SPATIAL_AUDIO = 4
    const val SCENE_PERSONAL_SPATIAL_AUDIO_SEND_TO_EARPHONE = 5

    const val SOURCE_LEFT = 1
    const val SOURCE_RIGHT = 2

    const val SUBCMD_START_REQUEST = 1
    const val SUBCMD_TRANSPORT = 2
    const val SUBCMD_TRANSPORT_COMPLETE = 3
    const val SUBCMD_STOP_TRANSPORT = 4
    const val SUBCMD_REQUEST_STOP_TRANSPORT = 5

    /** The flag bits of a data message: bit 0 a CRC-32 follows the data, 1 uplink, 2 downlink, 3 first piece of a stream, 4 a later piece. */
    const val FLAG_CRC = 1
    const val FLAG_UPLINK = 2
    const val FLAG_DOWNLINK = 4
    const val FLAG_FIRST = 8
    const val FLAG_FOLLOW = 16

    /** What a message read from the earbuds holds. [data] and [crc] only for [SUBCMD_TRANSPORT]; [recordId] for [SUBCMD_START_REQUEST]; [reason] for the two stops. */
    class Message(
        val scene: Int,
        val source: Int,
        val subcommand: Int,
        val recordId: Long? = null,
        val flags: Int = 0,
        val sequence: Int = 0,
        val data: ByteArray? = null,
        val crc: Long? = null,
        val reason: Int? = null,
    ) {
        /** True when the CRC-32 the message carries is that of its data (or it carries none). */
        val crcOk: Boolean get() = crc == null || data == null || crc == crc32(data)
    }

    /** START_REQUEST: the length 7, scene, source, 1, the record id (32 bits); `sendStartRequest`. */
    fun startRequest(scene: Int, source: Int, recordId: Long): ByteArray =
        u16(7) + byteArrayOf(scene.toByte(), source.toByte(), SUBCMD_START_REQUEST.toByte()) + u32(recordId)

    /** TRANSPORT_COMPLETE: the length 3, scene, source, 3; `sendFinish`. */
    fun finish(scene: Int, source: Int): ByteArray = u16(3) + byteArrayOf(scene.toByte(), source.toByte(), SUBCMD_TRANSPORT_COMPLETE.toByte())

    /** STOP_TRANSPORT: the length 4, scene, source, 4, the reason; `sendStop`. */
    fun stop(scene: Int, source: Int, reason: Int): ByteArray =
        u16(4) + byteArrayOf(scene.toByte(), source.toByte(), SUBCMD_STOP_TRANSPORT.toByte(), reason.toByte())

    /** REQUEST_STOP_TRANSPORT: the length 5, scene, source, 5, the reason and a zero; `sendStopRequest`. */
    fun requestStop(scene: Int, source: Int, reason: Int): ByteArray =
        u16(5) + byteArrayOf(scene.toByte(), source.toByte(), SUBCMD_REQUEST_STOP_TRANSPORT.toByte(), reason.toByte(), 0)

    /**
     * A piece of data: the length (the data's size plus 11), scene, source, 2, a flag byte (1 for a plain message; the app's call status 2 gives 5 and 1 gives 3),
     * the piece's sequence number (one byte), the data's size (16 bits), the data and its CRC-32 (32 bits); `sendData`.
     */
    fun data(scene: Int, source: Int, sequence: Int, data: ByteArray, flags: Int = FLAG_CRC): ByteArray =
        u16(data.size + 11) + byteArrayOf(scene.toByte(), source.toByte(), SUBCMD_TRANSPORT.toByte(), flags.toByte(), sequence.toByte()) + u16(data.size) + data + u32(crc32(data))

    /** The message in [bytes] (a config's whole value), or null when it is too short for what it says; `valueToParams`. */
    fun parse(bytes: ByteArray): Message? {
        if (bytes.size < 5) return null
        val scene = bytes[2].toInt() and 0xFF
        val source = bytes[3].toInt() and 0xFF
        val sub = bytes[4].toInt() and 0xFF
        return when (sub) {
            SUBCMD_START_REQUEST -> if (bytes.size < 9) null else Message(scene, source, sub, recordId = readU32(bytes, 5))
            SUBCMD_TRANSPORT -> {
                if (bytes.size < 9) return null
                val flags = bytes[5].toInt() and 0xFF
                val sequence = bytes[6].toInt() and 0xFF
                val size = ((bytes[7].toInt() and 0xFF) shl 8) or (bytes[8].toInt() and 0xFF)
                val crcSize = if (flags and FLAG_CRC != 0) 4 else 0
                if (bytes.size < 9 + size + crcSize) return null
                Message(scene, source, sub, flags = flags, sequence = sequence, data = bytes.copyOfRange(9, 9 + size), crc = if (crcSize == 4) readU32(bytes, 9 + size) else null)
            }
            SUBCMD_STOP_TRANSPORT, SUBCMD_REQUEST_STOP_TRANSPORT -> if (bytes.size < 6) null else Message(scene, source, sub, reason = bytes[5].toInt() and 0xFF)
            SUBCMD_TRANSPORT_COMPLETE -> Message(scene, source, sub)
            else -> null
        }
    }

    private fun readU32(b: ByteArray, at: Int): Long =
        ((b[at].toLong() and 0xFF) shl 24) or ((b[at + 1].toLong() and 0xFF) shl 16) or ((b[at + 2].toLong() and 0xFF) shl 8) or (b[at + 3].toLong() and 0xFF)

    private fun u16(v: Int): ByteArray = byteArrayOf((v shr 8).toByte(), v.toByte())

    private fun u32(v: Long): ByteArray = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    /** The standard CRC-32 (reflected, polynomial EDB88320, initial and final XOR FFFFFFFF) as the app's `CRC32ToInt` takes it, an unsigned 32 bits here. */
    fun crc32(data: ByteArray): Long {
        var crc = 0xFFFFFFFFL
        for (b in data) {
            crc = crc xor (b.toLong() and 0xFF)
            repeat(8) { crc = if (crc and 1L != 0L) (crc ushr 1) xor 0xEDB88320L else crc ushr 1 }
        }
        return crc xor 0xFFFFFFFFL
    }
}
