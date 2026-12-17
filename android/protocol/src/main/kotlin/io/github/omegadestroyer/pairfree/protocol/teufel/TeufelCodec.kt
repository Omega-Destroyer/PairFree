package io.github.omegadestroyer.pairfree.protocol.teufel

/**
 * Teufel's three wire formats (docs/teufel/PROTOCOL.md sections 2 to 4): GAIA v1 and v3 both carry an XOR checksum, as
 * the Teufel Go app always sets flags 01; RACE is the plain Airoha frame PairFree's other brands use. The codecs here are
 * pure framing and byte helpers; the sessions build the commands and parse the payloads.
 */
public data class TeufelGaiaPacket(
    val version: Int,
    val flags: Int,
    val vendor: Int,
    val command: Int,
    val payload: ByteArray,
) {
    val acknowledgement: Boolean get() = version == TeufelWire.VERSION_GAIA1 && (command and 0x8000) != 0
    val baseCommand: Int get() = command and 0x7FFF
    val packetType: Int get() = (command shr 7) and 0x03
    val feature: Int get() = command ushr 9
    val id: Int get() = command and 0x7F
}

public data class TeufelRacePacket(
    val type: Int,
    val id: Int,
    val payload: ByteArray,
) {
    val isReply: Boolean get() = type == TeufelWire.RACE_RESPONSE || type == TeufelWire.RACE_INDICATION
    val isIndication: Boolean get() = type == TeufelWire.RACE_INDICATION
}

public object TeufelCodec {
    public fun checksum(bytes: ByteArray, from: Int = 0, until: Int = bytes.size): Int {
        var x = 0
        for (i in from until until) x = x xor (bytes[i].toInt() and 0xFF)
        return x
    }

    /** A GAIA frame with flags 01 and the XOR checksum the Teufel app always sends. */
    public fun gaia(version: Int, vendor: Int, command: Int, payload: ByteArray): ByteArray {
        require(payload.size <= 254) { "GAIA payload too long" }
        val out = ByteArray(9 + payload.size)
        out[0] = TeufelWire.START_BYTE.toByte()
        out[1] = version.toByte()
        out[2] = TeufelWire.FLAGS_CHECKSUM.toByte()
        out[3] = payload.size.toByte()
        out[4] = (vendor shr 8).toByte()
        out[5] = vendor.toByte()
        out[6] = (command shr 8).toByte()
        out[7] = command.toByte()
        payload.copyInto(out, 8)
        out[8 + payload.size] = checksum(out, 0, 8 + payload.size).toByte()
        return out
    }

    /** GAIA v1 frame for [vendor] ([TeufelWire.VENDOR_QUALCOMM] or [TeufelWire.VENDOR_TEUFEL]) and command id. */
    public fun gaia1(vendor: Int, command: Int, payload: ByteArray = ByteArray(0)): ByteArray = gaia(TeufelWire.VERSION_GAIA1, vendor, command, payload)

    /** GAIA v3 Teufel feature 0x20 command (or, with [type], response/notification/error). */
    public fun gaia3(id: Int, payload: ByteArray = ByteArray(0), type: Int = TeufelWire.GAIA3_TYPE_COMMAND, feature: Int = TeufelWire.GAIA3_FEATURE_TEUFEL, vendor: Int = TeufelWire.VENDOR_TEUFEL): ByteArray =
        gaia(TeufelWire.VERSION_GAIA3, vendor, (feature shl 9) or (type shl 7) or (id and 0x7F), payload)

    /** A RACE frame: id is the canonical little-endian 16-bit id (e.g. 0xEE18 goes on the wire 18 EE). */
    public fun race(id: Int, payload: ByteArray = ByteArray(0), type: Int = TeufelWire.RACE_COMMAND): ByteArray {
        require(payload.size + 2 <= 0xFFFF) { "RACE payload too long" }
        val out = ByteArray(6 + payload.size)
        val len = payload.size + 2
        out[0] = TeufelWire.RACE_START.toByte()
        out[1] = type.toByte()
        out[2] = len.toByte()
        out[3] = (len shr 8).toByte()
        out[4] = id.toByte()
        out[5] = (id shr 8).toByte()
        payload.copyInto(out, 6)
        return out
    }

    public fun u16be(bytes: ByteArray, at: Int): Int = ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)
    public fun u16le(bytes: ByteArray, at: Int): Int = (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
    public fun s16be(bytes: ByteArray, at: Int): Int = u16be(bytes, at).toShort().toInt()
    public fun u32le(bytes: ByteArray, at: Int): Long =
        (bytes[at].toInt() and 0xFF).toLong() or
            ((bytes[at + 1].toInt() and 0xFF).toLong() shl 8) or
            ((bytes[at + 2].toInt() and 0xFF).toLong() shl 16) or
            ((bytes[at + 3].toInt() and 0xFF).toLong() shl 24)
    public fun s32le(bytes: ByteArray, at: Int): Int = u32le(bytes, at).toInt()
    public fun putU16be(out: ByteArray, at: Int, v: Int) {
        out[at] = (v shr 8).toByte()
        out[at + 1] = v.toByte()
    }
    public fun putU16le(out: ByteArray, at: Int, v: Int) {
        out[at] = v.toByte()
        out[at + 1] = (v shr 8).toByte()
    }
    public fun putS32le(out: ByteArray, at: Int, v: Int) {
        out[at] = v.toByte()
        out[at + 1] = (v shr 8).toByte()
        out[at + 2] = (v shr 16).toByte()
        out[at + 3] = (v shr 24).toByte()
    }
}

/** Reassembles GAIA v1/v3 frames from a byte stream and checks their XOR checksum. */
public class TeufelGaiaParser {
    private var buf = ByteArray(0)

    public fun feed(bytes: ByteArray): List<TeufelGaiaPacket> {
        buf += bytes
        val out = ArrayList<TeufelGaiaPacket>()
        var pos = 0
        while (pos < buf.size) {
            if ((buf[pos].toInt() and 0xFF) != TeufelWire.START_BYTE.toInt()) {
                pos++
                continue
            }
            if (pos + 4 > buf.size) break
            val version = buf[pos + 1].toInt() and 0xFF
            if (version != TeufelWire.VERSION_GAIA1 && version != TeufelWire.VERSION_GAIA3) {
                pos++
                continue
            }
            val flags = buf[pos + 2].toInt() and 0xFF
            val length = buf[pos + 3].toInt() and 0xFF
            val total = 8 + length + if (flags and TeufelWire.FLAGS_CHECKSUM != 0) 1 else 0
            if (pos + total > buf.size) break
            val frame = buf.copyOfRange(pos, pos + total)
            val payload = frame.copyOfRange(8, 8 + length)
            val check = TeufelCodec.checksum(frame, 0, 8 + length)
            val ok = flags and TeufelWire.FLAGS_CHECKSUM == 0 || (frame[8 + length].toInt() and 0xFF) == check
            if (ok) {
                val vendor = TeufelCodec.u16be(frame, 4)
                val command = TeufelCodec.u16be(frame, 6)
                out += TeufelGaiaPacket(version, flags, vendor, command, payload)
            }
            pos += total
        }
        buf = if (pos >= buf.size) ByteArray(0) else buf.copyOfRange(pos, buf.size)
        return out
    }

    public fun reset() { buf = ByteArray(0) }
}

/** Reassembles RACE frames from a byte stream. */
public class TeufelRaceParser {
    private var buf = ByteArray(0)

    public fun feed(bytes: ByteArray): List<TeufelRacePacket> {
        buf += bytes
        val out = ArrayList<TeufelRacePacket>()
        var pos = 0
        while (pos < buf.size) {
            if ((buf[pos].toInt() and 0xFF) != TeufelWire.RACE_START) {
                pos++
                continue
            }
            if (pos + 6 > buf.size) break
            val type = buf[pos + 1].toInt() and 0xFF
            if (type != TeufelWire.RACE_COMMAND && type != TeufelWire.RACE_RESPONSE &&
                type != TeufelWire.RACE_COMMAND_NO_RESPONSE && type != TeufelWire.RACE_INDICATION
            ) {
                pos++
                continue
            }
            val len = TeufelCodec.u16le(buf, pos + 2)
            if (len < 2 || len > 1400) {
                pos++
                continue
            }
            val total = 4 + len
            if (pos + total > buf.size) break
            val frame = buf.copyOfRange(pos, pos + total)
            val id = TeufelCodec.u16le(frame, 4)
            val payload = frame.copyOfRange(6, total)
            out += TeufelRacePacket(type, id, payload)
            pos += total
        }
        buf = if (pos >= buf.size) ByteArray(0) else buf.copyOfRange(pos, buf.size)
        return out
    }

    public fun reset() { buf = ByteArray(0) }
}
