package io.github.omegadestroyer.pairfree.protocol.baseus

internal fun Byte.u8(): Int = toInt() and 255
internal fun ByteArray.be16(at: Int): Int = (this[at].u8() shl 8) or this[at + 1].u8()
internal fun Int.be16(): ByteArray = byteArrayOf((this shr 8).toByte(), toByte())
internal fun pa(vararg bytes: Int): ByteArray = ByteArray(bytes.size) { bytes[it].toByte() }
internal fun ba(opcode: Int, vararg payload: Int): ByteArray = pa(0xba, opcode, *payload)
internal fun String.hexBytes(): ByteArray = ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }

internal object BaseusWire {
    /** The request categories of the app's classifier: opcodes it reads (01) and writes (03), from data/baseus/opcodes.json. */
    private val reads = BaseusOpcodes.READS
    private val writes = BaseusOpcodes.WRITES

    fun crc(bytes: ByteArray, end: Int = bytes.size): Int {
        var crc = 0xffff
        for (i in 0 until end) {
            crc = crc xor bytes[i].u8()
            repeat(8) { crc = (crc shr 1) xor (if (crc and 1 == 1) 0xa001 else 0) }
        }
        return crc
    }

    fun wrapped(message: ByteArray): ByteArray {
        val opcode = message[1].u8()
        val body = if (opcode == 1) pa(0xff) else message.copyOfRange(1, message.size)
        val category = when (opcode) {
            in reads -> 1
            in writes -> 3
            else -> 0
        }
        require(category == 0 || body.size <= 255)
        val data = if (category == 0) pa(2) + body else pa(2, category, body.size) + body
        val frame = pa(0x78, 0x9c) + (data.size + 6).be16() + data
        return frame + crc(frame).be16()
    }

    fun alarm(opcode: Int, action: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val frame = pa(0x55, 0xaa) + (8 + payload.size).be16() + pa(opcode, action) + payload
        return frame + crc(frame).be16()
    }

    fun records(frame: ByteArray): List<ByteArray> {
        val last = frame.size - 2
        if (last <= 5) return emptyList()
        val first = frame[5].u8()
        if (first == 0x1b || first == 0x4d) return listOf(pa(0xaa) + frame.copyOfRange(5, last))
        if (last < 8) return emptyList()
        // The first record has a category byte. The app's next record starts at its length.
        var offset = 6
        val packets = mutableListOf<ByteArray>()
        while (offset < last) {
            val size = frame[offset++].u8()
            if (size == 0 || offset + size > last) return emptyList()
            packets += pa(0xaa) + frame.copyOfRange(offset, offset + size)
            offset += size
        }
        return packets
    }
}

internal class BaseusFrameReader(private val first: Int, private val second: Int) {
    private var pending = ByteArray(0)

    fun feed(input: ByteArray): List<ByteArray> {
        val packets = mutableListOf<ByteArray>()
        pending += input
        var start = 0
        while (start + 1 < pending.size) {
            if (pending[start].u8() != first || pending[start + 1].u8() != second) {
                start++
                continue
            }
            if (start + 4 > pending.size) break
            val length = pending.be16(start + 2)
            if (length !in 8..8192) {
                start++
                continue
            }
            if (start + length > pending.size) break
            val packet = pending.copyOfRange(start, start + length)
            if (BaseusWire.crc(packet, length - 2) == packet.be16(length - 2)) packets += packet
            start += length
        }
        pending = pending.copyOfRange(start, pending.size)
        return packets
    }
}

internal class BaseusRawReader(private val size: (ByteArray, Int, Int) -> Int?) {
    private var pending = ByteArray(0)

    fun feed(input: ByteArray): List<ByteArray> {
        pending += input
        val packets = mutableListOf<ByteArray>()
        var start = 0
        while (start + 1 < pending.size) {
            val length = if (pending[start].u8() == 0xaa) size(pending, start + 2, pending[start + 1].u8()) else null
            if (length == null) {
                start++
                continue
            }
            val end = start + 2 + length
            if (end > pending.size) break
            packets += pending.copyOfRange(start, end)
            start = end
        }
        pending = pending.copyOfRange(start, pending.size)
        return packets
    }
}
