package io.github.omegadestroyer.pairfree.protocol.vivo

/**
 * vivo's own GAIA packet ("V1V2Packet" in the decompiled app, com.vivo.vivotws 2.2.41.9, class V5.b): a vendor id (2 bytes, big-endian), a command number
 * with the ack bit ([VivoWire.ACK_BIT]) set in a reply (2 bytes, big-endian), then the payload. That inner layout is read byte for byte from V5.b.a().
 * The outer serial envelope wrapping it (`FF`, a version byte, a flags byte, a one-byte length) was not read in vivo's own code this pass: V5.b's class only
 * builds the vendor+command+payload part, and the lower transport that frames it over the classic channel sits behind obfuscated glue this pass did not
 * reach. What is used here is the plain GAIA v1/v2 envelope every other GAIA-over-RFCOMM brand in this codebase uses on the same custom service UUID (Jabra;
 * Sennheiser's Gaia3Packet, which is the same header with a v3 command word): `FF`, version, flags (0, as the classic-Bluetooth brands here send), a
 * one-byte payload length, then V5.b's four bytes and the payload. docs/vivo/PROTOCOL.md section 3 carries this as an inference, not a read byte, and a
 * device report is the only way to confirm it (the registry's vivo-envelope item).
 */
public class VivoPacket(public val vendor: Int, public val command: Int, public val payload: ByteArray = ByteArray(0)) {
    public val isReply: Boolean get() = command and VivoWire.ACK_BIT != 0
    public val asked: Int get() = command and VivoWire.ACK_BIT.inv()

    public fun bytes(): ByteArray {
        val body = byteArrayOf((vendor shr 8).toByte(), vendor.toByte(), (command shr 8).toByte(), command.toByte()) + payload
        // The length byte is the payload alone, matching [HEAD] (which already counts the vendor and command bytes) and the Sennheiser Gaia3Packet
        // precedent this class's own doc follows: this pass found it written as body.size (double-counting vendor+command), which left every encoded
        // frame 4 bytes short of what VivoParser.feed expected and so unparseable on its own output; fixed here, no round-trip test existed to catch it.
        return byteArrayOf(START.toByte(), VERSION.toByte(), 0, payload.size.toByte()) + body
    }

    override fun equals(other: Any?): Boolean = other is VivoPacket && vendor == other.vendor && command == other.command && payload.contentEquals(other.payload)

    override fun hashCode(): Int = (vendor * 31 + command) * 31 + payload.contentHashCode()

    public companion object {
        public const val START: Int = 0xFF
        public const val VERSION: Int = 1
        /** The envelope's fixed bytes before the payload: start, version, flags, length, vendor (2) and command (2). */
        public const val HEAD: Int = 8
    }
}

/** Cuts what the channel gives into [VivoPacket]s, resynchronising after anything that does not look like one. */
public class VivoParser {
    private var pending = ByteArray(0)

    public fun feed(bytes: ByteArray): List<VivoPacket> {
        val out = mutableListOf<VivoPacket>()
        pending += bytes
        while (pending.isNotEmpty()) {
            if ((pending[0].toInt() and 0xFF) != VivoPacket.START) {
                skip(1)
                continue
            }
            if (pending.size < 4) break
            val version = pending[1].toInt() and 0xFF
            val flags = pending[2].toInt() and 0xFF
            if (version !in 1..2 || flags != 0) {
                skip(1)
                continue
            }
            val length = pending[3].toInt() and 0xFF
            val size = VivoPacket.HEAD + length
            if (pending.size < size) break
            val vendor = ((pending[4].toInt() and 0xFF) shl 8) or (pending[5].toInt() and 0xFF)
            val command = ((pending[6].toInt() and 0xFF) shl 8) or (pending[7].toInt() and 0xFF)
            out += VivoPacket(vendor, command, pending.copyOfRange(8, size))
            skip(size)
        }
        return out
    }

    private fun skip(n: Int) {
        pending = pending.copyOfRange(n.coerceAtMost(pending.size), pending.size)
    }
}
