package io.github.omegadestroyer.pairfree.protocol.hoco

/**
 * Bluetrum's ABmate frames as hoco.music builds them (docs/hoco/PROTOCOL.md section 5): `sequence, command, type, fragment, length, payload`. The sequence number's low four
 * bits count frames; the fragment byte's high nibble is the number of frames minus one and its low nibble this frame's index. Identical to GOBOULT's and boAt's (both resellers
 * of the same Bluetrum ABmate SDK): docs/UPSTREAM.md notes none, since no open-source project was used for either.
 */
public object HocoBluetrumFrame {
    public const val REQUEST: Int = 1
    public const val RESPONSE: Int = 2
    public const val NOTIFY: Int = 3
    public const val HEADER: Int = 5

    /** The payload the app assumes until the earbuds say how large a packet they take. */
    public const val DEFAULT_PAYLOAD: Int = 15

    /** The frames of one request, the first carrying the sequence number [seq] and each next one the number after it. */
    public fun frames(seq: Int, command: Int, payload: ByteArray, maxPayload: Int = DEFAULT_PAYLOAD): List<ByteArray> {
        val room = maxPayload.coerceIn(1, 255)
        val count = if (payload.isEmpty()) 1 else (payload.size + room - 1) / room
        require(count in 1..16) { "payload too long for one request" }
        return (0 until count).map { index ->
            val chunk = payload.copyOfRange(minOf(index * room, payload.size), minOf((index + 1) * room, payload.size))
            byteArrayOf(((seq + index) and 15).toByte(), command.toByte(), REQUEST.toByte(), (((count - 1) shl 4) or index).toByte(), chunk.size.toByte()) + chunk
        }
    }

    public class Packet(public val command: Int, public val type: Int, public val payload: ByteArray)

    /** Cuts frames out of the stream and puts fragments together. */
    public class Reader {
        private var buffer = ByteArray(0)
        private val parts = HashMap<Int, ByteArray>()

        public fun push(bytes: ByteArray): List<Packet> {
            buffer += bytes
            val out = ArrayList<Packet>()
            while (buffer.size >= HEADER) {
                val type = buffer[2].toInt() and 0xFF
                if (type !in REQUEST..NOTIFY) {
                    buffer = buffer.copyOfRange(1, buffer.size)
                    continue
                }
                val length = buffer[4].toInt() and 0xFF
                if (buffer.size < HEADER + length) break
                val command = buffer[1].toInt() and 0xFF
                val count = ((buffer[3].toInt() and 0xF0) shr 4) + 1
                val index = buffer[3].toInt() and 0x0F
                val data = buffer.copyOfRange(HEADER, HEADER + length)
                buffer = buffer.copyOfRange(HEADER + length, buffer.size)
                val key = command shl 8 or type
                val held = if (index == 0) data else (parts[key] ?: continue) + data
                if (index + 1 < count) {
                    parts[key] = held
                } else {
                    parts.remove(key)
                    out.add(Packet(command, type, held))
                }
            }
            return out
        }
    }

    /** `tag, length, value` entries, as the information reply holds them. A value longer than what is left ends the list. */
    public fun entries(payload: ByteArray): List<Pair<Int, ByteArray>> {
        val out = ArrayList<Pair<Int, ByteArray>>()
        var at = 0
        while (at + 2 <= payload.size) {
            val length = payload[at + 1].toInt() and 0xFF
            if (at + 2 + length > payload.size) break
            out.add((payload[at].toInt() and 0xFF) to payload.copyOfRange(at + 2, at + 2 + length))
            at += 2 + length
        }
        return out
    }
}
