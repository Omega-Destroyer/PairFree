package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The smart charging case's own link (docs/tozo/PROTOCOL.md section 11): what it is asked, what its answers show and what a change writes. */
class TozoCaseTest {
    private val earbuds = "AA:BB:CC:DD:EE:FF"
    private val clock = byteArrayOf(26, 12, 23, 9, 5, 30)

    private fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun case(mark: String = "180E") = TozoCaseSession(TozoCaseSession.caseOf(mark.take(2)), earbuds) { clock }

    private fun answer(session: TozoCaseSession, cmd: Int, vararg payload: Int) =
        session.feed(TozoFrame.encode(cmd, ByteArray(payload.size) { payload[it].toByte() }))

    private fun rows(session: TozoCaseSession) = session.groups.flatMap { it.settings }.associateBy { it.key }

    @Test
    fun theCaseOfAnEarbudIsTheModelWithItsIdAndTheEarbudsWorthALookAreTheOnesWithOne() {
        assertEquals("1809", TozoCaseSession.caseOf("18")?.mark)
        assertEquals("D609", TozoCaseSession.caseOf("d6")?.mark)
        assertNull(TozoCaseSession.caseOf("00"))
        assertTrue(TozoCaseSession.wanted(TozoModels.fromMark("180E")))
        assertTrue(TozoCaseSession.wanted(TozoModels.fromMark("B40D")))
        assertFalse(TozoCaseSession.wanted(TozoModels.fromMark("000E")))
        assertFalse(TozoCaseSession.wanted(null))
    }

    @Test
    fun itOpensWithTheAppsReadsThenTellsTheCaseTheEarbudsAreConnectedAndSetsItsClock() {
        val frames = case().start()
        assertEquals(
            listOf(0x0101, 0x0102, 0x0104, 0x0105, 0x0106, 0x0107, 0x010D, 0x0109, 0x110B, 0x1103),
            frames.map { TozoFrame.cmdOf(it) },
        )
        assertEquals("110b" + "01" + "01", hex(frames[8]).take(("110b" + "01" + "01").length))
        assertEquals("1103" + "06" + "1a0c1709051e", hex(frames[9]).take(("1103" + "06" + "1a0c1709051e").length))
        // A case without a clock display is not asked for its format, and a system that cannot say the time sets none.
        val old = TozoCaseSession(TozoModels.fromMark("B409"), earbuds) { null }.start()
        assertFalse(old.any { TozoFrame.cmdOf(it) == TozoCommands.GET_CB_TIME_FORMAT || TozoFrame.cmdOf(it) == TozoCommands.SET_CB_TIME })
        assertTrue(frames.all { case().allowed(it) })
    }

    @Test
    fun theAnswersBecomeRowsOfTheCasesOwnOptions() {
        val s = case()
        answer(s, TozoCommands.GET_CB_FW_VERSION, 1, 2, 3)
        answer(s, TozoCommands.GET_CB_BATTERY_LEVEL, 80)
        answer(s, TozoCommands.GET_CB_SCREEN_BRIGHTNESS, 1)
        answer(s, TozoCommands.GET_CB_ON_SCREEN_DURATION, 10, 0)
        answer(s, TozoCommands.GET_CB_LANGUAGE, 12)
        answer(s, TozoCommands.GET_CB_CURRENT_BG_PICTURE_ID, 2)
        answer(s, TozoCommands.GET_CB_TIME_FORMAT, 1)
        val r = rows(s)
        assertEquals(Setting.Information(TozoCaseSession.K_BATTERY, "80%"), r[TozoCaseSession.K_BATTERY])
        assertEquals(Setting.Information(TozoCaseSession.K_FIRMWARE, "1.2.3"), r[TozoCaseSession.K_FIRMWARE])
        assertEquals("medium", (r[TozoCaseSession.K_BRIGHTNESS] as Setting.Choice).value)
        val duration = r[TozoCaseSession.K_DURATION] as Setting.Choice
        assertEquals("seconds_10", duration.value)
        assertEquals(listOf("seconds_10", "seconds_30", "seconds_60", "minutes_5"), duration.options)
        val language = r[TozoCaseSession.K_LANGUAGE] as Setting.Choice
        assertEquals("thai", language.value)
        assertEquals(13, language.options.size)
        assertEquals("hours_12", (r[TozoCaseSession.K_TIME_FORMAT] as Setting.Choice).value)
        val wallpaper = r[TozoCaseSession.K_WALLPAPER] as Setting.Choice
        assertEquals("wallpaper_2", wallpaper.value)
        assertEquals(3, wallpaper.options.size)
        // Pushed changes show too, and nonsense is not taken.
        answer(s, TozoCommands.CB_BATTERY_LEVEL_CHANGE, 79)
        assertEquals("79%", (rows(s)[TozoCaseSession.K_BATTERY] as Setting.Information).value)
        assertFalse(answer(s, TozoCommands.GET_CB_SCREEN_BRIGHTNESS, 7).changed)
        assertFalse(answer(s, TozoCommands.GET_CB_LANGUAGE, 13).changed)
    }

    @Test
    fun anOlderCaseHasTenLanguagesFiveSecondsAndTwelvePictures() {
        val s = TozoCaseSession(TozoModels.fromMark("B409"), earbuds) { clock }
        answer(s, TozoCommands.GET_CB_ON_SCREEN_DURATION, 5, 0)
        answer(s, TozoCommands.GET_CB_LANGUAGE, 3)
        answer(s, TozoCommands.GET_CB_CURRENT_BG_PICTURE_ID, 12)
        answer(s, TozoCommands.GET_CB_TIME_FORMAT, 0)
        val r = rows(s)
        assertEquals(listOf("seconds_5", "seconds_30", "seconds_60", "minutes_5"), (r[TozoCaseSession.K_DURATION] as Setting.Choice).options)
        assertEquals(10, (r[TozoCaseSession.K_LANGUAGE] as Setting.Choice).options.size)
        assertEquals(12, (r[TozoCaseSession.K_WALLPAPER] as Setting.Choice).options.size)
        assertNull(r[TozoCaseSession.K_TIME_FORMAT])
        assertNull(s.change(SettingChange.Choice(TozoCaseSession.K_TIME_FORMAT, "hours_12")))
    }

    @Test
    fun aChangeWritesTheAppsValueAndReadsItBack() {
        val s = case()
        answer(s, TozoCommands.GET_CB_SCREEN_BRIGHTNESS, 0)
        val brightness = s.change(SettingChange.Choice(TozoCaseSession.K_BRIGHTNESS, "high"))!!.single()
        assertEquals("1104" + "01" + "02", hex(brightness).take(("1104" + "01" + "02").length))
        assertEquals(listOf(TozoCommands.GET_CB_SCREEN_BRIGHTNESS), s.takeReadBacks().map { TozoFrame.cmdOf(it) })
        assertEquals("1105" + "02" + "3c00", hex(s.change(SettingChange.Choice(TozoCaseSession.K_DURATION, "seconds_60"))!!.single()).take(("1105" + "02" + "3c00").length))
        assertEquals("1105" + "02" + "2c01", hex(s.change(SettingChange.Choice(TozoCaseSession.K_DURATION, "minutes_5"))!!.single()).take(("1105" + "02" + "2c01").length))
        assertEquals("1106" + "01" + "0b", hex(s.change(SettingChange.Choice(TozoCaseSession.K_LANGUAGE, "korean"))!!.single()).take(("1106" + "01" + "0b").length))
        assertEquals("110d" + "01" + "01", hex(s.change(SettingChange.Choice(TozoCaseSession.K_TIME_FORMAT, "hours_12"))!!.single()).take(("110d" + "01" + "01").length))
        assertEquals("1107" + "01" + "03", hex(s.change(SettingChange.Choice(TozoCaseSession.K_WALLPAPER, "wallpaper_3"))!!.single()).take(("1107" + "01" + "03").length))
        // Pictures the case does not hold, and values the app does not offer, are not written.
        assertNull(s.change(SettingChange.Choice(TozoCaseSession.K_WALLPAPER, "wallpaper_4")))
        assertNull(s.change(SettingChange.Choice(TozoCaseSession.K_LANGUAGE, "klingon")))
        assertNull(s.change(SettingChange.Choice("tozo_ldac", "x")))
    }

    @Test
    fun aCaseThatNamesOtherEarbudsIsNotShownAndTheNeverSentListHolds() {
        val s = case()
        answer(s, TozoCommands.GET_CB_BATTERY_LEVEL, 50)
        assertTrue(s.groups.isNotEmpty())
        answer(s, TozoCommands.GET_EARBUDS_MAC_ADDRESS, 0xAA, 0xBB, 0xCC, 0xDD, 0xEE, 0xFF)
        assertEquals(earbuds, s.pairedWith)
        assertTrue(s.groups.isNotEmpty())
        val other = case()
        answer(other, TozoCommands.GET_CB_BATTERY_LEVEL, 50)
        answer(other, TozoCommands.GET_EARBUDS_MAC_ADDRESS, 1, 2, 3, 4, 5, 6)
        assertFalse(other.mine)
        assertTrue(other.groups.isEmpty())
        for (cmd in listOf(TozoCommands.SET_CB_ALBUM_BG_PICTURE, TozoCommands.SET_CB_MESSAGE_PUSH, TozoCommands.APP_FORWARD_EARBUDS_DATA_TO_CB, TozoCommands.SET_EARBUDS_FOR_CB_CONNECT_STATUS)) {
            assertFalse(s.allowed(TozoFrame.encode(cmd, byteArrayOf(1))))
        }
        assertNotNull(s.start())
    }
}
