package io.github.omegadestroyer.pairfree.protocol.kz

/**
 * JieLi RCSP frames as KZ Audio 1.0.8 speaks them (docs/kz/PROTOCOL.md, JieLi RCSP): `FE DC BA`, flags, opcode, a 16-bit big-endian parameter length,
 * the body and `EF`. A command's body is the sequence byte 1 then its parameters; a response's is the status byte, the sequence byte and the attributes.
 * Attributes in a body are LTV records `[length (type plus value)][type][value]`. Nothing has been tried on a device.
 */
public class KzRcspFrame(public val flags: Int, public val opcode: Int, public val body: ByteArray) {
    public val isCommand: Boolean get() = flags and KzWire.RCSP_COMMAND_FLAG != 0
    public val isResponse: Boolean get() = !isCommand

    /** The status byte of a response. */
    public val status: Int get() = body.firstOrNull()?.let { it.toInt() and 0xFF } ?: -1

    /** The parameters of a command, after its sequence byte. */
    public val requestData: ByteArray get() = if (body.size > 1) body.copyOfRange(1, body.size) else ByteArray(0)

    /** The attribute bytes of a response, after its status and sequence bytes. */
    public val responseData: ByteArray get() = if (body.size > 2) body.copyOfRange(2, body.size) else ByteArray(0)

    public fun encode(): ByteArray = KzRcsp.frame(flags, opcode, body)

    override fun toString(): String = "KzRcspFrame(flags=${flags.toString(16)}, opcode=$opcode, body=${body.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }})"

    public companion object {
        /** Parses the first frame in [bytes], or null when it is not a whole RCSP frame. */
        public fun decode(bytes: ByteArray): KzRcspFrame? {
            if (bytes.size < 8) return null
            if ((bytes[0].toInt() and 0xFF) != KzWire.RCSP_SOF || (bytes[1].toInt() and 0xFF) != KzWire.RCSP_SECOND || (bytes[2].toInt() and 0xFF) != KzWire.RCSP_THIRD) return null
            val flags = bytes[3].toInt() and 0xFF
            val opcode = bytes[4].toInt() and 0xFF
            val length = ((bytes[5].toInt() and 0xFF) shl 8) or (bytes[6].toInt() and 0xFF)
            if (bytes.size != 8 + length) return null
            if ((bytes[8 + length - 1].toInt() and 0xFF) != KzWire.RCSP_EOF) return null
            return KzRcspFrame(flags, opcode, bytes.copyOfRange(7, 7 + length))
        }
    }
}

/** One LTV attribute of an RCSP body. */
public class KzRcspAttr(public val type: Int, public val value: ByteArray)

/** A JieLi VoiceMode: [mode] (0 Close, 1 Noise reduction, 2 Transparency), the per-ear maximum and current levels, nine bytes on the wire. */
public data class KzVoiceMode(val mode: Int, val leftMax: Int, val rightMax: Int, val leftCur: Int, val rightCur: Int) {
    public fun encode(): ByteArray = byteArrayOf(
        (mode and 0xFF).toByte(),
        ((leftMax shr 8) and 0xFF).toByte(), (leftMax and 0xFF).toByte(),
        ((rightMax shr 8) and 0xFF).toByte(), (rightMax and 0xFF).toByte(),
        ((leftCur shr 8) and 0xFF).toByte(), (leftCur and 0xFF).toByte(),
        ((rightCur shr 8) and 0xFF).toByte(), (rightCur and 0xFF).toByte(),
    )

    public companion object {
        public fun decode(bytes: ByteArray): KzVoiceMode? {
            if (bytes.size < 9) return null
            fun u16(at: Int) = ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)
            return KzVoiceMode(bytes[0].toInt() and 0xFF, u16(1), u16(3), u16(5), u16(7))
        }
    }
}

public object KzRcsp {
    public fun frame(flags: Int, opcode: Int, body: ByteArray): ByteArray = byteArrayOf(
        KzWire.RCSP_SOF.toByte(), KzWire.RCSP_SECOND.toByte(), KzWire.RCSP_THIRD.toByte(), flags.toByte(), opcode.toByte(),
        ((body.size shr 8) and 0xFF).toByte(), (body.size and 0xFF).toByte(),
    ) + body + byteArrayOf(KzWire.RCSP_EOF.toByte())

    /** A command with sequence 1 and [data], flags `C0` (command, answer requested). */
    public fun request(opcode: Int, data: ByteArray = ByteArray(0)): ByteArray =
        frame(KzWire.RCSP_COMMAND_FLAG or KzWire.RCSP_ANSWER_FLAG, opcode, byteArrayOf(1) + data)

    public fun u16(value: Int): ByteArray = byteArrayOf(((value shr 8) and 0xFF).toByte(), (value and 0xFF).toByte())
    public fun u32(value: Long): ByteArray = byteArrayOf(((value shr 24) and 0xFF).toByte(), ((value shr 16) and 0xFF).toByte(), ((value shr 8) and 0xFF).toByte(), (value and 0xFF).toByte())
    public fun i32(value: Int): ByteArray = u32(value.toLong() and 0xFFFFFFFFL)

    /** An LTV record: its length byte counts the type byte and the value. */
    public fun attr(type: Int, value: ByteArray): ByteArray = byteArrayOf((value.size + 1).toByte(), type.toByte()) + value

    /** Reads the LTV records of [data]; stops at the first malformed one. */
    public fun attrs(data: ByteArray): List<KzRcspAttr> {
        val out = mutableListOf<KzRcspAttr>()
        var at = 0
        while (at + 2 <= data.size) {
            val len = data[at].toInt() and 0xFF
            if (len < 1 || at + 1 + len > data.size) break
            val type = data[at + 1].toInt() and 0xFF
            out += KzRcspAttr(type, data.copyOfRange(at + 2, at + 1 + len))
            at += 1 + len
        }
        return out
    }

    public fun getTargetInfo(): ByteArray = request(KzCommands.RCSP_CMD_3, byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0))

    public fun getSysInfo(mask: Int): ByteArray = request(KzCommands.RCSP_CMD_7, byteArrayOf(KzWire.RCSP_FUNCTION_ALL.toByte()) + u32(mask.toLong() and 0xFFFFFFFFL))

    public fun setSysInfo(vararg attrs: ByteArray): ByteArray = request(KzCommands.RCSP_CMD_8, byteArrayOf(KzWire.RCSP_FUNCTION_ALL.toByte()) + attrs.fold(ByteArray(0)) { acc, b -> acc + b })

    public fun getAdvInfo(mask: Long = KzWire.RCSP_MASK_ALL): ByteArray = request(KzCommands.RCSP_CMD_193, u32(mask))

    public fun setAdvInfo(vararg attrs: ByteArray): ByteArray = request(KzCommands.RCSP_CMD_192, attrs.fold(ByteArray(0)) { acc, b -> acc + b })

    public fun searchStart(): ByteArray = request(
        KzCommands.RCSP_CMD_25,
        byteArrayOf(KzWire.RCSP_SEARCH_START.toByte(), 1, 0, KzWire.RCSP_SEARCH_TIMEOUT_SECONDS.toByte(), 0, 0),
    )

    public fun searchStop(): ByteArray = request(KzCommands.RCSP_CMD_25, byteArrayOf(KzWire.RCSP_SEARCH_STOP.toByte(), 0, 0, 0, 0, 0))

    public fun setVolume(volume: Int): ByteArray = setSysInfo(attr(KzCommands.RCSP_SYSINFO_ATTR_1, byteArrayOf((volume and 0xFF).toByte())))

    public fun setVoiceMode(mode: KzVoiceMode): ByteArray = setSysInfo(attr(KzCommands.RCSP_SYSINFO_ATTR_13, mode.encode()))

    /** High and bass: the data is the bass int32 then the high int32, big-endian (CommandBuilder.buildSetHighAndBassCmd). */
    public fun highBassData(bass: Int, high: Int): ByteArray = i32(bass) + i32(high)

    public fun setHighBass(bass: Int, high: Int): ByteArray = setSysInfo(attr(KzCommands.RCSP_SYSINFO_ATTR_11, highBassData(bass, high)))

    /** The non-dynamic EQ value of attr4: the mode and ten signed gains. */
    public fun eqData(mode: Int, gains: List<Int>): ByteArray {
        val out = ByteArray(11)
        out[0] = (mode and 0x7F).toByte()
        for (i in 0 until 10) out[i + 1] = ((gains.getOrNull(i) ?: 0).coerceIn(-128, 127)).toByte()
        return out
    }

    public fun setEq(mode: Int, gains: List<Int>): ByteArray = setSysInfo(attr(KzCommands.RCSP_SYSINFO_ATTR_4, eqData(mode, gains)))

    public fun setDeviceName(name: ByteArray): ByteArray = setAdvInfo(attr(KzCommands.RCSP_ADV_ATTR_1, name))

    public fun setKeySettings(triples: List<Triple<Int, Int, Int>>): ByteArray {
        val data = ByteArray(triples.size * 3)
        triples.forEachIndexed { i, t ->
            data[i * 3] = (t.first and 0xFF).toByte()
            data[i * 3 + 1] = (t.second and 0xFF).toByte()
            data[i * 3 + 2] = (t.third and 0xFF).toByte()
        }
        return setAdvInfo(attr(KzCommands.RCSP_ADV_ATTR_2, data))
    }

    public fun setMicChannel(channel: Int): ByteArray = setAdvInfo(attr(KzCommands.RCSP_ADV_ATTR_4, byteArrayOf((channel and 0xFF).toByte())))

    public fun setWorkMode(mode: Int): ByteArray = setAdvInfo(attr(KzCommands.RCSP_ADV_ATTR_5, byteArrayOf((mode and 0xFF).toByte())))

    public fun setSelectedVoiceModes(modes: Collection<Int>): ByteArray {
        var mask = 0L
        for (mode in modes) if (mode in 0..31) mask = mask or (1L shl mode)
        return setAdvInfo(attr(KzCommands.RCSP_ADV_ATTR_10, u32(mask)))
    }
}

/** Takes bytes from a channel and returns the RCSP frames whole; partial frames wait for the next read. */
public class KzRcspReader {
    private var pending = ByteArray(0)

    public fun feed(bytes: ByteArray): List<KzRcspFrame> {
        val out = mutableListOf<KzRcspFrame>()
        if (bytes.isNotEmpty()) pending += bytes
        while (pending.isNotEmpty()) {
            val at = headerAt()
            if (at < 0) {
                // Keep only a suffix that could be the start of the header.
                pending = when {
                    pending.size >= 2 && pending[pending.size - 2] == KzWire.RCSP_SOF.toByte() && pending[pending.size - 1] == KzWire.RCSP_SECOND.toByte() -> pending.copyOfRange(pending.size - 2, pending.size)
                    pending[pending.size - 1] == KzWire.RCSP_SOF.toByte() -> pending.copyOfRange(pending.size - 1, pending.size)
                    else -> ByteArray(0)
                }
                break
            }
            if (at > 0) pending = pending.copyOfRange(at, pending.size)
            if (pending.size < 8) break
            val length = ((pending[5].toInt() and 0xFF) shl 8) or (pending[6].toInt() and 0xFF)
            val total = 8 + length
            if (pending.size < total) break
            if ((pending[total - 1].toInt() and 0xFF) != KzWire.RCSP_EOF) {
                pending = pending.copyOfRange(1, pending.size)
                continue
            }
            out += KzRcspFrame(pending[3].toInt() and 0xFF, pending[4].toInt() and 0xFF, pending.copyOfRange(7, 7 + length))
            pending = if (pending.size > total) pending.copyOfRange(total, pending.size) else ByteArray(0)
        }
        return out
    }

    private fun headerAt(): Int {
        for (i in 0..pending.size - 3) {
            if (pending[i] == KzWire.RCSP_SOF.toByte() && pending[i + 1] == KzWire.RCSP_SECOND.toByte() && pending[i + 2] == KzWire.RCSP_THIRD.toByte()) return i
        }
        return -1
    }
}
