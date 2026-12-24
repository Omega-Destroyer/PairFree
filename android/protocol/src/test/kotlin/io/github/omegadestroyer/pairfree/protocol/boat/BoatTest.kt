package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoatTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun model(name: String) = BoatModels.fromName(name)!!

    /** A WuQi answer with [payload] for the group and command. */
    private fun wuqiAnswer(group: Int, command: Int, vararg payload: Int): ByteArray {
        val out = BoatWuqiFrame.of(group, command, *payload)
        out[0] = 0x09
        out[1] = 0xFF.toByte()
        out[4] = 1
        out[out.size - 1] = BoatWuqiFrame.sum(out, out.size - 1).toByte()
        return out
    }

    @Test
    fun wuqiFramesAreTheAppsOwnBytes() {
        assertArrayEquals(hex("08EE00000001050A0006"), BoatWuqiFrame.of(1, 5))
        assertArrayEquals(hex("08EE00000002040B000108"), BoatWuqiFrame.of(2, 4, 1))
        assertArrayEquals(hex("08EE00000002060B00010A"), BoatWuqiFrame.of(2, 6, 1))
        assertArrayEquals(hex("08EE000000010C0A000D"), BoatWuqiFrame.of(1, 0x0C))
    }

    @Test
    fun wuqiReadsShowRowsAndEveryMessageIsAllowed() {
        val t = BoatWuqiTalk(model("Nirvana Iris"))
        for (m in t.start()) assertTrue(t.allowed(m), t.describe(m))
        t.feed(wuqiAnswer(1, 0x05, 80, 70, 60))
        t.feed(wuqiAnswer(1, 0x0C, 1))
        t.feed(wuqiAnswer(1, 0x09, 1))
        assertEquals(70, t.state.battery(Command.BATTERY_RIGHT)?.percent)
        val off = t.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "off" }.key)!!
        for (m in off + t.takeReadBacks()) assertTrue(t.allowed(m))
        val inEar = t.change(SettingChange.Toggle(BoatRowsKeys.IN_EAR, false))!!
        assertArrayEquals(BoatWuqiFrame.of(2, 4, 0), inEar.single())
        // the factory reset is never let through
        assertFalse(t.allowed(BoatWuqiFrame.of(5, 1)))
    }

    @Test
    fun wuqiEqualizerWritesTheGainsPlus120() {
        val t = BoatWuqiTalk(model("Rockerz Trinity Grande"))
        t.feed(wuqiAnswer(1, 0x08, 120, 120, 120, 120, 120, 120, 120, 120))
        assertEquals("Default", t.eqReport?.preset)
        val frames = t.eqCustomFrames(listOf(1, -1, 0, 0, 0, 0, 0, 5))!!
        val frame = frames.single()
        assertTrue(t.allowed(frame))
        assertArrayEquals(intArrayOf(6, 3, 121, 119, 120, 120, 120, 120, 120, 125), IntArray(10) { frame[9 + it].toInt() and 0xFF })
    }

    @Test
    fun besFramesAndAnswers() {
        assertArrayEquals(hex("086301001 1".replace(" ", "")), BoatBesFrame.of(0x11))
        assertArrayEquals(hex("0863030012" + "0202"), BoatBesFrame.of(0x12, 2, 2))
        val parsed = BoatBesFrame.parse(hex("00000000" + "08630500" + "000004" + "0150" + "000000"))!!
        assertEquals(4, parsed.first)
        assertArrayEquals(hex("0150"), parsed.second)
        val t = BoatBesTalk(model("Airdopes 800"))
        for (m in t.start()) assertTrue(t.allowed(m))
        // nothing but the handshake goes out before the key is agreed, and the factory reset never does
        assertFalse(t.allowed(BoatBesFrame.of(0x04, 1)))
        assertFalse(t.allowed(BoatBesFrame.of(0x02)))
    }

    @Test
    fun bluetrumInformationMakesRows() {
        val t = BoatBluetrumTalk(model("Airdopes Plus 421 ANC"))
        for (m in t.start()) assertTrue(t.allowed(m), t.describe(m))
        val info = hex("01035A5046" + "02040100020 3".replace(" ", "") + "080101" + "0C0101" + "0503010109")
        t.feed(byteArrayOf(0, 0x27, 2, 0, info.size.toByte()) + info)
        assertEquals(90, t.state.battery(Command.BATTERY_LEFT)?.percent)
        val game = t.change(SettingChange.Toggle(BoatRowsKeys.GAME, false))!!
        assertTrue(t.allowed(game.single()))
        val button = t.change(SettingChange.Choice(BoatRowsKeys.key("left", "single"), "next"))!!
        assertTrue(t.allowed(button.single()))
        assertFalse(t.allowed(BoatBluetrumFrame.of(0, 0x24, ByteArray(0))))
    }

    @Test
    fun jieliNoiseAndEqualizer() {
        val t = BoatJieliTalk(model("Rockerz 551 ANC Pro"))
        for (m in t.start()) assertTrue(t.allowed(m), t.describe(m))
        // a custom command answer: status 0, sequence 1, then 17 03 01 02 01
        t.feed(hex("FEDCBA00FF0007" + "0001" + "1703010201" + "EF"))
        val frames = t.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "transparency" }.key)!!
        for (m in frames) assertTrue(t.allowed(m))
        val standard = BoatJieliTalk(model("Rockerz 512 ANC"))
        for (m in standard.start()) assertTrue(standard.allowed(m), standard.describe(m))
    }

    @Test
    fun airohaOpensWithReadsOnly() {
        val t = BoatAirohaTalk(model("Nirvana 525ANC"))
        for (m in t.start()) assertTrue(t.allowed(m), t.describe(m))
    }

    @Test
    fun everyModelHasAFamilyAndOneName() {
        assertEquals(BoatModels.ALL.size, BoatModels.ALL.map { it.name.lowercase() }.toSet().size)
        for (m in BoatModels.ALL) assertTrue(m.transport in listOf("wuqi", "bes", "jieli", "airoha", "bluetrum"), m.name)
    }
}
