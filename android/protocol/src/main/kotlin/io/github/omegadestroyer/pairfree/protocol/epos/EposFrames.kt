package io.github.omegadestroyer.pairfree.protocol.epos

import io.github.omegadestroyer.pairfree.protocol.sennheiser.NautilusPacket

/**
 * EPOS Connect 2.5.0's packets on the serial port (docs/epos/PROTOCOL.md): the Nautilus packet of EPOS' library (the same layout as the one Smart Control writes for
 * Sennheiser's Momentum 3, so [NautilusPacket]'s prefix and CRC are used), with the app's own framing around it: each `2A` and `3F` byte is escaped (`3F 2F`,
 * `3F 3F`) and one `2A` follows the packet. A command key is module shl 24, submodule shl 16 (0 where there is none), command.
 */
public object EposFrame {
    public fun key(module: Int, submodule: Int, command: Int): Int = (module shl 24) or (submodule shl 16) or command

    private fun le(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())

    private fun module(key: Int) = (key ushr 24) and 0xFF
    private fun submodule(key: Int) = (key ushr 16) and 0xFF
    private fun command(key: Int) = key and 0xFFFF

    /** The header of [key] as the packet holds it: module, the submodule where there is one, command; each two bytes little-endian. */
    public fun header(key: Int): ByteArray {
        val sub = submodule(key)
        return le(module(key)) + (if (sub != 0) le(sub) else ByteArray(0)) + le(command(key))
    }

    /** The packet of [key] with [params] (each two bytes little-endian), before the serial port's escaping. */
    public fun packet(key: Int, vararg params: Int): ByteArray {
        val payload = ByteArray(params.size * 2)
        for ((i, p) in params.withIndex()) le(p).copyInto(payload, i * 2)
        return NautilusPacket(module(key), submodule(key).takeIf { it != 0 }, command(key), payload).packet()
    }

    /** What goes to the serial port: the packet escaped, then the delimiter. */
    public fun of(key: Int, vararg params: Int): ByteArray = escape(packet(key, *params))

    public fun escape(packet: ByteArray): ByteArray {
        val out = ArrayList<Byte>(packet.size + 4)
        for (b in packet) {
            when (b.toInt() and 0xFF) {
                EposWire.DELIMITER -> {
                    out.add(EposWire.ESCAPE.toByte())
                    out.add(0x2F)
                }
                EposWire.ESCAPE -> {
                    out.add(EposWire.ESCAPE.toByte())
                    out.add(EposWire.ESCAPE.toByte())
                }
                else -> out.add(b)
            }
        }
        out.add(EposWire.DELIMITER.toByte())
        return out.toByteArray()
    }

    /**
     * The command key and the payload of a packet's [body] (header and payload, after the length and checksum), given the keys [known]: a submodule's header is two
     * bytes longer, so the keys say which length to read. Null when no known key starts the body.
     */
    public fun split(body: ByteArray, known: Collection<Int>): Pair<Int, ByteArray>? {
        for (key in known) {
            val head = header(key)
            if (body.size >= head.size && head.indices.all { body[it] == head[it] }) return key to body.copyOfRange(head.size, body.size)
        }
        return null
    }

    /** The payload as the two-byte numbers it holds. */
    public fun words(payload: ByteArray): IntArray = IntArray(payload.size / 2) { (payload[it * 2].toInt() and 0xFF) or ((payload[it * 2 + 1].toInt() and 0xFF) shl 8) }
}

/**
 * Cuts the serial port's bytes into packet bodies (header and payload). A packet is complete as soon as its length and checksum fit, with or without a delimiter
 * after it (the app hands its library every read with the delimiters taken out); a delimiter drops whatever is left unfinished.
 */
public class EposParser {
    private val data = ArrayList<Byte>()
    private var escaped = false

    public fun feed(bytes: ByteArray): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (escaped) {
                escaped = false
                when (v) {
                    EposWire.ESCAPE -> take(b, out)
                    0x2F -> take(EposWire.DELIMITER.toByte(), out)
                    else -> data.clear()
                }
                continue
            }
            when (v) {
                EposWire.ESCAPE -> escaped = true
                EposWire.DELIMITER -> data.clear()
                else -> take(b, out)
            }
        }
        return out
    }

    private fun take(b: Byte, out: MutableList<ByteArray>) {
        data.add(b)
        // Resynchronise on the packet's first bytes, so noise before a packet does not stop it.
        while (data.isNotEmpty() && !prefixFits()) data.removeAt(0)
        if (data.size < HEAD) return
        val length = at(8) or (at(9) shl 8)
        if (length > MAX_BODY) {
            data.removeAt(0)
            return
        }
        if (data.size < HEAD + length) return
        val body = ByteArray(length) { data[HEAD + it] }
        val crc = at(10) or (at(11) shl 8)
        if (NautilusPacket.crc8(body) == crc) out.add(body)
        data.clear()
    }

    private fun at(i: Int) = data[i].toInt() and 0xFF

    private fun prefixFits(): Boolean = (0 until minOf(data.size, NautilusPacket.PREFIX.size)).all { data[it] == NautilusPacket.PREFIX[it] }

    private companion object {
        const val HEAD = 12
        const val MAX_BODY = 1024
    }
}
