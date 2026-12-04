package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.toHex
import io.github.omegadestroyer.pairfree.protocol.toHex2

/**
 * One GAIA message as Moondrop's app builds it (docs/moondrop/PROTOCOL.md section 3): the vendor (`001D`, Qualcomm's, for every feature plugin; `000A` for the
 * version negotiation that comes first) and a command word, both big-endian, then the payload. The word is feature << 9 | type << 7 | command; a reply has
 * type 2, a notification type 1, an error type 3. The v1/v2 negotiation message has no feature: its word `0300` is answered with the acknowledgement bit
 * `8000` added.
 *
 * On Bluetooth LE the message goes out as it is ([raw]); on the serial channel it gets Moondrop's envelope ([classic]): `FF`, the transport version,
 * flags, the payload's length (the vendor and the word are not counted).
 */
public class MoondropPacket(public val vendor: Int, public val word: Int, public val payload: ByteArray = ByteArray(0)) {
    public val feature: Int get() = (word shr 9) and 0x7F
    public val type: Int get() = (word shr 7) and 3
    public val command: Int get() = word and 0x7F
    public val isReply: Boolean get() = type == TYPE_RESPONSE
    public val isNotification: Boolean get() = type == TYPE_NOTIFICATION
    public val isError: Boolean get() = type == TYPE_ERROR

    /** The message as Bluetooth LE carries it: vendor, word, payload. */
    public fun raw(): ByteArray = byteArrayOf((vendor shr 8).toByte(), vendor.toByte(), (word shr 8).toByte(), word.toByte()) + payload

    /**
     * The message for the serial channel at the sender's [version] (1 until the earbuds have agreed to 4, as the app does). A payload over 255 bytes needs
     * the two-byte length, which the app's reader accepts from version 4 on (flags bit 1); the app writes it for payloads that long.
     */
    public fun classic(version: Int = 1): ByteArray {
        val long = payload.size > 255
        require(!long || version >= 4) { "a payload over 255 bytes needs transport version 4" }
        require(payload.size <= MAX_PAYLOAD) { "a Moondrop GAIA frame holds at most $MAX_PAYLOAD bytes of payload" }
        val head = if (long) {
            byteArrayOf(START.toByte(), version.toByte(), 2, (payload.size shr 8).toByte(), payload.size.toByte())
        } else {
            byteArrayOf(START.toByte(), version.toByte(), 0, payload.size.toByte())
        }
        return head + raw()
    }

    override fun equals(other: Any?): Boolean = other is MoondropPacket && vendor == other.vendor && word == other.word && payload.contentEquals(other.payload)

    override fun hashCode(): Int = (vendor * 31 + word) * 31 + payload.contentHashCode()

    override fun toString(): String = "MoondropPacket(${vendor.toHex(4)}:${word.toHex(4)} ${payload.joinToString("") { it.toHex2() }})"

    public companion object {
        public const val START: Int = 0xFF
        public const val MAX_PAYLOAD: Int = 65_535
        public const val TYPE_COMMAND: Int = 0
        public const val TYPE_NOTIFICATION: Int = 1
        public const val TYPE_RESPONSE: Int = 2
        public const val TYPE_ERROR: Int = 3

        /** The Qualcomm vendor id the feature plugins use, and the v1/v2 vendor of the negotiation that comes first. */
        public const val VENDOR: Int = 0x001D
        public const val VENDOR_NEGOTIATION: Int = 0x000A

        /** The command word for [feature]'s [command] of [type]. */
        public fun word(feature: Int, command: Int, type: Int = TYPE_COMMAND): Int = (feature shl 9) or (type shl 7) or command

        /** A request to [feature]'s [command]. */
        public fun request(feature: Int, command: Int, payload: ByteArray = ByteArray(0)): MoondropPacket = MoondropPacket(VENDOR, word(feature, command), payload)
    }
}

/**
 * Takes what the channel gives and returns the messages in it. [classic] is the serial channel: it keeps a state machine across reads, looks for `FF` only
 * between frames, reads the version, the flags and the length (two bytes when version 4 or later sets flag bit 1), then the vendor, the word and the payload,
 * and skips the trailing checksum byte when flag bit 0 is set without checking it, as the app's reader does. Bluetooth LE ([classic] false) hands each value
 * over whole: the app adds no reassembly there.
 */
public class MoondropReader(private val classic: Boolean) {
    private var pending = ByteArray(0)

    public fun feed(bytes: ByteArray): List<MoondropPacket> {
        if (!classic) return if (bytes.size >= 4) listOf(packet(bytes, 0, bytes.size)) else emptyList()
        val out = mutableListOf<MoondropPacket>()
        pending += bytes
        while (pending.isNotEmpty()) {
            if ((pending[0].toInt() and 0xFF) != MoondropPacket.START) {
                skip(1)
                continue
            }
            if (pending.size < 4) break
            val version = pending[1].toInt() and 0xFF
            val flags = pending[2].toInt() and 0xFF
            val extended = version >= 4 && flags and 2 != 0
            val lengthBytes = if (extended) 2 else 1
            if (pending.size < 3 + lengthBytes) break
            val length = if (extended) ((pending[3].toInt() and 0xFF) shl 8) or (pending[4].toInt() and 0xFF) else pending[3].toInt() and 0xFF
            val head = 3 + lengthBytes
            val size = head + 4 + length + (flags and 1)
            if (pending.size < size) break
            out += packet(pending, head, head + 4 + length)
            skip(size)
        }
        return out
    }

    private fun packet(from: ByteArray, start: Int, end: Int): MoondropPacket {
        fun u8(i: Int) = from[i].toInt() and 0xFF
        return MoondropPacket((u8(start) shl 8) or u8(start + 1), (u8(start + 2) shl 8) or u8(start + 3), from.copyOfRange(start + 4, end))
    }

    private fun skip(n: Int) {
        pending = pending.copyOfRange(n, pending.size)
    }
}
