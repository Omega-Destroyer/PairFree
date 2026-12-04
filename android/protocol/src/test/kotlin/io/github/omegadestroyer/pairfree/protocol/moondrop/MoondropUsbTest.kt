package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Value
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
private fun String.bytes() = replace(" ", "").let { s -> ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }

/**
 * The USB protocols of Moondrop's DACs and wired products (docs/moondrop/PROTOCOL.md sections 6 and 10), against reports built by hand from the app's layouts.
 * None is a capture from a product.
 */
class MoondropUsbTest {
    private fun spv() = MoondropSpvSession(MoondropModels.fromName("MOONDROP Marigold"))

    private fun toggle(s: MoondropSpvSession, key: String) = s.groups.flatMap { it.settings }.first { it.key == key } as Setting.Toggle

    @Test
    fun theProductsOfTheUsbCatalogueAreModelsWithTheirChips() {
        assertEquals("spv", MoondropModels.fromName("MOONDROP Marigold")!!.chip)
        assertEquals("jiu", MoondropModels.fromName("MOONDROP JIU")!!.chip)
        assertEquals("comture", MoondropModels.fromName("MOONDROP DAWN PRO")!!.chip)
        assertTrue(MoondropModels.fromName("MOONRIVER 3")!!.usb)
        assertTrue(MoondropModels.ALL.count { it.usb } >= 30)
    }

    @Test
    fun theSessionAsksForTheBatteryTheFirmwareAndEveryControlItHas() {
        val s = spv()
        val start = s.start().map { it.hex() }
        assertEquals("4b802700", start[0])
        assertEquals("4b800c00", start[1])
        assertTrue("4b802800" in start && "4b803700" in start && "4b803300" in start && "4b802a00" in start)
        assertTrue(start.all { s.allowed(it.bytes()) })
    }

    @Test
    fun theBatteryComesAsTwoPercentagesOrAsPairs() {
        val s = spv()
        s.feed("4b 80 27 08 32 00 00 00 28 00 00 00".bytes())
        assertEquals(50, s.state.batteryLeft)
        assertEquals(40, s.state.batteryRight)
        val pairs = spv()
        pairs.feed("4b 80 27 06 01 5a 01 50 00 00".bytes())
        assertEquals(90, pairs.state.batteryLeft)
        assertEquals(80, pairs.state.batteryRight)
        s.feed("4b 80 0c 05 76 31 2e 30 32".bytes())
        assertEquals(Value.Text("v1.02"), s.state.values[Command.FIRMWARE_VERSION])
    }

    @Test
    fun aSwitchIsReadAndWrittenWithTheSameCommand() {
        val s = spv()
        s.feed("4b 80 28 01 01".bytes())
        assertTrue(toggle(s, "moondrop_led").on)
        assertEquals(listOf("4b01280100"), s.change(SettingChange.Toggle("moondrop_led", false))!!.map { it.hex() })
        assertEquals(listOf("4b802800"), s.takeReadBacks().map { it.hex() })
        assertFalse(toggle(s, "moondrop_led").on)
        // A leading FF placeholder is skipped, and a report with its id at offset 1 or zero padded to 64 bytes is the same report.
        s.feed("4b 80 30 02 ff 01".bytes())
        assertTrue(toggle(s, "moondrop_lr_reverse").on)
        s.feed("00 4b 80 29 01 01".bytes())
        assertTrue(toggle(s, "moondrop_in_ear").on)
        s.feed(("4b 80 39 01 01" + "00".repeat(59)).bytes())
        assertTrue(toggle(s, "moondrop_auto_sleep").on)
        assertNull(s.change(SettingChange.Toggle("moondrop_dac_led", true)))
    }

    @Test
    fun thePostGainIsInWholeDecibelsOfTenthsAndNeedsItsSwitch() {
        val s = spv()
        s.feed("4b 80 37 01 32".bytes())
        s.feed("4b 80 38 01 00".bytes())
        val level = s.groups.flatMap { it.settings }.first { it.key == "moondrop_post_gain" } as Setting.Level
        assertEquals(5, level.value)
        assertFalse(level.enabled)
        assertEquals(listOf("4b01370150"), s.change(SettingChange.Level("moondrop_post_gain", 8))!!.map { it.hex() })
    }

    @Test
    fun ancV3SpatialAudioAndThePromptTonesKeepTheBytesTheyDoNotChange() {
        val s = spv()
        s.feed("4b 80 33 02 ff 04".bytes())
        assertEquals(Value.Number(Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key), s.state.values[Command.ANC_MODE])
        val off = Command.ANC_MODE.labels.entries.first { it.value == "off" }.key
        assertEquals(listOf("4b01330100"), s.set(Command.ANC_MODE, off)!!.map { it.hex() })
        s.feed("4b 80 35 05 01 01 01 01 03".bytes())
        assertEquals(listOf("4b0135050101000103"), s.change(SettingChange.Toggle("moondrop_anc_cycle_off", false))!!.map { it.hex() })
        s.feed("4b 80 2a 02 01 02".bytes())
        assertTrue(toggle(s, "moondrop_spatial_audio").on)
        assertEquals(listOf("4b012a020002"), s.change(SettingChange.Toggle("moondrop_spatial_audio", false))!!.map { it.hex() })
        s.feed("4b 80 2b 03 01 32 07".bytes())
        assertEquals(listOf("4b012b0301 3c 07".replace(" ", "")), s.change(SettingChange.Level("moondrop_prompt_volume", 60))!!.map { it.hex() })
        assertEquals(listOf("4b012b0300 3c 07".replace(" ", "")), s.change(SettingChange.Toggle("moondrop_prompt_tone", false))!!.map { it.hex() })
    }

    @Test
    fun theResetsThePowerCommandsAndTheUpdateModeAreNeverSent() {
        val s = spv()
        for (no in listOf("4b0105 00", "4b0117 00", "4b012f 00", "4b012e 04 00 00 00 00", "4b0136 00", "4b01ff 00", "4b8005 00", "4b0160 00", "4b0109 0400", "4c802700", "4b802700 00")) assertFalse(s.allowed(no.bytes()), no)
        assertTrue(s.allowed("4b0128 0101".bytes()))
        // The equalizer's own persistence is the one write of the old list that is sent.
        assertTrue(s.allowed("4b010100".bytes()))
    }

    private fun jiu(): MoondropJiuSession {
        val s = MoondropJiuSession(MoondropModels.fromName("MOONDROP JIU"))
        // Gain -1.0 dB at 100 Hz, Q 1.0 on every band, the frequencies 100 * (band + 1).
        for (band in 0 until 5) {
            val hz = 100 * (band + 1)
            s.feed(("4b %02x 00 00 00 52 00 f6 ff %02x %02x 00".format(0x26 + 2 * band, hz and 0xFF, hz shr 8)).bytes())
            s.feed(("4b %02x 00 00 00 52 00 e8 03 00 00 00".format(0x27 + 2 * band)).bytes())
        }
        return s
    }

    @Test
    fun theJiuProductReadsTenRegistersAndWritesTheGainsThenSaves() {
        val s = MoondropJiuSession(MoondropModels.fromName("MOONDROP JIU"))
        val start = s.start().map { it.hex() }
        assertEquals(10, start.size)
        assertEquals("4b26000000520000000000", start[0])
        assertTrue(start.all { s.allowed(it.bytes()) })
        assertFalse(s.bandEq.available)
        assertNull(s.bandEq.eqCustomFrames(listOf(0, 0, 0, 0, 0)))
        val full = jiu()
        assertTrue(full.bandEq.available)
        assertEquals(listOf(100, 200, 300, 400, 500), full.bandEq.eqBandsHz)
        assertEquals(listOf(-1, -1, -1, -1, -1), full.bandEq.eqReport!!.gains)
        val frames = full.bandEq.eqCustomFrames(listOf(2, -3, 0, 12, -12))!!.map { it.hex() }
        assertEquals(6, frames.size)
        assertEquals("4b26000000570014006400", frames[0])
        assertEquals("4b280000005700e2ffc800", frames[1])
        assertEquals("4b2c000000570078009001", frames[3])
        assertEquals("4b2e0000005700 88ff f401".replace(" ", ""), frames[4])
        assertEquals("4b00000000530000000000", frames[5])
        for (f in frames) assertTrue(full.allowed(f.bytes()), f)
        // Nothing else goes out: a register outside the five bands, a write with another opcode, a short frame.
        for (no in listOf("4b3600000057000000 0000 00", "4b26000000 5800 00000000", "4b260000", "4c2600000052 0000000000")) assertFalse(full.allowed(no.replace(" ", "").bytes()), no)
        assertNotNull(full.bandEq.eqReport)
    }

    @Test
    fun theSpvTouchPageHasFivePackedBytesAndKeepsTheOtherEarbudsNibble() {
        val s = spv()
        assertTrue(s.start().any { it.hex() == "4b8024010 2".replace(" ", "") })
        // The answer may start with the selector.
        s.feed("4b 80 24 06 02 12 33 00 44 75".bytes())
        val left = s.groups.first { it.key == "touch_left" }.settings.map { it as Setting.Choice }
        assertEquals("play_pause", left[0].value)
        assertEquals("previous", (s.groups.first { it.key == "touch_right" }.settings[0] as Setting.Choice).value)
        assertEquals(listOf("4b01240512 43 00 44 75".replace(" ", "")), s.change(SettingChange.Choice("moondrop_touch_left_double", "volume_up"))!!.map { it.hex() })
        assertEquals(listOf("4b80240102"), s.takeReadBacks().map { it.hex() })
        assertTrue(s.allowed("4b8024 01 02".bytes()))
        assertFalse(s.allowed("4b8024 01 07".bytes()))
    }

    private fun band(index: Int, hz: Int, q256: Int, gain256: Int, filter: Int): ByteArray {
        val r = ByteArray(37)
        r[0] = 0x4b; r[1] = 0x80.toByte(); r[2] = 9; r[3] = 33; r[5] = index.toByte(); r[36] = 7
        r[28] = hz.toByte(); r[29] = (hz shr 8).toByte(); r[30] = q256.toByte(); r[31] = (q256 shr 8).toByte()
        r[32] = gain256.toByte(); r[33] = (gain256 shr 8).toByte(); r[34] = filter.toByte()
        return r
    }

    @Test
    fun theSpvEqualizerKeepsEachBandsFrequencyQAndFilterAndWritesTheFullForm() {
        val s = spv()
        val reads = s.start().map { it.hex() }.filter { it.startsWith("4b800902") }
        assertEquals(List(8) { "4b80090200%02x".format(it) }, reads)
        assertFalse(s.bandEq.available)
        for (i in 0 until 8) s.feed(band(i, 100 * (i + 1), 256, if (i == 0) 768 else 0, if (i == 0) 1 else 2))
        assertTrue(s.bandEq.available)
        assertEquals(listOf(100, 200, 300, 400, 500, 600, 700, 800), s.bandEq.eqBandsHz)
        assertEquals(3, s.bandEq.eqReport!!.gains!![0])
        val frames = s.bandEq.eqCustomFrames(listOf(2, 0, 0, 0, 0, 0, 0, -3))!!
        assertEquals(10, frames.size)
        val first = frames[0]
        assertEquals(37, first.size)
        assertEquals("4b010921", first.copyOfRange(0, 4).hex())
        assertEquals(1, first[34].toInt())
        assertEquals(7, first[36].toInt())
        // The frequency, Q (Q8.8) and gain (+2 dB is 512) at 28, 30 and 32, and the coefficients of that low shelf at 8.
        assertEquals("6400" + "0001" + "0002", first.copyOfRange(28, 34).hex())
        assertEquals(MoondropSpvIir.bytes(100.0, 1.0, 2.0, 1).hex(), first.copyOfRange(8, 28).hex())
        assertEquals("4b010a04" + "0000" + "ffff", frames[8].hex())
        assertEquals("4b010100", frames[9].hex())
        // The last band's gain of -3 dB is Q8.8 0xFD00; the earbuds' band stays a peaking filter.
        assertEquals("2003" + "0001" + "00fd", frames[7].copyOfRange(28, 34).hex())
        for (f in frames) assertTrue(s.allowed(f), f.hex())
        assertNull(s.bandEq.eqCustomFrames(listOf(1)))
        // A reply that is not a plausible band is ignored.
        val bad = spv()
        bad.feed(band(0, 5, 256, 0, 2))
        assertFalse(bad.bandEq.available)
    }
}
