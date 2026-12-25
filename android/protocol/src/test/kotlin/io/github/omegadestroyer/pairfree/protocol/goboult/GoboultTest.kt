package io.github.omegadestroyer.pairfree.protocol.goboult

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Frames are computed by hand from Goboult Amp 3.4.0's request classes and JieLi's builders; nothing was captured from a device. */
class GoboultTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun bytes(text: String) = text.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** A Bluetrum answer to the information request with these `tag length value` entries. */
    private fun info(entries: String): ByteArray {
        val body = bytes(entries)
        return byteArrayOf(0, 0x27, 2, 0, body.size.toByte()) + body
    }

    /** A JieLi answer: flags 00, opcode, status 0, sequence 0, then the data. */
    private fun jieli(opcode: Int, data: String): ByteArray {
        val body = bytes("0000$data")
        return bytes("fedcba00") + byteArrayOf(opcode.toByte(), 0, body.size.toByte()) + body + byteArrayOf(0xEF.toByte())
    }

    private fun rows(talk: GoboultTalk) = talk.groups.flatMap { it.settings }.associateBy { it.key }

    private fun bluetrum(): GoboultTalk = GoboultTalk().also { talk ->
        val start = talk.start()
        assertTrue(start.all { talk.allowed(it) })
        talk.feed(info("ff0140"))
        talk.takeOutbox()
    }

    private fun jieliTalk(): GoboultTalk = GoboultTalk().also { talk ->
        talk.start()
        talk.feed(jieli(3, "0401640a7f 03052134 021304".replace(" ", "")))
        talk.takeOutbox()
    }

    @Test
    fun theTwoProbes() {
        val start = GoboultTalk().start()
        assertEquals("0027010002ff00", hex(start[0]))
        assertEquals("fedcbac003000600ffffffff00ef", hex(start[1]))
    }

    @Test
    fun aBluetrumAnswerChoosesBluetrum() {
        val talk = GoboultTalk()
        val (bt, jl) = talk.start()
        assertTrue(talk.allowed(bt) && talk.allowed(jl))
        val fed = talk.feed(info("ff0140"))
        assertTrue(talk.stack is GoboultBluetrum)
        assertTrue(fed.answers.any { talk.answers(bt, it) })
        assertFalse(fed.answers.any { talk.answers(jl, it) })
        // The information request follows, split into frames of the size the earbuds said (0x40 - 5).
        val follow = talk.takeOutbox()
        assertTrue(follow.isNotEmpty() && follow.all { talk.allowed(it) })
        assertEquals(0x27, follow.first()[1].toInt())
    }

    @Test
    fun aJieLiAnswerChoosesJieLi() {
        val talk = GoboultTalk()
        val jl = talk.start()[1]
        val fed = talk.feed(jieli(3, "03052134"))
        assertTrue(talk.stack is GoboultJieli)
        assertTrue(fed.answers.any { talk.answers(jl, it) })
        assertTrue(talk.takeOutbox().all { talk.allowed(it) })
    }

    @Test
    fun beforeAnAnswerOnlyTheProbesGoOut() {
        val talk = GoboultTalk()
        assertFalse(talk.allowed(bytes("0024010000")))
        assertFalse(talk.allowed(bytes("fedcbac0e70002010 0ef".replace(" ", ""))))
    }

    @Test
    fun aLongInformationRequestIsSplit() {
        val frames = GoboultBluetrumFrame.frames(3, 0x27, ByteArray(36) { if (it % 2 == 0) (it / 2 + 1).toByte() else 0 })
        assertEquals(3, frames.size)
        assertEquals("03270120 0f".replace(" ", ""), hex(frames[0]).take(10))
        assertEquals("04270121", hex(frames[1]).take(8))
        assertEquals("05270122 06".replace(" ", ""), hex(frames[2]).take(10))
    }

    @Test
    fun bluetrumStateAndRows() {
        val talk = bluetrum()
        talk.feed(info("0103 554a80 0204 04030201 0c01 01 1101 03 1301 05 0801 01 0901 01 0f01 00 0a01 00 1801 01"))
        assertEquals(85, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        assertEquals(74, talk.state.battery(Command.BATTERY_RIGHT)?.percent)
        assertNull(talk.state.battery(Command.BATTERY_CASE))
        assertEquals("1.2.3.4", talk.state.firmware?.text)
        val anc = rows(talk)[GoboultKeys.ANC_LEVEL] as Setting.Level
        assertEquals(3, anc.value)
        assertEquals(5, anc.max)
        assertEquals("english", (rows(talk)[GoboultKeys.LANGUAGE] as Setting.Choice).value)
        assertTrue(Command.GAME_MODE in talk.state.values)
    }

    @Test
    fun bluetrumWrites() {
        val talk = bluetrum()
        talk.feed(info("0c01 00 0901 00 0501 00 0f01 01"))
        assertTrue(talk.takeOutbox().isEmpty())
        val anc = talk.set(Command.ANC_MODE, Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key)!!.single()
        assertEquals("2c01000101", hex(anc).substring(2))
        val ear = talk.change(SettingChange.Toggle(GoboultKeys.IN_EAR, true))!!.single()
        assertEquals("2601000101", hex(ear).substring(2))
        assertTrue(talk.allowed(anc) && talk.allowed(ear))
    }

    @Test
    fun bluetrumButtons() {
        val talk = bluetrum()
        talk.feed(info("0506 030104 040105"))
        val left = rows(talk)[GoboultKeys.key("left", "double")] as Setting.Choice
        assertEquals("next", left.value)
        val write = talk.change(SettingChange.Choice(GoboultKeys.key("left", "double"), "noise"))!!.single()
        assertEquals("22010003030109", hex(write).substring(2))
        assertTrue(talk.allowed(write))
    }

    @Test
    fun bluetrumEqualizer() {
        val talk = bluetrum()
        talk.feed(info("040c 0a00 00000000000000000000"))
        assertTrue(talk.eqKnown)
        assertEquals(12, talk.eqRangeDb)
        assertEquals(listOf("Default", "Pop", "Rock", "Jazz", "Classic", "Country"), talk.eqPresetNames)
        val pop = talk.eqPresetFrames("Pop")!!.single()
        assertEquals("200100 0c 0a01 030100fefcfcfe000102".replace(" ", ""), hex(pop).substring(2))
        val own = talk.eqCustomFrames(listOf(12, -12, 0, 0, 0, 0, 0, 0, 0, 1))!!.single()
        assertEquals("2001000c0a200cf40000000000000001", hex(own).substring(2))
        assertTrue(talk.allowed(pop) && talk.allowed(own))
        assertNull(talk.eqCustomFrames(List(10) { 13 }))
    }

    @Test
    fun theEarbudsOwnPresetList() {
        val talk = bluetrum()
        talk.feed(info("150c 0a" + "01 00000000000000000000"))
        talk.feed(info("1517 0a 00 00000000000000000000 20 01020000000000000000"))
        assertEquals(listOf("Default", "Custom 1"), talk.eqPresetNames)
        talk.feed(info("040c 0a20 01020000000000000000"))
        val own = talk.eqCustomFrames(List(10) { 2 })!!.single()
        assertEquals("2001000c0a2002020202020202020202", hex(own).substring(2))
    }

    @Test
    fun jieliStateAndRows() {
        val talk = jieliTalk()
        assertEquals("2.1.3.4", talk.state.firmware?.text)
        talk.feed(jieli(0xC1, "0400d5c600 04 020301 05 050204 0605 0a00000007".replace(" ", "")))
        assertEquals(85, talk.state.battery(Command.BATTERY_LEFT)?.percent)
        assertEquals("charging", (rows(talk)[GoboultKeys.CHARGING_LEFT] as Setting.Information).value)
    }

    @Test
    fun jieliNoiseAndEqualizer() {
        val talk = jieliTalk()
        talk.feed(jieli(7, "ff 0a0d0100040004000200020a0e030001000000000000000000".replace(" ", "")))
        talk.feed(jieli(7, "ff 0a0d0100040004000200020c04000000000000000000000000".replace(" ", "")))
        assertTrue(talk.eqKnown)
        assertEquals(listOf("Default", "Rock", "Pop", "Jazz", "Classical"), talk.eqPresetNames)
        val rock = talk.eqPresetFrames("Rock")!!.single()
        assertEquals("01fe000204fefe00000404ef", hex(rock).substringAfter("ff0c04"))
        assertTrue(talk.allowed(rock))
        val own = talk.eqCustomFrames(listOf(8, 0, 0, 0, 0, 0, 0, 0, 0, -8))!!.single()
        assertTrue(talk.allowed(own))
        assertNull(talk.eqCustomFrames(List(10) { 9 }))
    }

    @Test
    fun jieliKeysAndRestart() {
        val talk = jieliTalk()
        talk.feed(jieli(0xC1, "07 02 010103 020204".replace(" ", "")))
        val key = GoboultKeys.key("left", "single")
        assertEquals("previous", (rows(talk)[key] as Setting.Choice).value)
        val write = talk.change(SettingChange.Choice(key, "noise"))!!.single()
        assertTrue(hex(write).endsWith("04020101ffef"), hex(write))
        assertTrue(talk.allowed(write))
        val restart = talk.change(SettingChange.Press(GoboultKeys.RESTART))!!.single()
        assertTrue(talk.allowed(restart))
        assertEquals("e7", hex(restart).substring(8, 10))
    }

    @Test
    fun jieliLongAndTripleKeys() {
        // The maker's per-product settings tables (fetched 2026-12-24) show most products offer a long press (action 3) and a triple tap (action 4)
        // besides single and double; left held long for game mode, right tapped three times for the voice assistant.
        val talk = jieliTalk()
        talk.feed(jieli(0xC1, "07 02 01030d 02040c".replace(" ", "")))
        assertEquals("game_mode", (rows(talk)[GoboultKeys.key("left", "long")] as Setting.Choice).value)
        assertEquals("assistant", (rows(talk)[GoboultKeys.key("right", "triple")] as Setting.Choice).value)
        val write = talk.change(SettingChange.Choice(GoboultKeys.key("left", "long"), "noise"))!!.single()
        assertTrue(hex(write).endsWith("04020103ffef"), hex(write))
        assertTrue(talk.allowed(write))
    }

    @Test
    fun findPlaysAndStops() {
        val talk = jieliTalk()
        assertNotNull(rows(talk)[GoboultKeys.FIND_LEFT])
        val play = talk.change(SettingChange.Press(GoboultKeys.FIND_LEFT))!!.single()
        assertEquals("0101003c0101", hex(play).dropLast(2).takeLast(12))
        val stop = talk.change(SettingChange.Press(GoboultKeys.FIND_LEFT))!!.single()
        assertEquals("010000000000", hex(stop).dropLast(2).takeLast(12))
        assertTrue(talk.allowed(play) && talk.allowed(stop))
    }

    @Test
    fun quickTuneFollowsTheApp() {
        val flat = List(10) { 0 }
        assertEquals(0f, GoboultQuickTune.value(flat, GoboultQuickTune.BASS))
        // Bass turned to 4: the change is shared out by the weights 0.5, 1, 0.33, 0.16.
        assertEquals(listOf(2, 4, 1, 1, 0, 0, 0, 0, 0, 0), GoboultQuickTune.turned(flat, GoboultQuickTune.BASS, 4))
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 8, 4), GoboultQuickTune.turned(flat, GoboultQuickTune.TREBLE, 8))
        assertEquals(listOf(0, 0, 0, 0, -1, -2, -3, -1, 0, 0), GoboultQuickTune.turned(flat, GoboultQuickTune.VOCAL, -3))
    }

    @Test
    fun nothingDestructiveIsAllowed() {
        val talk = bluetrum()
        for (command in listOf(0x23, 0x24, 0x2F)) assertFalse(talk.allowed(bytes("00") + byteArrayOf(command.toByte(), 1, 0, 0)), "$command")
        assertFalse(talk.allowed(bytes("0023010001 00".replace(" ", ""))))
        val j = jieliTalk()
        // The app's custom frames (opcode FF) hold the factory reset.
        assertFalse(j.allowed(bytes("fedcbac0ff000707aaf11603 17 55ef".replace(" ", ""))))
        assertFalse(j.allowed(bytes("fedcbac0e7000200 01ef".replace(" ", ""))))
    }
}
