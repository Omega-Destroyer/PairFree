package io.github.omegadestroyer.pairfree.protocol.nothing

/**
 * One Nothing frame (docs/nothing/PROTOCOL.md section 2): `55`, the control field, the command, the
 * payload's length (each two bytes, low byte first), the frame sequence number [fsn], the payload, and
 * a CRC-16 when the control field says so. The control field carries the response code (bits 0 to 4;
 * 0 is success), the CRC bit (0x20), the multi-frame bit (0x40) and the device type (bits 8 to 11).
 */
public class NothingFrame(
    public val command: Int,
    public val payload: ByteArray = ByteArray(0),
    public val control: Int = NothingWire.CONTROL_SENT,
    public val fsn: Int = 0,
) {
    /** The response code: 0 success, 1 failure, 2 not activated, 3 not supported, 4 invalid parameter. */
    public val responseCode: Int get() = control and RESPONSE_CODE

    public val ok: Boolean get() = responseCode == 0

    public val hasCrc: Boolean get() = control and CRC_BIT != 0

    /** True for a frame the earbuds start, such as a battery event: the command keeps bit 15. */
    public val isRequest: Boolean get() = command and REQUEST_BIT != 0

    /** The command this frame answers: a reply carries it with bit 15 cleared ([NothingWire.REPLY_MASK]). */
    public val answers: Int get() = command or REQUEST_BIT

    public fun bytes(): ByteArray {
        require(payload.size <= MAX_PAYLOAD) { "payload too long: ${payload.size} bytes" }
        val head = byteArrayOf(
            NothingWire.START.toByte(),
            control.toByte(), (control shr 8).toByte(),
            command.toByte(), (command shr 8).toByte(),
            payload.size.toByte(), (payload.size shr 8).toByte(),
            fsn.toByte(),
        ) + payload
        if (!hasCrc) return head
        val crc = crc16(head)
        return head + byteArrayOf(crc.toByte(), (crc shr 8).toByte())
    }

    override fun equals(other: Any?): Boolean =
        other is NothingFrame && command == other.command && control == other.control && fsn == other.fsn && payload.contentEquals(other.payload)

    override fun hashCode(): Int = ((command * 31 + control) * 31 + fsn) * 31 + payload.contentHashCode()

    override fun toString(): String =
        "NothingFrame(${command.toString(16).padStart(4, '0')} ${NothingCommand.NAMES[command] ?: NothingCommand.NAMES[answers] ?: "?"}, " +
            "rsp=$responseCode, fsn=$fsn, payload=${payload.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }})"

    public companion object {
        internal const val HEADER = 8
        internal const val CRC_SIZE = 2
        internal const val RESPONSE_CODE = 0x1F
        internal const val CRC_BIT = 0x20
        internal const val REQUEST_BIT = 0x8000

        /** Longer than anything the earbuds send; a length past it means the stream is out of step. */
        internal const val MAX_PAYLOAD = 0x0800

        /** The control field for frames from the phone, with or without a CRC (the Ear (1) takes none). */
        public fun control(crc: Boolean): Int = if (crc) NothingWire.CONTROL_SENT else NothingWire.CONTROL_SENT and CRC_BIT.inv()

        /** CRC-16/MODBUS, as Nothing X's Utils.obtainCrc16 computes it: reflected polynomial 0xA001, initial 0xFFFF. */
        public fun crc16(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): Int {
            var crc = 0xFFFF
            for (i in from until to) {
                crc = crc xor (bytes[i].toInt() and 0xFF)
                repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 }
            }
            return crc
        }
    }
}

/**
 * Splits the byte stream into [NothingFrame]s by each one's length field. Reads come in any size, so
 * bytes are kept until a whole frame is there. Bytes before a `55` are dropped.
 *
 * It reads as the other clients do, not stricter. Nothing X never checks a CRC on what it receives (nothing calls
 * `Message.checkPacket`), nada takes a frame whose CRC does not match ("some devices have buggy CRC") and nadamas logs
 * the mismatch and carries on; and Nothing X's own splitter (`XDefaultParser.getReceiveCommand`) takes a frame
 * that sets the CRC bit but arrived as exactly header and payload as one without a CRC. PairFree used to drop every frame
 * whose CRC did not match, so earbuds that answered with a CRC it could not verify (the CMF Buds, issues #255,
 * #335 and #341: bytes came back and nothing was understood) looked silent. A frame is now taken when
 *  - its CRC matches, or
 *  - the CRC bit is set and the CRC does not match, but the control field is one Nothing's devices use and what
 *    follows the frame is the end of the bytes read so far or the next `55` ([crcMismatches]), or
 *  - the CRC bit is set, the CRC bytes are missing and the next `55` follows the payload at once, or the read
 *    that began the frame ended exactly after the payload ([crcMissing]).
 * A frame without a CRC bit is taken only with a control field Nothing's devices use. What the stream held is counted,
 * for the device report.
 */
public class NothingParser {
    private var buf = ByteArray(0)

    /** Bytes kept for a frame not yet complete. */
    public val pending: Int get() = buf.size

    /** Every byte that arrived, for the device report: it tells silent earbuds from replies PairFree could not read. */
    public var received: Long = 0L
        private set

    /** Frames taken, with whatever CRC they carried. */
    public var frames: Int = 0
        private set

    private var crcMatched = 0

    /** Frames taken although their CRC did not match (the earbuds' CRC may follow another rule). */
    public var crcMismatches: Int = 0
        private set

    /**
     * Frames whose CRC did not match Nothing X's rule (CRC-16/MODBUS over every byte before it, low byte first) but matched one
     * of the other rules in [matchingVariant], by the rule's name. Empty when every frame matched or none matched any.
     */
    public val crcVariantHits: MutableMap<String, Int> = linkedMapOf()

    /** Frames taken that set the CRC bit but carried no CRC bytes. */
    public var crcMissing: Int = 0
        private set

    /** Bytes dropped because they began no frame PairFree reads. */
    public var skipped: Long = 0L
        private set

    /** The first four bytes that arrived (at most four, as the reports' privacy rule allows for a message PairFree does not know). */
    public var firstBytes: ByteArray = ByteArray(0)
        private set

    public fun feed(bytes: ByteArray): List<NothingFrame> {
        received += bytes.size
        if (firstBytes.size < FIRST_BYTES) firstBytes += bytes.copyOfRange(0, minOf(bytes.size, FIRST_BYTES - firstBytes.size))
        // A frame the earlier read began, or one this read begins at its first byte: Nothing X's splitter takes the latter as
        // a frame without a CRC when the read ends exactly after the payload.
        val wholeRead = buf.isEmpty()
        buf += bytes
        val out = mutableListOf<NothingFrame>()
        while (true) {
            val start = buf.indexOf(NothingWire.START.toByte())
            if (start < 0) {
                skipped += buf.size
                buf = ByteArray(0)
                break
            }
            if (start > 0) {
                skipped += start
                buf = buf.copyOfRange(start, buf.size)
            }
            if (buf.size < NothingFrame.HEADER) break
            val control = u8(1) or (u8(2) shl 8)
            val command = u8(3) or (u8(4) shl 8)
            val length = u8(5) or (u8(6) shl 8)
            val crc = control and NothingFrame.CRC_BIT != 0
            // Without a CRC nothing checks the frame: take it only with a control field Nothing's devices use.
            if (length > NothingFrame.MAX_PAYLOAD || (!crc && !plausible(control))) {
                skip()
                continue
            }
            val plain = NothingFrame.HEADER + length
            var total = plain
            if (crc) {
                total = plain + NothingFrame.CRC_SIZE
                if (crcMissing > 0 && crcMatched == 0 && crcMismatches == 0 && buf.size >= plain) {
                    // These earbuds have sent only frames without the CRC bytes their control field announces.
                    crcMissing++
                    total = plain
                } else if (wholeRead && buf.size == plain && (crcMissing > 0 || crcMatched == 0)) {
                    // The read ended right after the payload: Nothing X's splitter takes that frame as one without a CRC.
                    crcMissing++
                    total = plain
                } else if (buf.size < total) {
                    break
                } else {
                    val got = u8(total - 2) or (u8(total - 1) shl 8)
                    if (got == NothingFrame.crc16(buf, 0, total - 2)) {
                        crcMatched++
                    } else if (plausible(control) && (buf.size == total || startsFrame(total)) && matchingVariant(total) != null) {
                        // A frame whose CRC follows another rule than Nothing X's, that the earbuds may use for their replies.
                        val name = matchingVariant(total)!!
                        crcVariantHits[name] = (crcVariantHits[name] ?: 0) + 1
                    } else if (plausible(control)) {
                        // What follows tells the two apart; with fewer than three bytes after the frame it cannot yet be told.
                        if (buf.size > total && buf.size < total + HEADER_LOOK) break
                        when {
                            // The CRC bytes are not there: the next frame follows the payload.
                            startsFrame(plain) && !startsFrame(total) -> {
                                crcMissing++
                                total = plain
                            }
                            // A CRC that does not match, in a frame that ends where the bytes end or where another begins.
                            buf.size == total || startsFrame(total) -> crcMismatches++
                            else -> {
                                skip()
                                continue
                            }
                        }
                    } else {
                        skip()
                        continue
                    }
                }
            }
            frames++
            out += NothingFrame(command, buf.copyOfRange(NothingFrame.HEADER, NothingFrame.HEADER + length), control, u8(7))
            buf = buf.copyOfRange(total, buf.size)
        }
        return out
    }

    /**
     * Which other CRC rule the frame of [total] bytes at the start of the buffer follows, if any (issues #255, #335 and #341: every frame
     * of a CMF Buds 2a, Neo and Pro 2 fails Nothing X's rule, which PairFree has copied from `Utils.obtainCrc16` and checked against
     * frames Nothing X sent). The device report counts the hits, so one report tells which rule the earbuds use.
     */
    private fun matchingVariant(total: Int): String? {
        val body = total - 2
        val lo = u8(body) or (u8(body + 1) shl 8)
        val hi = (u8(body) shl 8) or u8(body + 1)
        val frame = buf.copyOfRange(0, body)
        fun matches(name: String, crc: Int): String? = when {
            crc == lo -> name
            crc == hi -> "$name, high byte first"
            else -> null
        }
        val request = frame.copyOf().also { it[4] = (it[4].toInt() or 0x80).toByte() }
        val cleared = frame.copyOf().also { it[4] = (it[4].toInt() and 0x7F).toByte() }
        val requestControl = frame.copyOf().also { it[1] = 0x60; it[2] = 0x01 }
        val noFsn = frame.copyOfRange(0, 7) + frame.copyOfRange(8, body)
        return matches("MODBUS without the start byte", NothingFrame.crc16(frame, 1, body))
            ?: matches("MODBUS with the command's bit 15 set", NothingFrame.crc16(request))
            ?: matches("MODBUS with the command's bit 15 clear", NothingFrame.crc16(cleared))
            ?: matches("MODBUS with the request's control field", NothingFrame.crc16(requestControl))
            ?: matches("MODBUS without the sequence number", NothingFrame.crc16(noFsn))
            ?: matches("MODBUS over the payload", NothingFrame.crc16(frame, NothingFrame.HEADER, body))
            ?: matches("ARC (initial 0)", crc16(frame, 0xA001, 0x0000))
            ?: matches("XMODEM", crc16(frame, 0x1021, 0x0000, reflected = false))
            ?: matches("CCITT-FALSE", crc16(frame, 0x1021, 0xFFFF, reflected = false))
            ?: matches("KERMIT", crc16(frame, 0x8408, 0x0000))
            ?: matches("X-25", crc16(frame, 0x8408, 0xFFFF) xor 0xFFFF)
            ?: matches("sum of the bytes", frame.sumOf { it.toInt() and 0xFF } and 0xFFFF)
    }

    private fun crc16(bytes: ByteArray, poly: Int, init: Int, reflected: Boolean = true): Int {
        var crc = init
        for (b in bytes) {
            if (reflected) {
                crc = crc xor (b.toInt() and 0xFF)
                repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor poly else crc ushr 1 }
            } else {
                crc = crc xor ((b.toInt() and 0xFF) shl 8)
                repeat(8) { crc = if (crc and 0x8000 != 0) ((crc shl 1) xor poly) and 0xFFFF else (crc shl 1) and 0xFFFF }
            }
        }
        return crc
    }

    /** Drops the byte at the start: it began no frame, so the next `55` may. */
    private fun skip() {
        skipped++
        buf = buf.copyOfRange(1, buf.size)
    }

    private fun u8(at: Int): Int = buf[at].toInt() and 0xFF

    /** True when a frame header with a control field Nothing's devices use begins at [at]. */
    private fun startsFrame(at: Int): Boolean =
        at + 3 <= buf.size && u8(at) == NothingWire.START && plausible(u8(at + 1) or (u8(at + 2) shl 8))

    /** A control field with a device type of earbuds or headphones (1; 6 on the Headphone (1) and Neckband Pro in Nothing X's table) or a watch, a known response code and no other bits. */
    private fun plausible(control: Int): Boolean =
        control and UNUSED_BITS == 0 && (control shr 8) and 0x0F in DEVICE_TYPES && control and NothingFrame.RESPONSE_CODE <= MAX_RESPONSE_CODE

    private companion object {
        const val UNUSED_BITS = 0xF080
        const val FIRST_BYTES = 4
        const val HEADER_LOOK = 3
        val DEVICE_TYPES = setOf(1, 2, 6)
        const val MAX_RESPONSE_CODE = 12
    }
}
