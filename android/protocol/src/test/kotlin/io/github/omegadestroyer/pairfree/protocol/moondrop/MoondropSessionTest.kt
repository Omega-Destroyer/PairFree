package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Value
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
private fun String.bytes() = replace(" ", "").let { s -> ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }

/**
 * The Space Travel 2's session (docs/moondrop/PROTOCOL.md sections 3, 5, 8 and 19), against replies built by hand from the app's layouts. None is a capture from
 * earbuds; the mode and gain tables are Mooncontroller's hardware reports.
 */
class MoondropSessionTest {
    private val model = MoondropModels.ALL.first { it.name == "Space Travel 2" }

    /** A session taken through the negotiation and the feature list, as the earbuds would answer: battery, Audio Curation and DAC gain. */
    private fun opened(): MoondropSession {
        val s = MoondropSession(model)
        s.feed("000a8300 00 03 03 00".bytes())
        s.takeOutbox()
        s.feed("001d0101 00 00 02 08 05 0d 03 0f 01".bytes())
        return s
    }

    @Test
    fun theConversationOpensWithTheNegotiation() {
        val s = MoondropSession(model)
        assertEquals(listOf("000a0300"), s.start().map { it.hex() })
        assertTrue(s.answers(s.start()[0], MoondropSession.keyOf(0x000A, 0x8300)))
    }

    @Test
    fun onlyFamilyThreeGetsTheFeatureList() {
        val v3 = MoondropSession(model)
        v3.feed("000a8300 00 03 03 00".bytes())
        assertEquals(3, v3.family)
        assertEquals(listOf("001d0001"), v3.takeOutbox().map { it.hex() })
        val old = MoondropSession(model)
        old.feed("000a8300 00 02 02 01".bytes())
        assertTrue(old.takeOutbox().isEmpty())
        // A refusal (a non-zero status) starts nothing.
        val refused = MoondropSession(model)
        refused.feed("000a8300 01 03 03 00".bytes())
        assertTrue(refused.takeOutbox().isEmpty())
    }

    @Test
    fun theFeatureListRegistersAndReadsWhatTheEarbudsHave() {
        val s = MoondropSession(model)
        s.feed("000a8300 00 03 03 00".bytes())
        s.takeOutbox()
        s.feed("001d0101 01 00 02 08 05".bytes())
        // More to come: the next page is asked before anything else.
        assertEquals(listOf("001d0002"), s.takeOutbox().map { it.hex() })
        s.feed("001d0102 00 0d 03 0f 01".bytes())
        val out = s.takeOutbox().map { it.hex() }
        assertEquals(listOf("001d00070d", "001d000708", "001d0000", "001d0004", "001d0005", "001d1a00", "001d1000", "001d1002", "001d1003", "001d1e01"), out)
        assertEquals(mapOf(0 to 2, 8 to 5, 13 to 3, 15 to 1), s.featureVersions)
    }

    @Test
    fun theBatteryComesFromTheComponentsTheEarbudsList() {
        val s = opened()
        s.takeOutbox()
        s.feed("001d1b00 01 02 03".bytes())
        assertEquals(listOf("001d1a01010203"), s.takeOutbox().map { it.hex() })
        s.feed("001d1b01 01 50 02 4b 03 64".bytes())
        assertEquals(80, s.state.batteryLeft)
        assertEquals(75, s.state.batteryRight)
        assertEquals(100, s.state.batteryCase)
        // The change notification of the levels updates one earbud.
        s.feed("001d1a81 01 10".bytes())
        assertEquals(16, s.state.batteryLeft)
        // A value that is no percentage is left out.
        s.feed("001d1a81 02 ff".bytes())
        assertEquals(75, s.state.batteryRight)
    }

    @Test
    fun theNoiseModeIsReadFromTheIndexAndWrittenWithTheModelsByte() {
        val s = opened()
        s.feed("001d1103 02".bytes())
        assertEquals(Value.Number(2), s.state.values[Command.ANC_MODE])
        assertEquals(listOf(0, 1, 2), s.state.noiseModeValues)
        // Noise cancelling is written as byte 2, and read back afterwards.
        val anc = Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key
        assertEquals(listOf("001d100402"), s.set(Command.ANC_MODE, anc)!!.map { it.hex() })
        assertEquals(listOf("001d1003"), s.takeReadBacks().map { it.hex() })
        assertEquals(Value.Number(anc), s.state.values[Command.ANC_MODE])
        val transparency = Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key
        assertEquals(listOf("001d100404"), s.set(Command.ANC_MODE, transparency)!!.map { it.hex() })
        val off = Command.ANC_MODE.labels.entries.first { it.value == "off" }.key
        assertEquals(listOf("001d100401"), s.set(Command.ANC_MODE, off)!!.map { it.hex() })
        // A mode the model does not offer is refused.
        val adaptive = Command.ANC_MODE.labels.entries.first { it.value == "adaptive" }.key
        assertNull(s.set(Command.ANC_MODE, adaptive))
        // The notification of a change carries the same index.
        s.feed("001d1081 01 01".bytes())
        assertEquals(Value.Number(anc), s.state.values[Command.ANC_MODE])
    }

    @Test
    fun theDacGainRowFollowsTheSpaceTravel2sReversedTable() {
        val s = opened()
        assertTrue(s.groups.isEmpty())
        s.feed("001d1f01 00".bytes())
        val row = s.groups.single().settings.single() as Setting.Choice
        assertEquals(MoondropSession.KEY_DAC_GAIN, row.key)
        assertEquals("high", row.value)
        assertEquals(listOf("low", "medium", "high"), row.options)
        assertEquals(listOf("001d1e0202"), s.change(SettingChange.Choice(MoondropSession.KEY_DAC_GAIN, "low"))!!.map { it.hex() })
        assertEquals(listOf("001d1e01"), s.takeReadBacks().map { it.hex() })
        assertEquals("low", (s.groups.single().settings.single() as Setting.Choice).value)
        assertNull(s.change(SettingChange.Choice(MoondropSession.KEY_DAC_GAIN, "loud")))
    }

    @Test
    fun onlyTheTablesCommandsMayGoOut() {
        val s = MoondropSession(model)
        for (ok in listOf("000a0300", "001d0001", "001d0007 0d", "001d1a01 0102", "001d1004 02", "001d1e02 01")) assertTrue(s.allowed(ok.bytes()), ok)
        // Never sent: a command of a feature the table does not hold (storage 1D, the firmware commands of BASIC), an unlisted command, a reply as a message,
        // and a negotiation with a body.
        for (no in listOf("001d3a00", "001d0006", "001d0008", "001d1006 01", "001d1b01 0150", "000a0300 00", "000a0301", "0100")) assertFalse(s.allowed(no.bytes()), no)
    }

    @Test
    fun theSerialChannelWrapsInTheEnvelopeAtVersionOne() {
        val s = MoondropSession(model, ble = false)
        assertEquals("ff010000000a0300", s.bytes(s.start()[0]).hex())
        assertEquals("ff0100 02001d1a010102".replace(" ", ""), s.bytes("001d1a010102".bytes()).hex())
        // A reply arrives in the same envelope.
        val fed = s.feed("ff010004000a830000030300".bytes())
        assertEquals(3, s.family)
        assertTrue(fed.changed)
    }

    @Test
    fun theFirmwareTextAndAnErrorAreHandled() {
        val s = opened()
        s.feed("001d0105 31 2e 32 2e 33".bytes())
        assertEquals(Value.Text("1.2.3"), s.state.values[Command.FIRMWARE_VERSION])
        // An error reply answers the waiting message and changes nothing.
        val fed = s.feed("001d1b81 02".bytes())
        assertFalse(fed.changed)
    }

    @Test
    fun touchV2ReadsFivePackedBytesAndWritesTheWholeSet() {
        val s = MoondropSession(model)
        s.feed("000a8300 00 03 03 00".bytes())
        s.takeOutbox()
        s.feed("001d0101 00 00 02 16 01".bytes())
        val out = s.takeOutbox().map { it.hex() }
        assertTrue("001d2c01" in out && "001d2c02" in out, out.toString())
        // Default: left play/pause, right previous on the first gesture; the earbuds' current set differs.
        s.feed("001d2d01 12 33 00 44 77".bytes())
        s.feed("001d2d02 12 33 00 44 75".bytes())
        val left = s.groups.first { it.key == "touch_left" }.settings
        val right = s.groups.first { it.key == "touch_right" }.settings
        assertEquals(listOf("single", "double", "triple", "hold1", "hold3"), left.map { it.key.removePrefix("moondrop_touch_left_") })
        assertEquals("play_pause", (left[0] as Setting.Choice).value)
        assertEquals("previous", (right[0] as Setting.Choice).value)
        assertEquals("volume_down", (right[4] as Setting.Choice).value)
        assertEquals(8, (left[0] as Setting.Choice).options.size)
        // The current set is not the default, so the restore row shows.
        assertTrue(s.groups.any { it.key == "touch_default" })
        // Changing the left earbud's double tap to volume up writes all five bytes and keeps the right earbud's nibble.
        assertEquals(listOf("001d2c03 12 43 00 44 75".replace(" ", "")), s.change(SettingChange.Choice("moondrop_touch_left_double", "volume_up"))!!.map { it.hex() })
        assertEquals(listOf("001d2c02"), s.takeReadBacks().map { it.hex() })
        assertEquals("volume_up", (s.groups.first { it.key == "touch_left" }.settings[1] as Setting.Choice).value)
        // The right earbud's hold 3 s to none leaves the left nibble.
        assertEquals(listOf("001d2c03 12 43 00 44 70".replace(" ", "")), s.change(SettingChange.Choice("moondrop_touch_right_hold3", "none"))!!.map { it.hex() })
        // Restoring the defaults writes the default bytes.
        assertEquals(listOf("001d2c03 12 33 00 44 77".replace(" ", "")), s.change(SettingChange.Press(MoondropSession.KEY_TOUCH_DEFAULT))!!.map { it.hex() })
        assertFalse(s.groups.any { it.key == "touch_default" })
        // A reply of the wrong size is ignored, an unknown gesture or action refused.
        assertNull(s.change(SettingChange.Choice("moondrop_touch_left_swipe", "none")))
        assertNull(s.change(SettingChange.Choice("moondrop_touch_left_single", "dance")))
        for (ok in listOf("001d2c01", "001d2c02", "001d2c03 12 33 00 44 77")) assertTrue(s.allowed(ok.bytes()), ok)
    }
}
