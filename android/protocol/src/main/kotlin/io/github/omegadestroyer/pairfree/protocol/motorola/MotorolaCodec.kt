package io.github.omegadestroyer.pairfree.protocol.motorola

/**
 * One Motorola MIPP PDU frame (docs/motorola/PROTOCOL.md): HEAD, a 16-bit little-endian body length, then the body
 * (16-bit big-endian opcode, type, result, 16-bit little-endian payload length and sequence, payload), a reflected
 * CRC-32 of HEAD through the payload (little-endian) and TAIL.
 */
internal class MotorolaFrame(
    val opcode: Int,
    val type: Int,
    val result: Int,
    val seq: Int,
    val payload: ByteArray,
) {
    override fun toString(): String = "MotorolaFrame(opcode=$opcode, type=$type, result=$result, seq=$seq, payload=${payload.size} bytes)"
}

/** The frame layout, CRC, sequence counters and stream reassembly of Motorola's MIPP PDU protocol. */
internal object MotorolaCodec {
    private val head = MotorolaWire.HEAD_TEXT.encodeToByteArray()
    private val tail = MotorolaWire.TAIL_TEXT.encodeToByteArray()

    /** Standard reflected CRC-32 (polynomial 0xEDB88320, initial and final XOR 0xFFFFFFFF), over [data] from 0 to [length]. */
    fun crc32(data: ByteArray, length: Int): Int {
        var crc = -1
        for (i in 0 until length) {
            crc = crc xor (data[i].toInt() and 0xFF)
            for (bit in 0 until 8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor -306674912 else crc ushr 1
            }
        }
        return crc.inv()
    }

    /** Builds one frame. [type] defaults to the app's command type (128, command with acknowledgement). */
    fun encode(opcode: Int, payload: ByteArray = ByteArray(0), seq: Int = 0, type: Int = MotorolaWire.TYPE_COMMAND_ACK, result: Int = 0): ByteArray {
        val bodyLength = 8 + payload.size
        val out = ByteArray(head.size + 2 + bodyLength + 4 + tail.size)
        var at = 0
        for (b in head) out[at++] = b
        out[at++] = (bodyLength and 0xFF).toByte()
        out[at++] = ((bodyLength ushr 8) and 0xFF).toByte()
        out[at++] = ((opcode ushr 8) and 0xFF).toByte()
        out[at++] = (opcode and 0xFF).toByte()
        out[at++] = type.toByte()
        out[at++] = result.toByte()
        out[at++] = (payload.size and 0xFF).toByte()
        out[at++] = ((payload.size ushr 8) and 0xFF).toByte()
        out[at++] = (seq and 0xFF).toByte()
        out[at++] = ((seq ushr 8) and 0xFF).toByte()
        for (b in payload) out[at++] = b
        val crc = crc32(out, at)
        out[at++] = (crc and 0xFF).toByte()
        out[at++] = ((crc ushr 8) and 0xFF).toByte()
        out[at++] = ((crc ushr 16) and 0xFF).toByte()
        out[at++] = ((crc ushr 24) and 0xFF).toByte()
        for (b in tail) out[at++] = b
        return out
    }

    /** Parses exactly one whole frame; null if [bytes] is not one (bad header, length, CRC or tail). */
    fun parse(bytes: ByteArray): MotorolaFrame? {
        if (bytes.size < head.size + 2 + 8 + 4 + tail.size) return null
        for (i in head.indices) if (bytes[i] != head[i]) return null
        val bodyLength = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8)
        if (bodyLength < 8) return null
        if (bytes.size != head.size + 2 + bodyLength + 4 + tail.size) return null
        val tailAt = head.size + 2 + bodyLength + 4
        for (i in tail.indices) if (bytes[tailAt + i] != tail[i]) return null
        val payloadLength = (bytes[10].toInt() and 0xFF) or ((bytes[11].toInt() and 0xFF) shl 8)
        if (bodyLength != 8 + payloadLength) return null
        val crcAt = head.size + 2 + bodyLength
        val stored = (bytes[crcAt].toInt() and 0xFF) or ((bytes[crcAt + 1].toInt() and 0xFF) shl 8) or
            ((bytes[crcAt + 2].toInt() and 0xFF) shl 16) or ((bytes[crcAt + 3].toInt() and 0xFF) shl 24)
        if (stored != crc32(bytes, crcAt)) return null
        val opcode = ((bytes[6].toInt() and 0xFF) shl 8) or (bytes[7].toInt() and 0xFF)
        val type = bytes[8].toInt() and 0xFF
        val result = bytes[9].toInt() and 0xFF
        val seq = (bytes[12].toInt() and 0xFF) or ((bytes[13].toInt() and 0xFF) shl 8)
        val payload = bytes.copyOfRange(14, 14 + payloadLength)
        return MotorolaFrame(opcode, type, result, seq, payload)
    }

    /** Reassembles frames from the byte stream, skipping bytes outside a frame and waiting for the rest of a split one. */
    class Decoder {
        private var buffer = ByteArray(0)

        fun feed(chunk: ByteArray): List<MotorolaFrame> {
            if (chunk.isEmpty()) return emptyList()
            val merged = ByteArray(buffer.size + chunk.size)
            buffer.copyInto(merged, 0)
            chunk.copyInto(merged, buffer.size)
            buffer = merged
            val frames = ArrayList<MotorolaFrame>()
            while (true) {
                val start = indexOfHead(buffer)
                if (start < 0) {
                    // Keep what might be the beginning of a HEAD split across reads.
                    val keep = maxOf(0, buffer.size - (head.size - 1))
                    buffer = if (keep == 0) ByteArray(0) else buffer.copyOfRange(buffer.size - keep, buffer.size)
                    break
                }
                if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
                if (buffer.size < 6) break
                val bodyLength = (buffer[4].toInt() and 0xFF) or ((buffer[5].toInt() and 0xFF) shl 8)
                if (bodyLength < 8 || bodyLength > 4096) {
                    buffer = buffer.copyOfRange(1, buffer.size)
                    continue
                }
                val total = head.size + 2 + bodyLength + 4 + tail.size
                if (buffer.size < total) break
                val candidate = buffer.copyOfRange(0, total)
                val frame = parse(candidate)
                if (frame == null) {
                    buffer = buffer.copyOfRange(1, buffer.size)
                    continue
                }
                frames += frame
                buffer = if (buffer.size == total) ByteArray(0) else buffer.copyOfRange(total, buffer.size)
            }
            return frames
        }

        private fun indexOfHead(bytes: ByteArray): Int {
            if (bytes.size < head.size) return -1
            var i = 0
            while (i + head.size <= bytes.size) {
                var match = true
                for (j in head.indices) if (bytes[i + j] != head[j]) { match = false; break }
                if (match) return i
                i++
            }
            return -1
        }
    }

    /** Reads a 16-bit unsigned little-endian value. */
    fun u16le(bytes: ByteArray, at: Int): Int = (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)

    /** Reads a 16-bit unsigned big-endian value. */
    fun u16be(bytes: ByteArray, at: Int): Int = ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)

    /** Reads a signed 32-bit little-endian value. */
    fun i32le(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8) or
            ((bytes[at + 2].toInt() and 0xFF) shl 16) or ((bytes[at + 3].toInt() and 0xFF) shl 24)

    /** Reads a 32-bit IEEE float, little-endian. */
    fun f32le(bytes: ByteArray, at: Int): Float = Float.fromBits(i32le(bytes, at))

    fun writeI32le(out: ByteArray, at: Int, value: Int) {
        out[at] = (value and 0xFF).toByte()
        out[at + 1] = ((value ushr 8) and 0xFF).toByte()
        out[at + 2] = ((value ushr 16) and 0xFF).toByte()
        out[at + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    fun writeF32le(out: ByteArray, at: Int, value: Float) = writeI32le(out, at, value.toRawBits())

    fun f32leBytes(value: Float): ByteArray {
        val out = ByteArray(4)
        writeF32le(out, 0, value)
        return out
    }
}

/**
 * The app's per-channel sequence counters (`BudsProxy.q`): opcodes 0 and 1 use sequence 0 and leave the counter alone;
 * diagnostics opcodes 1282/1283 and 1792/1793 use their own counters (never sent by PairFree); everything else counts
 * up from 0 on one shared counter. Reset for each channel.
 */
internal class MotorolaBuilder {
    private var f = 0
    private var g = 0
    private var h = 0

    fun reset() {
        f = 0
        g = 0
        h = 0
    }

    fun nextSequence(opcode: Int): Int = when (opcode) {
        0, 1 -> 0
        1282 -> { h = 0; f++ }
        1283 -> h++
        1792 -> { g = 0; 0 }
        1793 -> g++
        else -> f++
    }

    fun frame(opcode: Int, payload: ByteArray = ByteArray(0), type: Int = MotorolaWire.TYPE_COMMAND_ACK): ByteArray {
        val seq = nextSequence(opcode)
        return MotorolaCodec.encode(opcode, payload, seq = seq, type = type)
    }

    fun frame(opcode: Int, vararg payload: Int): ByteArray {
        val bytes = ByteArray(payload.size) { payload[it].toByte() }
        return frame(opcode, bytes)
    }

    fun frame(opcode: Int, payload: List<Int>): ByteArray = frame(opcode, ByteArray(payload.size) { payload[it].toByte() })
}
