package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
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

    /** A session after the negotiation and a feature list of [ids] (each at version 1) whose reads have not been answered yet. */
    private fun with(vararg ids: Int, product: MoondropModel? = null): MoondropSession {
        val s = MoondropSession(product)
        s.feed("000a8300 00 03 03 00".bytes())
        s.takeOutbox()
        s.feed(("001d0101 00" + ids.joinToString("") { "%02x01".format(it) }).bytes())
        s.takeOutbox()
        return s
    }

    private fun toggleRow(s: MoondropSession, key: String) = s.groups.flatMap { it.settings }.first { it.key == key } as Setting.Toggle

    @Test
    fun aSwitchSettingShowsWhenItsReadIsAnsweredAndWritesOneByte() {
        val s = with(0x11, 0x13)
        assertTrue(s.groups.isEmpty())
        s.feed("001d2301 01".bytes())
        assertTrue(toggleRow(s, "moondrop_in_ear").on)
        assertEquals(listOf("001d220200"), s.change(SettingChange.Toggle("moondrop_in_ear", false))!!.map { it.hex() })
        assertEquals(listOf("001d2201"), s.takeReadBacks().map { it.hex() })
        assertFalse(toggleRow(s, "moondrop_in_ear").on)
        // The same row for a feature the earbuds do not list is refused; so is a wrong kind of change.
        assertNull(with(0x13).change(SettingChange.Toggle("moondrop_in_ear", true)))
        assertNull(s.change(SettingChange.Choice("moondrop_in_ear", "on")))
    }

    @Test
    fun theBatterySaverIsTheInverseOfDynamicBass() {
        val s = with(0x1b)
        s.feed("001d3701 00".bytes())
        assertTrue(toggleRow(s, "moondrop_battery_saver").on)
        assertEquals(listOf("001d360200"), s.change(SettingChange.Toggle("moondrop_battery_saver", true))!!.map { it.hex() })
        assertEquals(listOf("001d360201"), s.change(SettingChange.Toggle("moondrop_battery_saver", false))!!.map { it.hex() })
        // The change notification updates it.
        s.feed("001d3681 00".bytes())
        assertTrue(toggleRow(s, "moondrop_battery_saver").on)
    }

    @Test
    fun ancV3ReadsAndWritesTheModeTheWindSwitchTheStrengthAndTheButtonsCycle() {
        val s = with(0x21)
        s.feed("001d4303 04".bytes())
        assertEquals(Value.Number(Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key), s.state.values[Command.ANC_MODE])
        assertEquals(listOf(0, 1, 2, 3), s.state.noiseModeValues)
        val off = Command.ANC_MODE.labels.entries.first { it.value == "off" }.key
        val transparency = Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key
        assertEquals(listOf("001d420400"), s.set(Command.ANC_MODE, off)!!.map { it.hex() })
        assertEquals(listOf("001d4203"), s.takeReadBacks().map { it.hex() })
        assertEquals(listOf("001d420402"), s.set(Command.ANC_MODE, transparency)!!.map { it.hex() })
        s.feed("001d4305 01".bytes())
        assertTrue(toggleRow(s, "moondrop_wind").on)
        assertEquals(listOf("001d420600"), s.change(SettingChange.Toggle("moondrop_wind", false))!!.map { it.hex() })
        s.feed("001d4308 01".bytes())
        val strength = s.groups.flatMap { it.settings }.first { it.key == "moondrop_anc_strength" } as Setting.Choice
        assertEquals("deep_sea", strength.value)
        assertEquals(listOf("001d420700"), s.change(SettingChange.Choice("moondrop_anc_strength", "comfort"))!!.map { it.hex() })
        assertEquals(listOf("001d4208"), s.takeReadBacks().map { it.hex() })
        // The button's cycle: five bytes, ENABLED, ACON, ACOFF, TP, ORDER.
        s.feed("001d4329 01 01 01 01 03".bytes())
        val cycle = s.groups.first { it.key == "noise_button" }.settings
        assertEquals(5, cycle.size)
        assertEquals("anc_transparency_off", (cycle[4] as Setting.Choice).value)
        assertEquals(listOf("001d422a0101000103"), s.change(SettingChange.Toggle("moondrop_anc_cycle_off", false))!!.map { it.hex() })
        assertEquals(listOf("001d422a0101000104"), s.change(SettingChange.Choice("moondrop_anc_cycle_order", "off_transparency_anc"))!!.map { it.hex() })
        assertNull(s.change(SettingChange.Toggle("moondrop_anc_cycle_order", true)))
    }

    @Test
    fun headTrackingIsThreeStatesTheAppsFixedThirtyDegreeAndFullAngle() {
        val s = with(0x12)
        s.feed("001d2503 02".bytes())
        val row = s.groups.flatMap { it.settings }.first { it.key == "moondrop_head_tracking" } as Setting.Choice
        assertEquals(listOf("fixed", "track_30", "full_angle"), row.options)
        assertEquals("full_angle", row.value)
        assertEquals(listOf("001d240401"), s.change(SettingChange.Choice("moondrop_head_tracking", "track_30"))!!.map { it.hex() })
        assertEquals(listOf("001d240400"), s.change(SettingChange.Choice("moondrop_head_tracking", "fixed"))!!.map { it.hex() })
    }

    @Test
    fun theShutdownStandbyAndMultipointTimersAreReadAndWritten() {
        val s = with(20, 25)
        // POWER_TIMEOUT (feature 25): read 1 and 3 answer enabled then minutes; a write carries the same two bytes.
        s.feed("001d3301 01 14".bytes())
        s.feed("001d3303 00 0f".bytes())
        s.feed("001d2903 02".bytes())
        fun choice(key: String) = s.groups.flatMap { it.settings }.first { it.key == key } as Setting.Choice
        assertEquals("min_20", choice("moondrop_power_off_timer").value)
        assertEquals("off", choice("moondrop_standby_timer").value)
        assertEquals("min_10", choice("moondrop_multipoint_timeout").value)
        assertEquals(listOf("001d3204010a"), s.change(SettingChange.Choice("moondrop_standby_timer", "min_10"))!!.map { it.hex() })
        // Off keeps the minutes the earbuds last reported.
        assertEquals(listOf("001d32020014"), s.change(SettingChange.Choice("moondrop_power_off_timer", "off"))!!.map { it.hex() })
        assertEquals(listOf("001d280403"), s.change(SettingChange.Choice("moondrop_multipoint_timeout", "min_30"))!!.map { it.hex() })
    }

    @Test
    fun theConnectedPhonesAreListedAndOneCanBeDisconnectedByItsAddress() {
        val s = with(20)
        // Command 5: how many phones, the six address bytes, the name; command 6 the second one.
        s.feed("001d2905 02 aabbccddeeff".bytes() + "Phone A".encodeToByteArray())
        s.feed("001d2906 02 112233445566".bytes() + "Phone B".encodeToByteArray())
        val rows = s.groups.first { it.key == "sources" }.settings
        assertEquals(listOf(Setting.Information("moondrop_source_1", "Phone A"), Setting.Action("moondrop_source_1_disconnect"), Setting.Information("moondrop_source_2", "Phone B"), Setting.Action("moondrop_source_2_disconnect")), rows)
        assertEquals(listOf("001d2807112233445566"), s.change(SettingChange.Press("moondrop_source_2_disconnect"))!!.map { it.hex() })
        assertEquals(listOf("001d2805", "001d2806"), s.takeReadBacks().map { it.hex() })
        // A count of zero empties the slot.
        s.feed("001d2906 00 000000000000".bytes())
        assertEquals(2, s.groups.first { it.key == "sources" }.settings.size)
    }

    @Test
    fun ancV2UsesItsOwnFeatureAndTheSameModeBytes() {
        val s = with(0x20)
        s.feed("001d4103 02".bytes())
        assertEquals(Value.Number(Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key), s.state.values[Command.ANC_MODE])
        val anc = Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key
        assertEquals(listOf("001d400404"), s.set(Command.ANC_MODE, anc)!!.map { it.hex() })
        // The V2 cycle is read for the report and no row is built from it.
        s.feed("001d4129 01 01 01 01 00".bytes())
        assertTrue(s.groups.none { it.key == "noise_button" })
    }

    @Test
    fun theAudibleFindWritesATargetAndStopsWithAnEmptyBody() {
        val s = with(0x22)
        val find = s.groups.first { it.key == "find" }.settings.map { it.key }
        assertEquals(listOf("moondrop_find_left", "moondrop_find_right", "moondrop_find_both", "moondrop_find_stop"), find)
        assertEquals(listOf("001d440100"), s.change(SettingChange.Press("moondrop_find_left"))!!.map { it.hex() })
        assertEquals(listOf("001d440102"), s.change(SettingChange.Press("moondrop_find_both"))!!.map { it.hex() })
        assertEquals(listOf("001d4402"), s.change(SettingChange.Press("moondrop_find_stop"))!!.map { it.hex() })
        assertNull(with(0x11).change(SettingChange.Press("moondrop_find_left")))
    }

    @Test
    fun touchV3HasSevenSlotsAndTouchV4FiveWithTheSameActions() {
        val v3 = with(0x1a)
        v3.feed("001d3501 11 22 33 44 55 66 77".bytes())
        v3.feed("001d3502 12 22 33 44 55 66 77".bytes())
        val left = v3.groups.first { it.key == "touch_left" }.settings
        assertEquals(listOf("single", "double", "triple", "hold1", "hold3", "double2", "triple2"), left.map { it.key.removePrefix("moondrop_touch_left_") })
        assertEquals(listOf("001d3403 12 22 33 44 55 66 70".replace(" ", "")), v3.change(SettingChange.Choice("moondrop_touch_right_triple2", "none"))!!.map { it.hex() })
        val v4 = with(0x1f)
        v4.feed("001d3f04 12 33 00 44 75".bytes())
        assertEquals(5, v4.groups.first { it.key == "touch_right" }.settings.size)
        assertEquals(listOf("001d3e0512330044 75".replace(" ", "")), v4.change(SettingChange.Choice("moondrop_touch_left_single", "play_pause"))!!.map { it.hex() })
        // Knock detection shares feature 0x1F and is a switch of its own.
        v4.feed("001d3f01 01".bytes())
        assertTrue(toggleRow(v4, "moondrop_knock").on)
    }

    @Test
    fun thePostGainLevelIsInWholeDecibelsOfTenthsAndFollowsItsSwitch() {
        val s = with(0x24)
        s.feed("001d4901 32".bytes())
        s.feed("001d4903 00".bytes())
        val level = s.groups.flatMap { it.settings }.first { it.key == "moondrop_post_gain" } as Setting.Level
        assertEquals(5, level.value)
        assertFalse(level.enabled)
        assertEquals(listOf("001d480250"), s.change(SettingChange.Level("moondrop_post_gain", 8))!!.map { it.hex() })
        assertEquals(listOf("001d480296"), s.change(SettingChange.Level("moondrop_post_gain", 99))!!.map { it.hex() })
    }

    @Test
    fun aCodecIsAChoiceTheScreenConfirms() {
        val s = with(0x10)
        s.feed("001d2102 01".bytes())
        val ldac = s.groups.flatMap { it.settings }.first { it.key == "moondrop_ldac" } as Setting.Choice
        assertEquals("on", ldac.value)
        assertEquals(listOf("001d200400"), s.change(SettingChange.Choice("moondrop_ldac", "off"))!!.map { it.hex() })
        assertTrue(s.allowed("001d2004 00".bytes()))
    }

    @Test
    fun everyCatalogueProductIsAModelAndTheSpeakerIsNot() {
        assertTrue(MoondropModels.ALL.size >= 40)
        assertEquals("Moondrop Alice", MoondropModels.fromName("moondrop alice")!!.name)
        assertNull(MoondropModels.fromName("MOONDROP MM3A"))
        // The Audio Curation table is a model's own: only the Space Travel 2 and the Golden Ages 2 have one.
        assertEquals(listOf("Moondrop Golden Ages 2", "Space Travel 2"), MoondropModels.ALL.filter { it.curation.isNotEmpty() }.map { it.name }.sorted())
        // Never sent: the firmware feature, the storage feature. The shutdown and standby timers (feature 25) are settings the app offers, so they are allowed.
        val s = MoondropSession(null)
        for (no in listOf("001d0c01", "001d3a01 00", "001d3a02 00", "001d3a03 00", "001d0c02")) assertFalse(s.allowed(no.bytes()), no)
    }

    @Test
    fun theEqualizerKeepsEachBandsFrequencyQAndFilterAndChangesOnlyTheGain() {
        val s = with(0x05)
        s.feed("001d0b00 01".bytes())
        s.feed("001d0b01 03 01 02 03".bytes())
        s.feed("001d0b02 02".bytes())
        assertFalse(s.bandEq.available)
        s.feed("001d0b04 02".bytes())
        assertEquals(listOf("001d0a050001"), s.takeOutbox().map { it.hex() })
        // Two bands with a pre-gain of 16: 100 Hz Q 1.0 filter 13 gain +1 dB, and 1000 Hz Q 0.5 filter 13 gain -1 dB.
        s.feed("001d0b05 00 01 0010 0064 1000 0d 003c 03e8 0800 0d ffc4".bytes())
        assertTrue(s.bandEq.available)
        assertEquals(listOf(100, 1000), s.bandEq.eqBandsHz)
        assertEquals(listOf("Preset 1", "Preset 2", "Preset 3"), s.bandEq.eqPresetNames)
        assertEquals("Preset 2", s.bandEq.eqReport!!.preset)
        assertEquals(listOf(1, -1), s.bandEq.eqReport!!.gains)
        // +3 dB and -2 dB: the same frequencies, Qs, filters and pre-gain, new gains (180 and -120), then the reads.
        val frames = s.bandEq.eqCustomFrames(listOf(3, -2))!!.map { it.hex() }
        assertEquals(
            listOf("001d0a06 00 01 0010 0064 1000 0d 00b4 03e8 0800 0d ff88".replace(" ", ""), "001d0a02", "001d0a050001"),
            frames,
        )
        assertNull(s.bandEq.eqCustomFrames(listOf(1)))
        // A preset: select it, then read the selection and the bands.
        assertEquals(listOf("001d0a0301", "001d0a02", "001d0a050001"), s.bandEq.eqPresetFrames("Preset 1")!!.map { it.hex() })
        assertNull(s.bandEq.eqPresetFrames("Loud"))
        // Seven bands go out in chunks of at most seven records; a selection notification and a band notification re-read the bands.
        s.feed("001d0a81 03".bytes())
        assertEquals(listOf("001d0a050001"), s.takeOutbox().map { it.hex() })
        s.feed("001d0a8200".bytes().let { "001d0a82 01 01".bytes() })
        assertEquals(listOf("001d0a050101"), s.takeOutbox().map { it.hex() })
        // A reply that is not a whole number of records is ignored.
        s.feed("001d0b05 00 01 0010 0064".bytes())
        assertEquals(listOf(100, 1000), s.bandEq.eqBandsHz)
    }

    @Test
    fun theEqualizersFrequencyAndQCanBeChosenAndUnmovedBandsAreWrittenAsReported() {
        val s = with(0x05)
        s.feed("001d0b00 01".bytes())
        s.feed("001d0b01 03 01 02 03".bytes())
        s.feed("001d0b02 02".bytes())
        s.feed("001d0b04 02".bytes())
        s.takeOutbox()
        s.feed("001d0b05 00 01 0010 0064 1000 0d 003c 03e8 0800 0d ffc4".bytes())
        // The bands the earbuds first reported are the defaults; a later read does not replace them.
        assertEquals(listOf(100, 1000), s.bandEq.eqBaseBands.map { it.hz })
        assertEquals(listOf(1.0, 0.5), s.bandEq.eqBaseBands.map { it.q })
        assertTrue(s.bandEq.eqTuning != null)
        val base = s.bandEq.eqBaseBands.map { EqBandTune(it.hz, it.q) }
        assertEquals(s.bandEq.eqCustomFrames(listOf(3, -2))!!.map { it.hex() }, s.bandEq.eqTunedFrames(listOf(3.0, -2.0), base, 0)!!.map { it.hex() })
        // Band two to 2000 Hz (07d0) and Q 2 (2000); band one, its filter and the gains stay.
        val frames = s.bandEq.eqTunedFrames(listOf(3.0, -2.0), listOf(base[0], EqBandTune(2000, 2.0)), 0)!!.map { it.hex() }
        assertEquals("001d0a06 00 01 0010 0064 1000 0d 00b4 07d0 2000 0d ff88".replace(" ", ""), frames[0])
        assertEquals(listOf(100, 1000), s.bandEq.eqBandsHz)
    }

    @Test
    fun moreThanSevenBandsAreWrittenInChunks() {
        val s = with(0x05)
        s.feed("001d0b00 01".bytes())
        val record = "0064 1000 0d 0000"
        s.feed(("001d0b05 00 08" + " " + record.repeat(9).replace(" ", "")).bytes().let { ("001d0b05 00 08 " + (record.replace(" ", "")).repeat(9)).bytes() })
        assertEquals(9, s.bandEq.eqBandsHz.size)
        val frames = s.bandEq.eqCustomFrames(List(9) { 0 })!!
        assertEquals(listOf(0, 7), listOf(frames[0][4].toInt(), frames[1][4].toInt()))
        assertEquals(6, frames[0][5].toInt())
        assertEquals(8, frames[1][5].toInt())
    }

    @Test
    fun theAirohaProductSendsTheCoefficientContainerThenTheBandsForItsScreen() {
        val garden = MoondropModels.fromName("MOONDROP The Garden")!!
        assertEquals("airoha", garden.eqBackend)
        val s = with(0x05, product = garden)
        s.feed("001d0b00 01".bytes())
        s.feed("001d0b05 00 00 0000 03e8 1000 0d 0000".bytes())
        val frames = s.bandEq.eqCustomFrames(listOf(3))!!
        assertEquals("001d0a082ce4", frames.first().hex())
        val chunks = frames.drop(1).takeWhile { it.hex().startsWith("001d0a06") }
        assertTrue(chunks.isNotEmpty() && chunks.all { it.size == 4 + 64 })
        assertEquals(chunks.indices.toList(), chunks.map { it[4].toInt() })
        // The element of 48 kHz inside the container is the documented one-band vector: id 2, 13 words.
        val container = chunks.flatMap { it.drop(5) }
        assertTrue(container.joinToString("") { "%02x".format(it) }.contains("0200" + "0d00" + "0100" + "906b00220" + "89d"))
        assertEquals("001d0a07 0000 0000 03e8 1000 0d 00b4".replace(" ", ""), frames[1 + chunks.size].hex())
        assertEquals(listOf("001d0a02", "001d0a050000"), frames.drop(2 + chunks.size).map { it.hex() })
        // The Garden's other commands are allowed: prepare and the bands' data.
        assertTrue(s.allowed("001d0a08 2ce4".bytes()))
        assertTrue(s.allowed("001d0a07 0000".bytes()))
    }

    @Test
    fun theWhiteNoiseOnTheEarbudsHasItsSwitchSoundsVolumeAndTimer() {
        val s = with(0x1d)
        assertTrue(s.groups.isEmpty())
        s.feed("001d3b32 ff 00 0000 01".bytes())
        s.feed("001d3b39 32".bytes())
        s.feed("001d3b43 1e".bytes())
        val rows = s.groups.first { it.key == "sleep_sounds" }.settings
        assertEquals(listOf("moondrop_sleep_playing", "moondrop_sleep_volume", "moondrop_sleep_minutes", "moondrop_sleep_previous", "moondrop_sleep_next", "moondrop_sleep_stop"), rows.map { it.key })
        assertTrue((rows[0] as Setting.Toggle).on)
        assertEquals(50, (rows[1] as Setting.Level).value)
        assertEquals(30, (rows[2] as Setting.Level).value)
        assertEquals(listOf("001d3a3700"), s.change(SettingChange.Toggle("moondrop_sleep_playing", false))!!.map { it.hex() })
        assertEquals(listOf("001d3a32"), s.takeReadBacks().map { it.hex() })
        assertEquals(listOf("001d3a33"), s.change(SettingChange.Press("moondrop_sleep_next"))!!.map { it.hex() })
        assertEquals(listOf("001d3a34"), s.change(SettingChange.Press("moondrop_sleep_previous"))!!.map { it.hex() })
        assertEquals(listOf("001d3a31"), s.change(SettingChange.Press("moondrop_sleep_stop"))!!.map { it.hex() })
        assertEquals(listOf("001d3a3846"), s.change(SettingChange.Level("moondrop_sleep_volume", 70))!!.map { it.hex() })
        assertEquals(listOf("001d3a4219"), s.change(SettingChange.Level("moondrop_sleep_minutes", 25))!!.map { it.hex() })
        // The switch's reply carries the switch and the play state; a status with a name puts the state after the name and position.
        s.feed("001d3b37 01 01".bytes())
        assertTrue((s.groups.first { it.key == "sleep_sounds" }.settings[0] as Setting.Toggle).on)
        s.feed("001d3b32 00 02 4142 0000 02".bytes())
        assertFalse((s.groups.first { it.key == "sleep_sounds" }.settings[0] as Setting.Toggle).on)
        // Never sent: delete and format (the upload's commands are sent only by an upload).
        for (no in listOf("001d3a20 00", "001d3a21")) assertFalse(s.allowed(no.bytes()), no)
    }

    @Test
    fun theLegacyTouchHasOneByteForEachActionWithTheEarAndTheGesture() {
        val s = with(0x01)
        // A leading byte, then eleven bytes: play or pause on the left single click (0x11), next on the right double (0x22), the rest unassigned (0).
        s.feed("001d0301 01 11 00 22 00 00 00 00 00 00 00 00".bytes())
        s.feed("001d0302 01 11 00 22 00 00 00 00 00 00 00 00".bytes())
        assertEquals(listOf("001d0201", "001d0202"), s.start().let { listOf("001d0201", "001d0202") })
        val rows = s.groups.first { it.key == "legacy_touch" }.settings.map { it as Setting.Choice }
        assertEquals(11, rows.size)
        assertEquals("moondrop_legacy_pause_play", rows[0].key)
        assertEquals("left_single", rows[0].value)
        assertEquals("none", rows[1].value)
        assertEquals("right_double", rows[2].value)
        assertEquals(16, rows[0].options.size, "the fifteen ear and gesture pairs and nothing")
        assertEquals("none", rows[0].options.first())
        // Giving the volume-up action the left earbud's long press of three seconds (0x15) keeps the leading byte and the other slots.
        assertEquals(listOf("001d0603 01 11 00 22 15 00 00 00 00 00 00 00".replace(" ", "").let { "001d0203" + "011100221500000000000000" }), s.change(SettingChange.Choice("moondrop_legacy_volume_up", "left_hold3"))!!.map { it.hex() })
        assertEquals(listOf("001d0202"), s.takeReadBacks().map { it.hex() })
        // Both earbuds is 0x30; an assignment that is not an ear and a gesture is refused.
        assertEquals(listOf("001d0203011100223500000000000000"), s.change(SettingChange.Choice("moondrop_legacy_volume_up", "both_hold3"))!!.map { it.hex() })
        assertNull(s.change(SettingChange.Choice("moondrop_legacy_volume_up", "left_dance")))
        assertNull(s.change(SettingChange.Choice("moondrop_legacy_dance", "left_single")))
        // The restore button shows once the current set differs from the default and sends the default.
        assertTrue(s.groups.any { it.key == "touch_default" })
        assertEquals(listOf("001d0203011100220000000000000000"), s.change(SettingChange.Press("moondrop_touch_default"))!!.map { it.hex() })
        assertFalse(s.groups.any { it.key == "touch_default" })
        // Nothing is the byte 0 (the app's own "nothing", issue #104): the first action loses its left single click.
        assertEquals(listOf("001d0203010000220000000000000000"), s.change(SettingChange.Choice("moondrop_legacy_pause_play", "none"))!!.map { it.hex() })
        assertEquals("none", (s.groups.first { it.key == "legacy_touch" }.settings.first() as Setting.Choice).value)
        // A product with Touch V2 does not get the legacy rows.
        val v2 = with(0x01, 0x16)
        v2.feed("001d2d02 12 33 00 44 75".bytes())
        v2.feed("001d0302 01 11 00 22 00 00 00 00 00 00 00 00".bytes())
        assertTrue(v2.groups.none { it.key == "legacy_touch" })
    }

    @Test
    fun theSpaceTravel2HasNoVolumeActionsInItsLegacyTouch() {
        // Issue #104: its owner finds no volume control in Moondrop's app and PairFree's two volume actions did nothing.
        val s = MoondropSession(model)
        s.feed("000a8300 00 03 03 00".bytes())
        s.takeOutbox()
        s.feed("001d0101 00 0101".bytes())
        s.takeOutbox()
        s.feed("001d0301 01 11 00 22 00 00 00 00 00 00 00 00".bytes())
        s.feed("001d0302 01 11 00 22 00 00 00 00 00 00 00 00".bytes())
        val keys = s.groups.first { it.key == "legacy_touch" }.settings.map { it.key }
        assertEquals(9, keys.size)
        assertTrue(keys.none { it.endsWith("volume_up") || it.endsWith("volume_down") })
        assertNull(s.change(SettingChange.Choice("moondrop_legacy_volume_up", "left_single")))
        // Another product keeps all eleven.
        val pill = MoondropSession(MoondropModels.ALL.first { it.name == "MOONDROP PILL" })
        pill.feed("000a8300 00 03 03 00".bytes())
        pill.takeOutbox()
        pill.feed("001d0101 00 0101".bytes())
        pill.takeOutbox()
        pill.feed("001d0301 01 11 00 22 00 00 00 00 00 00 00 00".bytes())
        pill.feed("001d0302 01 11 00 22 00 00 00 00 00 00 00 00".bytes())
        assertEquals(11, pill.groups.first { it.key == "legacy_touch" }.settings.size)
    }

    @Test
    fun theSoundTabOpensWhenTheEqualizerRepliesArrive() {
        // The Pill's report (issue #108, data/moondrop/reports/PILL_1.6.0.txt): present, six presets, five bands with a pre-gain. The session's eq key stayed null, so the Sound tab never opened.
        val s = MoondropSession(MoondropModels.ALL.first { it.name == "MOONDROP PILL" })
        s.feed("000a8300 00 03 03 00".bytes())
        s.takeOutbox()
        s.feed("001d0101 00 0501".bytes())
        s.takeOutbox()
        assertNull(s.eq)
        s.feed("001d0b00 01".bytes())
        s.feed("001d0b01 06 00 01 02 03 04 3f".bytes())
        s.feed("001d0b02 3f".bytes())
        s.feed("001d0b04 05".bytes())
        assertNull(s.eq, "no bands yet")
        s.takeOutbox()
        s.feed("001d0b05 0004ff46002d6b330000b405dc8b3300ffbe1bbc30000000b41d700b4f0000001f400b4f000000".bytes())
        assertTrue(s.bandEq.available)
        assertEquals(listOf(45, 220, 1000, 3000, 8000).size, s.bandEq.eqBandsHz.size)
        assertEquals(s.bandEq.eqBandsHz to s.bandEq.eqPresetNames, s.eq)
        assertEquals("Preset 63", s.bandEq.eqReport!!.preset)
    }

    @Test
    fun thePromptToneIsEnabledVolumeAndIndexKeepingTheIndex() {
        val s = with(0x0e)
        // The older reply of two bytes is not the version-two config.
        s.feed("001d1d01 01 02".bytes())
        assertTrue(s.groups.isEmpty())
        s.feed("001d1d01 01 32 03".bytes())
        val rows = s.groups.first { it.key == "other" }.settings
        assertTrue((rows[0] as Setting.Toggle).on)
        assertEquals(50, (rows[1] as Setting.Level).value)
        assertEquals(listOf("001c1c0200 32 03".replace("001c1c", "001d1c").replace(" ", "")), s.change(SettingChange.Toggle("moondrop_prompt_tone", false))!!.map { it.hex() })
        assertEquals(listOf("001d1c02003c03"), s.change(SettingChange.Level("moondrop_prompt_volume", 60))!!.map { it.hex() })
        assertEquals(listOf("001d1c01"), s.takeReadBacks().map { it.hex() })
    }

    private fun upload(): MoondropSession {
        val s = with(0x1d)
        s.feed("001d3b32 ff 00 0000 01".bytes())
        s.feed(("001d3b10 00 02 0000 04 " + "7261696e" + " 0100 05 " + "6f6365616e").bytes())
        s.feed(("001d3b10 01 01 0200 04 " + "77696e64").bytes())
        return s
    }

    private fun pick(name: String, size: Int): String = PickedFiles.hold(name, ByteArray(size) { it.toByte() })

    @Test
    fun anMp3IsUploadedToTheEarbudsInChunksWithItsCrcAndTheListsAreReadAgain() {
        val s = upload()
        assertTrue((s.groups.first { it.key == "sleep_sounds" }.settings.first { it.key == "moondrop_upload" } as Setting.Pick).enabled)
        // The lowest file index no list names (0, 1 and 2 are taken), the size, the name; then the earbuds' session (9) and chunk size (32).
        val start = s.change(SettingChange.Choice("moondrop_upload", pick("/music/My Rain.mp3", 100)))!!.map { it.hex() }
        assertEquals(listOf("001d3a01" + "0300" + "64000000" + "0b" + "4d7920526169" + "6e2e6d7033"), start)
        assertEquals("uploading", s.uploadStatus)
        s.feed("001d3b01 00 00 0900 2000 00 00 00 00 00".bytes())
        val data = ByteArray(100) { it.toByte() }
        fun chunk(seq: Int, offset: Int, length: Int) =
            "001d3a02" + "0300" + "0900" + "%02x00".format(seq) + "%02x000000".format(offset) + "%02x00".format(length) + data.copyOfRange(offset, offset + length).hex()
        assertEquals(listOf(chunk(0, 0, 32)), s.takeOutbox().map { it.hex() })
        s.feed("001d3b02 00".bytes())
        assertEquals(listOf(chunk(1, 32, 32)), s.takeOutbox().map { it.hex() })
        s.feed("001d3b02 00".bytes())
        assertEquals(listOf(chunk(2, 64, 32)), s.takeOutbox().map { it.hex() })
        s.feed("001d3b02 00".bytes())
        assertEquals(listOf(chunk(3, 96, 4)), s.takeOutbox().map { it.hex() })
        // The last chunk is answered: END with the file's CRC-32.
        s.feed("001d3b02 00".bytes())
        val crc = MoondropUpload.crc32(data)
        val end = s.takeOutbox().map { it.hex() }
        assertEquals(listOf("001d3a03" + "0300" + "0900" + "%02x%02x%02x%02x".format(crc and 0xFF, (crc shr 8) and 0xFF, (crc shr 16) and 0xFF, (crc shr 24) and 0xFF)), end)
        assertFalse((s.groups.first { it.key == "sleep_sounds" }.settings.first { it.key == "moondrop_upload" } as Setting.Pick).enabled)
        s.feed("001d3b03 00".bytes())
        assertEquals("done", s.uploadStatus)
        assertEquals(listOf("001d3a1000", "001d3a1001"), s.takeOutbox().map { it.hex() })
    }

    @Test
    fun aListedSoundCanBeWrittenOverWithAnMp3ThroughItsOwnIndex() {
        val s = upload()
        val rows = s.groups.first { it.key == "sleep_sounds" }.settings
        // The chosen sound is named as the earbuds list it, so the user sees what goes; no replacing before one is chosen.
        assertEquals(listOf("rain", "ocean", "wind"), (rows.first { it.key == "moondrop_replace_target" } as Setting.Choice).options)
        assertTrue(rows.none { it.key == "moondrop_replace_upload" })
        assertNull(s.change(SettingChange.Choice("moondrop_replace_target", "nothing")))
        assertEquals(emptyList<ByteArray>(), s.change(SettingChange.Choice("moondrop_replace_target", "ocean")))
        val after = s.groups.first { it.key == "sleep_sounds" }.settings
        assertEquals("ocean", (after.first { it.key == "moondrop_replace_target" } as Setting.Choice).value)
        assertTrue((after.first { it.key == "moondrop_replace_upload" } as Setting.Pick).enabled)
        // START carries the index of "ocean" (1), not a free one (3), and the new file's name.
        val start = s.change(SettingChange.Choice("moondrop_replace_upload", pick("ocean.mp3", 10)))!!.map { it.hex() }
        assertEquals(listOf("001d3a01" + "0100" + "0a000000" + "09" + "6f6365616e2e6d7033"), start)
        // Another listed sound's name is still refused.
        val t = upload()
        t.change(SettingChange.Choice("moondrop_replace_target", "ocean"))
        assertEquals(emptyList<ByteArray>(), t.change(SettingChange.Choice("moondrop_replace_upload", pick("rain", 10))))
    }

    @Test
    fun theCrcIsTheStandardOne() {
        assertEquals(0xCBF43926L, MoondropUpload.crc32("123456789".encodeToByteArray()))
    }

    @Test
    fun anUploadWaitsForTheListsAndTakesOnlyMp3sThatAreNotThereYet() {
        val early = with(0x1d)
        early.feed("001d3b32 ff 00 0000 01".bytes())
        assertEquals(emptyList<ByteArray>(), early.change(SettingChange.Choice("moondrop_upload", pick("a.mp3", 10))))
        assertEquals("not_ready", early.uploadStatus)
        val s = upload()
        assertEquals(emptyList<ByteArray>(), s.change(SettingChange.Choice("moondrop_upload", pick("a.wav", 10))))
        assertEquals("failed", s.uploadStatus)
        assertEquals(emptyList<ByteArray>(), s.change(SettingChange.Choice("moondrop_upload", pick("rain", 10))))
        assertEquals(emptyList<ByteArray>(), s.change(SettingChange.Choice("moondrop_upload", pick("rain.mp3", 0))))
        assertEquals(emptyList<ByteArray>(), s.change(SettingChange.Choice("moondrop_upload", pick("x".repeat(240) + ".mp3", 10))))
        assertEquals("name_too_long", s.uploadStatus)
        // A name the earbuds hold is not sent over it: their list names "rain" and "ocean" without an extension, so a same-named .mp3 is a new file; a token is taken once.
        assertNull(s.change(SettingChange.Choice("moondrop_upload", "file:99")))
    }

    @Test
    fun anErrorAnswerEndsTheUploadWithTheAppsOwnReasonAndAbortsIt() {
        val s = upload()
        s.change(SettingChange.Choice("moondrop_upload", pick("a.mp3", 10)))
        // An error packet (type 3) of the feature, its first byte the app's status: 130 is a full storage.
        s.feed("001d3b81 82".bytes())
        assertEquals("storage_full", s.uploadStatus)
        assertEquals(listOf("001d3a05" + "0300" + "0000"), s.takeOutbox().map { it.hex() })
        // A chunk that is never answered goes again twice more, then the transfer is aborted.
        val t = upload()
        val first = t.change(SettingChange.Choice("moondrop_upload", pick("b.mp3", 10)))!!.single()
        assertFalse(t.unanswered(first))
        assertEquals(listOf(first.hex()), t.takeOutbox().map { it.hex() })
        assertFalse(t.unanswered(first))
        assertEquals(listOf(first.hex()), t.takeOutbox().map { it.hex() })
        t.unanswered(first)
        assertEquals("failed", t.uploadStatus)
        assertEquals(listOf("001d3a05" + "0300" + "0000"), t.takeOutbox().map { it.hex() })
    }

    @Test
    fun theWhiteNoiseListAndTheNowPlayingNameAreShown() {
        val s = with(0x1d)
        assertTrue(s.start().isEmpty().not())
        s.feed("001d3b32 ff 00 0000 01".bytes())
        s.feed(("001d3b10 00 02 0000 04 " + "7261696e" + " 0100 05 " + "6f6365616e").bytes())
        s.feed(("001d3b10 04 " + "77696e64").bytes())
        // A name playing: area, name length, name, position, state.
        s.feed(("001d3b32 01 04 " + "7261696e" + " 0000 01").bytes())
        val rows = s.groups.first { it.key == "sleep_sounds" }.settings
        val sounds = rows.first { it.key == "moondrop_sleep_list" } as Setting.Choice
        assertEquals(listOf("rain", "ocean", "wind"), sounds.options)
        assertEquals("rain", sounds.value)
        // Playing a sound by name is the app's PLAY_FILE (feature 1d, command 30): the area it is in, the name's length, the name and the library's mode 1;
        // the area is the header's where the reply has one, else the area that list was asked for (the second list was asked with area 1).
        assertEquals(listOf("001d3a30 01 04 77696e64 01".replace(" ", "")), s.change(SettingChange.Choice("moondrop_sleep_list", "wind"))!!.map { it.hex() })
        assertEquals(listOf("001d3a30 00 05 6f6365616e 01".replace(" ", "")), s.change(SettingChange.Choice("moondrop_sleep_list", "ocean"))!!.map { it.hex() })
        assertEquals(listOf("001d3a32"), s.takeReadBacks().map { it.hex() })
        assertNull(s.change(SettingChange.Choice("moondrop_sleep_list", "unknown")))
        assertEquals("rain", (rows.first { it.key == "moondrop_sleep_now" } as Setting.Information).value)
        // The two lists are asked for with area 0 and area 1; nothing else of the feature's file commands goes out.
        val asked = MoondropSession(MoondropModels.ALL.first()).let { f ->
            f.feed("000a8300 00 03 03 00".bytes()); f.takeOutbox()
            f.feed("001d0101 00 1d 01".bytes())
            f.takeOutbox().map { it.hex() }
        }
        assertTrue("001d3a1000" in asked && "001d3a1001" in asked, asked.toString())
    }
}
