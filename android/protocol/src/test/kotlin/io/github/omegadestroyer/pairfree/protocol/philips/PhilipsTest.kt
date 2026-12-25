package io.github.omegadestroyer.pairfree.protocol.philips

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Philips' "Philips API Command" frame (data/philips/commands.json, docs/philips/PROTOCOL.md). Nothing here comes from a device. */
class PhilipsTest {
    private fun hex(bytes: ByteArray): String = bytes.joinToString(" ") { "%02X".format(it) }

    private fun u8(b: Byte): Int = b.toInt() and 0xFF

    /** Builds a reply frame the same way the earbuds would: header, the 2-byte command, the payload, then the XOR checksum. */
    private fun reply(command: Int, vararg payload: Int): ByteArray {
        val body = byteArrayOf(0xFF.toByte(), 0x01, 0x00, 0x04, 0x71, (command shr 8).toByte(), command.toByte()) +
            payload.map { it.toByte() }.toByteArray()
        body[2] = (body.size + 1).toByte()
        var x = 0
        for (b in body) x = x xor u8(b)
        return body + x.toByte()
    }

    private fun rows(session: PhilipsSession): Map<String, Setting> = session.groups.flatMap { it.settings }.associateBy { it.key }

    @Test
    fun theTableHoldsEveryModel() {
        assertEquals(93, PhilipsModels.ALL.size)
        assertEquals("Philips Fidelio L4", PhilipsModels.fromName("Philips Fidelio L4")?.name)
        assertNull(PhilipsModels.fromName("Sony WH-1000XM5"))
    }

    @Test
    fun startSendsOnlyWellFormedFrames() {
        val session = PhilipsSession(PhilipsModels.fromName("Philips TAT2139"))
        val frames = session.start()
        assertTrue(frames.isNotEmpty())
        for (f in frames) {
            assertEquals(0xFF, u8(f[0]))
            assertEquals(0x01, u8(f[1]))
            assertEquals(f.size, u8(f[2]))
            assertEquals(0x04, u8(f[3]))
            assertEquals(0x71, u8(f[4]))
            var x = 0
            for (i in 0 until f.size - 1) x = x xor u8(f[i])
            assertEquals(x, u8(f[f.size - 1]), "checksum of ${hex(f)}")
        }
    }

    @Test
    fun headphonesDoNotAskForTheRightEarOrTheCase() {
        val headphones = PhilipsSession(PhilipsModels.fromName("Philips TAH4209"))
        assertTrue(headphones.start().none { (u8(it[5]) shl 8) or u8(it[6]) == 0x80E1 })
        val earbuds = PhilipsSession(PhilipsModels.fromName("Philips TAT2139"))
        assertTrue(earbuds.start().any { (u8(it[5]) shl 8) or u8(it[6]) == 0x80E1 })
    }

    @Test
    fun batteryAndFirmwareFeedPublishTheSharedCommands() {
        val session = PhilipsSession(PhilipsModels.fromName("Philips TAT2139"))
        session.feed(reply(0x8012, *"S1_V1.2.3".toByteArray().map { it.toInt() }.toIntArray()))
        session.feed(reply(0x80E2, 55))
        session.feed(reply(0x80E1, 60))
        session.feed(reply(0x80E3, 70))
        assertEquals("S1_V1.2.3", session.state.firmware?.text)
        assertEquals(55, session.state.batteryLeft)
        assertEquals(60, session.state.batteryRight)
        assertEquals(70, session.state.batteryCase)
    }

    @Test
    fun ancSupportGatesTheModeChoice() {
        val session = PhilipsSession(null)
        // off, high, low, adaptive: bits 0-3.
        session.feed(reply(0x8020, 0x0F))
        session.feed(reply(0x8021, 1))
        val choice = rows(session).getValue("philips_noise_control") as Setting.Choice
        assertEquals("high", choice.value)
        assertEquals(listOf("off", "high", "low", "adaptive"), choice.options)
        assertNull(session.change(SettingChange.Choice("philips_noise_control", "wind")))
        val frames = session.change(SettingChange.Choice("philips_noise_control", "low"))
        assertNotNull(frames)
        assertEquals(0x8022, (u8(frames!![0][5]) shl 8) or u8(frames[0][6]))
        assertEquals(2, u8(frames[0][7]))
    }

    @Test
    fun touchLockIsTheSharedToggle() {
        val session = PhilipsSession(null)
        assertNull(session.set(Command.TOUCH_DISABLED, 1))
        session.feed(reply(0x8111, 0))
        assertEquals(false, session.state.switch(Command.TOUCH_DISABLED))
        val frames = session.set(Command.TOUCH_DISABLED, 1)
        assertNotNull(frames)
        assertEquals(0x8112, (u8(frames!![0][5]) shl 8) or u8(frames[0][6]))
        assertEquals(1, u8(frames[0][7]))
        assertEquals(0x8111, (u8(frames[1][5]) shl 8) or u8(frames[1][6]))
    }

    @Test
    fun sideToneIsABrandRowNotASharedCommand() {
        val session = PhilipsSession(null)
        assertEquals(emptyList<Any>(), session.groups)
        session.feed(reply(0x8115, 1))
        assertEquals(true, (rows(session).getValue("philips_side_tone") as Setting.Toggle).on)
        val frames = session.change(SettingChange.Toggle("philips_side_tone", false))
        assertNotNull(frames)
        assertEquals(0x8116, (u8(frames!![0][5]) shl 8) or u8(frames[0][6]))
        assertEquals(0, u8(frames[0][7]))
    }

    @Test
    fun theGenericEqualizerRoundTripsSignMagnitudeGains() {
        val session = PhilipsSession(null)
        session.feed(reply(0x80A0))
        assertEquals(listOf(62, 250, 1000, 4000, 8000, 16000), session.eqBandsHz)
        val gains = listOf(-5, 0, 3, -12, 12, -1)
        val frames = session.eqCustomFrames(gains)
        assertNotNull(frames)
        val written = frames!![0].copyOfRange(7, 13)
        assertEquals(listOf(0x85, 0x00, 0x03, 0x8C, 0x0C, 0x81), written.map { u8(it) })
        session.feed(reply(0x80A1, *written.map { u8(it) }.toIntArray()))
        assertEquals(gains, session.eqReport?.gains)
    }

    @Test
    fun airohaModelsDoNotOfferTheGenericEqualizer() {
        val session = PhilipsSession(PhilipsModels.fromName("Philips Fidelio L4"))
        session.feed(reply(0x80A0))
        assertEquals(emptyList<Int>(), session.eqBandsHz)
        assertNull(session.eqCustomFrames(List(6) { 0 }))
    }

    @Test
    fun aFrameTheReaderDoesNotRecogniseIsDropped() {
        val reader = PhilipsFrameReader()
        assertEquals(emptyList<ByteArray>(), reader.feed(byteArrayOf(0x00, 0x11, 0x22)))
        val frame = reply(0x8012, 1, 2)
        val rebuilt = reader.feed(byteArrayOf(0x00) + frame)
        assertEquals(1, rebuilt.size)
        assertEquals(hex(frame), hex(rebuilt[0]))
    }

    @Test
    fun aFrameSplitAcrossTwoReadsStillReassembles() {
        val reader = PhilipsFrameReader()
        val frame = reply(0x80E2, 42)
        assertEquals(emptyList<ByteArray>(), reader.feed(frame.copyOfRange(0, 4)))
        val rest = reader.feed(frame.copyOfRange(4, frame.size))
        assertEquals(1, rest.size)
        assertEquals(hex(frame), hex(rest[0]))
    }
}
