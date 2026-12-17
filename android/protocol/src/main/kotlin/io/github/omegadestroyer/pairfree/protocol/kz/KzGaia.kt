package io.github.omegadestroyer.pairfree.protocol.kz

/**
 * One GAIA message as KZ Audio 1.0.8's Qualcomm plugin sends it (docs/kz/PROTOCOL.md, Qualcomm GAIA): vendor and command word, both big-endian, then the
 * payload. V1/V2 uses vendor 10 and a 16-bit command; a response has the acknowledgement bit `8000` added and starts its payload with a status byte. V3 uses
 * vendor 29 and the word `feature << 9 | type << 7 | command` (command 0, notification 1, response 2, error 3); its replies and notifications carry the
 * payload directly. Over Bluetooth LE the raw packet goes out; over serial it is wrapped in the RFCOMM envelope of [classic].
 */
public class KzGaiaPacket(public val vendor: Int, public val word: Int, public val payload: ByteArray = ByteArray(0)) {
    public val isV3: Boolean get() = vendor == KzWire.GAIA_VENDOR_V3
    public val feature: Int get() = (word shr 9) and 0x7F
    public val type: Int get() = (word shr 7) and 3
    public val command: Int get() = word and 0x7F
    public val isReply: Boolean get() = isV3 && type == KzWire.GAIA_V3_TYPE_RESPONSE
    public val isNotification: Boolean get() = isV3 && type == KzWire.GAIA_V3_TYPE_NOTIFICATION
    public val isError: Boolean get() = isV3 && type == KzWire.GAIA_V3_TYPE_ERROR

    /** A V1/V2 packet's command with the acknowledgement bit removed. */
    public val baseCommand: Int get() = word and 0x7FFF
    public val isV1V2Response: Boolean get() = vendor == KzWire.GAIA_VENDOR && (word and KzWire.GAIA_ACK) != 0

    /** The packet as Bluetooth LE carries it: vendor, word, payload. */
    public fun raw(): ByteArray = byteArrayOf((vendor shr 8).toByte(), vendor.toByte(), (word shr 8).toByte(), word.toByte()) + payload

    /**
     * The packet inside the serial (RFCOMM) transport frame of [version] (1 on opening): `FF`, version, flags, the payload's length (the vendor and the
     * command word are not counted), then the raw packet. The frames PairFree sends hold at most 254 bytes of payload.
     */
    public fun classic(version: Int = 1): ByteArray {
        require(payload.size <= KzWire.GAIA_RFCOMM_MAX_PAYLOAD) { "a serial GAIA frame holds at most ${KzWire.GAIA_RFCOMM_MAX_PAYLOAD} bytes of payload" }
        return byteArrayOf(KzWire.GAIA_RFCOMM_SOF.toByte(), version.toByte(), 0, payload.size.toByte()) + raw()
    }

    override fun equals(other: Any?): Boolean = other is KzGaiaPacket && vendor == other.vendor && word == other.word && payload.contentEquals(other.payload)

    override fun hashCode(): Int = (vendor * 31 + word) * 31 + payload.contentHashCode()

    override fun toString(): String = "KzGaiaPacket(${vendor.toString(16).padStart(4, '0')}:${word.toString(16).padStart(4, '0')} ${payload.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }})"

    public companion object {
        public fun v1v2(command: Int, payload: ByteArray = ByteArray(0), ack: Boolean = false): KzGaiaPacket =
            KzGaiaPacket(KzWire.GAIA_VENDOR, if (ack) command or KzWire.GAIA_ACK else command and 0x7FFF, payload)

        public fun v3(feature: Int, command: Int, type: Int = KzWire.GAIA_V3_TYPE_COMMAND, payload: ByteArray = ByteArray(0)): KzGaiaPacket =
            KzGaiaPacket(KzWire.GAIA_VENDOR_V3, (feature shl 9) or (type shl 7) or (command and 0x7F), payload)

        /** Reads a raw packet (vendor, word, payload) as Bluetooth LE hands it over. */
        public fun parse(raw: ByteArray): KzGaiaPacket? {
            if (raw.size < 4) return null
            val vendor = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
            val word = ((raw[2].toInt() and 0xFF) shl 8) or (raw[3].toInt() and 0xFF)
            return KzGaiaPacket(vendor, word, raw.copyOfRange(4, raw.size))
        }
    }
}

/**
 * Takes what the channel gives and returns the GAIA packets in it. On Bluetooth LE ([classic] false) each value is one packet, as the app's LeGatt reader
 * takes it. On the serial channel ([classic] true) it keeps a state machine across reads: `FF`, version, flags, the payload's length (two bytes when
 * version 4 or later sets flag bit 1), the vendor, the word and the payload, and skips the trailing checksum byte when flag bit 0 is set.
 */
public class KzGaiaReader(private val classic: Boolean) {
    private var pending = ByteArray(0)

    public fun feed(bytes: ByteArray): List<KzGaiaPacket> {
        if (!classic) return if (bytes.size >= 4) listOfNotNull(KzGaiaPacket.parse(bytes)) else emptyList()
        val out = mutableListOf<KzGaiaPacket>()
        if (bytes.isNotEmpty()) pending += bytes
        while (pending.isNotEmpty()) {
            if ((pending[0].toInt() and 0xFF) != KzWire.GAIA_RFCOMM_SOF) {
                pending = pending.copyOfRange(1, pending.size)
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
            KzGaiaPacket.parse(pending.copyOfRange(head, head + 4 + length))?.let { out += it }
            pending = if (pending.size > size) pending.copyOfRange(size, pending.size) else ByteArray(0)
        }
        return out
    }
}
