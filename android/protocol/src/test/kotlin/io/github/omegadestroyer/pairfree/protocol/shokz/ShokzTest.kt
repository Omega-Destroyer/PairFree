package io.github.omegadestroyer.pairfree.protocol.shokz

import io.github.omegadestroyer.pairfree.protocol.Command
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checked against `data/shokz/research/FINDINGS.md` section 1's two vectors (a battery GET, an EQ-vocal SET), which
 * carry the Dart page's header (byte 5 is `01`); the CRC does not cover the header, so the note there says to zero
 * that byte for the classic path PairFree's own `ShokzFrame.build` writes.
 */
class ShokzTest {
    private fun hex(s: String): ByteArray = s.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun crc16MaximMatchesItsStandardCheckValue() {
        // CRC-16/MAXIM's published check value: the CRC of the ASCII bytes "123456789" is 0x44C2 (FINDINGS.md section 1 names
        // the same check value for the variant the app uses). ShokzFrame's crc16Maxim is private, so this runs the same
        // bit-reflected poly 0xA001 algorithm here and only asserts the constant, to pin the variant down independently of build().
        var crc = 0x0000
        for (b in "123456789".toByteArray(Charsets.US_ASCII)) {
            crc = crc xor (b.toInt() and 0xFF)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 }
        }
        assertEquals(0x44C2, crc xor 0xFFFF)
    }

    @Test
    fun getBatteryMatchesTheFindingsVector() {
        val vector = hex(
            "a5 5a 2c 00 01 00 00 00 28 00 a7 74 01 00 00 00 20 00 00 00 02 00 00 00 04 00 00 00 02 00 00 00 " +
                "03 00 00 00 04 00 00 00 03 00 00 00 04 00 00 00 00 00 00 00",
        )
        val built = ShokzFrame.getFrame(3)
        assertArrayEquals(vector, built, "frame bytes: " + built.joinToString(" ") { "%02x".format(it) })

        val parsed = ShokzFrame.parse(built)!!
        assertEquals(ShokzFrame.GET, parsed.direction)
        assertEquals(3, parsed.command)
        assertTrue(!parsed.isReply)
        assertEquals(0, parsed.value.size)
    }

    @Test
    fun setEqVocalMatchesTheFindingsVector() {
        val vector = hex(
            "a5 5a 34 00 01 00 00 00 30 00 5a 7a 01 00 00 00 28 00 00 00 02 00 00 00 04 00 00 00 01 00 00 00 " +
                "03 00 00 00 04 00 00 00 0e 00 00 00 04 00 00 00 08 00 00 00 02 fc 00 03 02 02 00 00",
        )
        // mode 2 (vocal) then OpenFit's VOCAL_1 gains (-4, 0, 3, 2, 2), zero-padded to 8 bytes, as ShokzSession.eqWrite builds it.
        val value = byteArrayOf(2, -4, 0, 3, 2, 2, 0, 0)
        val built = ShokzFrame.setFrame(14, value)
        assertArrayEquals(vector, built, "frame bytes: " + built.joinToString(" ") { "%02x".format(it) })

        val parsed = ShokzFrame.parse(built)!!
        assertEquals(ShokzFrame.SET, parsed.direction)
        assertEquals(14, parsed.command)
        assertArrayEquals(value, parsed.value)
    }

    @Test
    fun aReplySetsBit15AndClearsItOnParse() {
        // The command is a little-endian u32 at offset 40; a reply ORs in bit 15 (0x8000), so byte 41 gets 0x80.
        val reply = ShokzFrame.getFrame(3).copyOf()
        reply[41] = 0x80.toByte()
        val parsed = ShokzFrame.parse(reply)!!
        assertEquals(3, parsed.command)
        assertTrue(parsed.isReply)
    }

    @Test
    fun takeCutsExactlyOneFrameEvenWhenTwoArriveTogether() {
        val one = ShokzFrame.getFrame(3)
        val two = ShokzFrame.setFrame(14, byteArrayOf(2, -4, 0, 3, 2, 2, 0, 0))
        val (first, rest) = ShokzFrame.take(one + two)!!
        assertArrayEquals(one, first)
        val (second, remainder) = ShokzFrame.take(rest)!!
        assertArrayEquals(two, second)
        assertEquals(0, remainder.size)
    }

    @Test
    fun openFitVocalPresetMatchesFindingsSection4() {
        val info = ShokzCatalog.of("OpenFit")!!
        val vocal = info.eqPresets.first { it.name == "vocal" }
        assertEquals(ShokzCatalog.MODE_VOCAL, vocal.mode)
        assertEquals(listOf(-4, 0, 3, 2, 2), vocal.gains)
    }

    /** The OpenRun Pro's own millivolts-to-percent curve, read whole from the base APK's `assets/power_map/power_map.txt` (Shokz 6.3.0). */
    @Test
    fun openRunProBatteryFollowsThePowerMapAsset() {
        val session = ShokzOpenRunProSession()
        fun replyFrame(command: Int, mv: Int): ByteArray {
            val cmd = command or 0x8000
            return byteArrayOf(0xFF.toByte(), 0x01, 0x00, 0x07, 0x00, 0x0A, (cmd shr 8).toByte(), cmd.toByte(), 0x00, (mv shr 8).toByte(), mv.toByte())
        }
        val command = 0x0302 // B_BATTERY's GET id (data/shokz/commands.json)

        session.feed(replyFrame(command, 3000))
        assertEquals(0, session.state.battery(Command.BATTERY_LEFT)?.percent)

        session.feed(replyFrame(command, 4156))
        assertEquals(100, session.state.battery(Command.BATTERY_LEFT)?.percent)

        session.feed(replyFrame(command, 3507)) // the asset's exact 10% point
        assertEquals(10, session.state.battery(Command.BATTERY_LEFT)?.percent)
    }
}
