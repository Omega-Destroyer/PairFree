package io.github.omegadestroyer.pairfree.protocol.ugreen

/**
 * UGREEN's headphone frame, read from the app's own bundled schema (assets/protocol-schema/headphone-schema.json,
 * frameFormat): `AA control fsn cmdType lenHi lenLo payload... crcHi crcLo`. [control]'s bits: 0 direction (0 app, 1
 * device), 1-2 dataType (0 request, 1 response, 3 notify), 3 isFragment, 4-5 fragmentSeq, 6 isEncrypted, 7 hasTLV.
 * PairFree only ever sends direction 0, dataType 0 (request), not fragmented, not encrypted (the schema carries no
 * key for the optional "RED" mode; see docs/ugreen/PROTOCOL.md).
 */
internal object UgreenFrame {
    const val SOF: Int = 0xAA
    private const val HEADER_SIZE = 6
    private const val CONTROL_HAS_TLV = 0x80
    private const val DATA_TYPE_RESPONSE = 1
    private const val DATA_TYPE_NOTIFY = 3

    /** The CRC16/CCITT-FALSE (poly 0x1021, init 0xFFFF) over [data], as UGREEN's own `HeadFrameCodec` computes it. */
    fun crc16(data: ByteArray): Int {
        var crc = 0xFFFF
        for (b in data) {
            crc = crc xor ((b.u8()) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1
                crc = crc and 0xFFFF
            }
        }
        return crc
    }

    /** One request frame for [cmdType]; [hasTlv] sets the control byte's TLV flag. [fsn] only has to be distinct enough to tell replies apart; PairFree never fragments. */
    fun encode(cmdType: Int, payload: ByteArray, hasTlv: Boolean, fsn: Int): ByteArray {
        val control = if (hasTlv) CONTROL_HAS_TLV else 0
        val header = byteArrayOf(SOF.toByte(), control.toByte(), fsn.toByte(), cmdType.toByte(), (payload.size shr 8).toByte(), payload.size.toByte())
        val crc = crc16(payload)
        return header + payload + byteArrayOf((crc shr 8).toByte(), crc.toByte())
    }

    /** One TLV entry: 1-byte type, 1-byte length, the value. */
    fun tlv(type: Int, value: ByteArray): ByteArray = byteArrayOf(type.toByte(), value.size.toByte()) + value

    fun tlv(type: Int, vararg value: Int): ByteArray = tlv(type, value.map { it.toByte() }.toByteArray())

    /** [value] as a big-endian `uint16`, for the custom EQ's centre frequency. */
    fun be16(value: Int): ByteArray = byteArrayOf((value shr 8).toByte(), value.toByte())

    /** The TLV entries of [payload] (type to value), stopping at the first malformed one. */
    fun readTlvs(payload: ByteArray): Map<Int, ByteArray> {
        val out = LinkedHashMap<Int, ByteArray>()
        var i = 0
        while (i + 2 <= payload.size) {
            val type = payload[i].u8()
            val len = payload[i + 1].u8()
            if (i + 2 + len > payload.size) break
            out[type] = payload.copyOfRange(i + 2, i + 2 + len)
            i += 2 + len
        }
        return out
    }

    /** One complete, CRC-checked frame the earbuds sent. */
    class Decoded(val control: Int, val fsn: Int, val cmdType: Int, val payload: ByteArray) {
        val isResponse: Boolean get() = (control shr 1) and 3 == DATA_TYPE_RESPONSE
        val isNotify: Boolean get() = (control shr 1) and 3 == DATA_TYPE_NOTIFY
        val hasTlv: Boolean get() = (control shr 7) and 1 == 1

        /** `payload[0]` (0 = success) stripped off, when there is a status byte; empty when the reply failed. */
        fun afterStatus(): ByteArray? = if (payload.isEmpty()) null else if (payload[0].u8() == 0) payload.copyOfRange(1, payload.size) else null
    }

    /**
     * Reassembles the SPP byte stream into frames (one read is not one frame, and one read can hold several).
     * A bad CRC or a short header drops one byte and keeps scanning, so a resync after noise never wedges the channel.
     */
    class Reader {
        private var buffer = ByteArray(0)

        fun feed(bytes: ByteArray): List<Decoded> {
            buffer += bytes
            val out = mutableListOf<Decoded>()
            while (true) {
                val sof = buffer.indexOfFirst { it.u8() == SOF }
                if (sof < 0) {
                    buffer = ByteArray(0)
                    break
                }
                if (sof > 0) buffer = buffer.copyOfRange(sof, buffer.size)
                if (buffer.size < HEADER_SIZE) break
                val length = buffer.be16(4)
                val total = HEADER_SIZE + length + 2
                if (buffer.size < total) break
                val control = buffer[1].u8()
                val fsn = buffer[2].u8()
                val cmdType = buffer[3].u8()
                val payload = buffer.copyOfRange(HEADER_SIZE, HEADER_SIZE + length)
                val crc = buffer.be16(HEADER_SIZE + length)
                if (crc == crc16(payload)) {
                    out.add(Decoded(control, fsn, cmdType, payload))
                    buffer = buffer.copyOfRange(total, buffer.size)
                } else {
                    // Not a real frame at this offset (or noise): move past the SOF byte and keep scanning.
                    buffer = buffer.copyOfRange(1, buffer.size)
                }
            }
            return out
        }
    }
}

internal fun Byte.u8(): Int = toInt() and 0xFF
internal fun ByteArray.be16(at: Int): Int = (this[at].u8() shl 8) or this[at + 1].u8()
