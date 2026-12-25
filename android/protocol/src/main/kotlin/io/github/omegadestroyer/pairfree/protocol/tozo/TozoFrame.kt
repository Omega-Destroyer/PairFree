package io.github.omegadestroyer.pairfree.protocol.tozo

/**
 * TOZO's unified frame (docs/tozo/PROTOCOL.md section 3; the app's `DataEncoderImpl`): `cmd0 cmd1 length payload... checksum`, where [length] is the payload's
 * size as one byte and the checksum is the sum of the payload's bytes modulo 256 (the header is not summed). The app writes the length byte as `(byte) payload.size`,
 * so a payload over 255 bytes (the Airoha equalizer's coefficients) carries the size modulo 256; this keeps that.
 */
public object TozoFrame {
    /** The first byte of a command: a read, a write, a notification; the same three for the charging case's own link. */
    public val FIRST_BYTES: Set<Int> = setOf(0x00, 0x10, 0x20, 0x01, 0x11, 0x21)

    public fun encode(cmd: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        var sum = 0
        for (b in payload) sum += b.toInt() and 0xFF
        val out = ByteArray(payload.size + 4)
        out[0] = (cmd shr 8).toByte()
        out[1] = cmd.toByte()
        out[2] = payload.size.toByte()
        payload.copyInto(out, 3)
        out[out.size - 1] = sum.toByte()
        return out
    }

    /** The command number of an encoded frame. */
    public fun cmdOf(frame: ByteArray): Int = ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF)

    /** The 16-bit number a read's reply or a notification carries: the same two bytes. */
    public class Frame(public val cmd: Int, public val payload: ByteArray)

    /** Reassembles frames from the notification characteristic's reads (one read is usually one frame). */
    public class Stream {
        private var buffer = ByteArray(0)

        public fun feed(bytes: ByteArray): List<Frame> {
            buffer += bytes
            val out = mutableListOf<Frame>()
            while (buffer.size >= 4) {
                val first = buffer[0].toInt() and 0xFF
                if (first !in FIRST_BYTES) {
                    buffer = buffer.copyOfRange(1, buffer.size)
                    continue
                }
                val length = buffer[2].toInt() and 0xFF
                val total = length + 4
                if (buffer.size < total) break
                var sum = 0
                for (i in 3 until 3 + length) sum += buffer[i].toInt() and 0xFF
                if ((sum and 0xFF) != (buffer[total - 1].toInt() and 0xFF)) {
                    buffer = buffer.copyOfRange(1, buffer.size)
                    continue
                }
                out += Frame(((first shl 8) or (buffer[1].toInt() and 0xFF)), buffer.copyOfRange(3, 3 + length))
                buffer = buffer.copyOfRange(total, buffer.size)
            }
            if (buffer.size > MAX_BUFFER) buffer = ByteArray(0)
            return out
        }

        private companion object {
            const val MAX_BUFFER = 4096
        }
    }
}

/**
 * What a TOZO earbud's Bluetooth LE advert says of itself, as the app's scanner reads it (`BleScanner.parseTozo`): the first 0xFF byte of the record is followed by the
 * six bytes of the earbuds' classic Bluetooth address, one id byte and then `W` `R` and a batch byte (the batch is kept when the byte before the 0xFF is not 10),
 * or the four letters `WOER`. The product's mark is the id followed by the batch, the batch left out when it is 00 (`0D0E` for the AeroSound6 Pro).
 */
public class TozoAdvert(public val address: String, public val id: String, public val batch: String) {
    public val mark: String get() = id + if (batch != "00") batch else ""

    public companion object {
        public fun parse(record: ByteArray): TozoAdvert? {
            val n = record.size
            val at = record.indexOfFirst { it == 0xFF.toByte() }
            if (at < 0) return null
            val withBatch = at == 0 || record[at - 1] != 10.toByte()
            if (at + 6 >= n || at + 7 >= n) return null
            val address = (1..6).joinToString(":") { hex(record[at + it]) }
            val id = hex(record[at + 7])
            if (at + 9 < n && record[at + 8] == 'W'.code.toByte() && record[at + 9] == 'R'.code.toByte()) {
                val batch = if (withBatch && at + 10 < n) hex(record[at + 10]) else ""
                return TozoAdvert(address, id, batch)
            }
            if (at + 11 < n && record[at + 8] == 'W'.code.toByte() && record[at + 9] == 'O'.code.toByte() && record[at + 10] == 'E'.code.toByte() && record[at + 11] == 'R'.code.toByte()) {
                return TozoAdvert(address, id, "")
            }
            return null
        }

        /**
         * The advert of a scanner that hands over manufacturer data by company id (Windows, BlueZ) and not the raw record: TOZO's address bytes begin where a company
         * id would, so the record is put back together as the scanner received it (length, 0xFF, the two id bytes, the data) and read by [parse].
         */
        public fun fromManufacturer(company: Int, data: ByteArray): TozoAdvert? =
            parse(byteArrayOf((data.size + 3).toByte(), 0xFF.toByte(), company.toByte(), (company shr 8).toByte()) + data)

        private fun hex(b: Byte): String = (b.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0')
    }
}
