package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Sleep A20's and A30's alarms (`14 01`, `14 81`, `14 82`), from Soundcore 5.0.35's parsers and writes and OpenSCQ30's captured A30 write
 * (09:20, weekends, tune 0, volume 50, snooze 10, slot 1); not tried on earbuds.
 */
class SoundcoreAlarmsTest {
    private fun hex(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun session(model: String, vararg record: Int): SoundcoreSession {
        val s = SoundcoreSession(model)
        s.receive(SoundcorePacket(SoundcoreCommand.STATE, ByteArray(SoundcoreLayout.of(model)?.minSize ?: 0)))
        s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_ALARMS, hex(*record)))
        return s
    }

    private fun group(s: SoundcoreSession, key: String): SettingGroup? = s.groups.firstOrNull { it.key == key }

    @Test
    fun theA30WritesOpenScq30sCapturedAlarm() {
        val s = session("D1301")
        assertTrue(s.groups.any { it.key == SoundcoreAlarms.GROUP }, "an empty list is a list")
        assertEquals(listOf("sc_alarm_count" to "0"), group(s, SoundcoreAlarms.GROUP)!!.settings.filterIsInstance<Setting.Information>().map { it.key to it.value })
        assertEquals(emptyList<SoundcorePacket>(), s.change(SettingChange.Press(SoundcoreAlarms.NEW)))
        s.change(SettingChange.Choice(SoundcoreAlarms.TIME, "09:20"))
        s.change(SettingChange.Toggle("sc_alarm_saturday", true))
        s.change(SettingChange.Toggle("sc_alarm_sunday", true))
        s.change(SettingChange.Level(SoundcoreAlarms.VOLUME, 50))
        // Slot 0 is the first free one; OpenSCQ30's capture used slot 1, so ask for it after one exists.
        val packets = s.change(SettingChange.Press(SoundcoreAlarms.SAVE))!!
        assertEquals(1, packets.size)
        assertEquals(SoundcoreCommand.SET_SLEEP_ALARM, packets[0].command)
        assertArrayEquals(hex(0, 1, 0x30, 0x02, 0x82, 0, 50, 10), packets[0].body)
        // The earbuds answer with the list; the second alarm takes slot 1, as in the capture.
        s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_ALARMS, packets[0].body))
        s.change(SettingChange.Press(SoundcoreAlarms.NEW))
        s.change(SettingChange.Choice(SoundcoreAlarms.TIME, "9:20"))
        s.change(SettingChange.Toggle("sc_alarm_saturday", true))
        s.change(SettingChange.Toggle("sc_alarm_sunday", true))
        val second = s.change(SettingChange.Press(SoundcoreAlarms.SAVE))!!
        assertArrayEquals(hex(1, 1, 0x30, 0x02, 0x82, 0, 50, 10), second[0].body)
    }

    @Test
    fun theA20ReadsSevenByteRecordsAndWritesEight() {
        // Slot 2, on, 06:45, Monday and Friday (bits 6 and 2), tune 3, volume 0.
        val s = session("A6611", 2, 1, 0x95, 0x01, 0x44, 3, 0)
        val rows = group(s, SoundcoreAlarms.GROUP)!!.settings
        assertEquals(true, (rows.first { it.key.startsWith(SoundcoreAlarms.SWITCH) } as Setting.Toggle).on)
        assertTrue(rows.any { it.key == "sc_alarm_edit_2_06:45" })
        // Switching it off writes the whole record, the A20's snooze byte 0.
        val off = s.change(SettingChange.Toggle("sc_alarm_switch_2_06:45", false))!!
        assertArrayEquals(hex(2, 0, 0x95, 0x01, 0x44, 3, 0, 0), off[0].body)
        // Editing: the tune names are the A20's four, with no volume or snooze rows.
        s.change(SettingChange.Press("sc_alarm_edit_2_06:45"))
        val editor = group(s, SoundcoreAlarms.EDITOR)!!.settings
        assertEquals(listOf("serenity", "spring_rain", "explore", "puppy"), (editor.first { it.key == SoundcoreAlarms.TUNE } as Setting.Choice).options)
        assertTrue(editor.none { it.key == SoundcoreAlarms.VOLUME || it.key == SoundcoreAlarms.SNOOZE })
        s.change(SettingChange.Choice(SoundcoreAlarms.TUNE, "serenity"))
        s.change(SettingChange.Toggle("sc_alarm_monday", false))
        val saved = s.change(SettingChange.Press(SoundcoreAlarms.SAVE))!!
        assertArrayEquals(hex(2, 0, 0x95, 0x01, 0x04, 0, 0, 0), saved[0].body)
    }

    @Test
    fun deletingAndCancelling() {
        val s = session("D1301", 0, 1, 0xe0, 0x01, 0xfe, 1, 80, 5, 1, 1, 0x30, 0x02, 0x82, 0, 50, 10)
        s.change(SettingChange.Press("sc_alarm_edit_1_09:20"))
        val packets = s.change(SettingChange.Press(SoundcoreAlarms.DELETE))!!
        assertEquals(SoundcoreCommand.DELETE_SLEEP_ALARM, packets[0].command)
        assertArrayEquals(hex(1), packets[0].body)
        assertEquals(SoundcoreAlarms.GROUP, s.groups.first { it.key.startsWith("sc_alarm") }.key)
        s.change(SettingChange.Press(SoundcoreAlarms.NEW))
        assertEquals(emptyList<SoundcorePacket>(), s.change(SettingChange.Press(SoundcoreAlarms.CANCEL)))
        assertEquals(SoundcoreAlarms.GROUP, s.groups.first { it.key.startsWith("sc_alarm") }.key)
    }

    @Test
    fun aBadTimeOrASixthAlarmChangesNothing() {
        val s = session("D1301")
        s.change(SettingChange.Press(SoundcoreAlarms.NEW))
        assertNull(s.change(SettingChange.Choice(SoundcoreAlarms.TIME, "7:5")))
        assertNull(s.change(SettingChange.Choice(SoundcoreAlarms.TIME, "24:00")))
        val full = session("D1301", *IntArray(5 * 8) { i -> if (i % 8 == 0) i / 8 else 0 })
        assertTrue(group(full, SoundcoreAlarms.GROUP)!!.settings.none { it.key == SoundcoreAlarms.NEW })
    }

    @Test
    fun otherModelsHaveNoAlarms() {
        val s = session("A3936", 0, 1, 0, 0, 0, 0, 0, 0)
        assertTrue(s.groups.none { it.key.startsWith("sc_alarm") })
        assertTrue(s.requestLists().none { it.size >= 7 && it[5].toInt() == 0x14 })
    }

    @Test
    fun theA20AndA30AskForTheirList() {
        for (model in listOf("A6611", "D1301")) {
            val asks = SoundcoreSession(model).requestLists().map { (it[5].toInt() and 0xFF) shl 8 or (it[6].toInt() and 0xFF) }
            assertTrue(SoundcoreCommand.SLEEP_ALARMS in asks, model)
        }
    }

    @Test
    fun theA20OffersItsPromptsWithItsOwnCommands() {
        val body = "0101090930332e323230332e323200000000000000000000000000000000fefe939c869285837d787878ffffffffffffffffffff06dd661100ffffffffffffffff0000021e0001ffffff0101003117000004000100000000000000010102000000000000000102f9423c0000000000020303433c000000000002010000010800000000"
        val bytes = ByteArray(body.length / 2) { body.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val s = SoundcoreSession("A6611")
        assertTrue(s.receive(SoundcorePacket(SoundcoreCommand.STATE, bytes)))
        fun sent(key: String, on: Boolean) = s.change(SettingChange.Toggle(key, on))!!.single().let { it.command to it.body.single().toInt() }
        assertEquals(0x1077 to 1, sent("sleep_auto_power_off_prompt", true))
        assertEquals(0x1075 to 0, sent("sleep_listening_mode_prompt", false))
        assertEquals(SoundcoreCommand.LOW_BATTERY_PROMPT to 1, sent("sc_low_battery_prompt", true))
        assertEquals(SoundcoreCommand.SET_LISTENING_MODE to 1, s.change(SettingChange.Choice("sleep_listening_mode", "local"))!!.single().let { it.command to it.body.single().toInt() })
        assertEquals(SoundcoreCommand.SET_DEFAULT_LISTENING_MODE to 1, s.change(SettingChange.Choice("sleep_default_listening_mode", "local"))!!.single().let { it.command to it.body.single().toInt() })
        assertEquals(SoundcoreCommand.RESET_BUTTONS, SoundcoreTouch.of(s.lastState!!).reset()!!.command)
    }

    @Test
    fun theSoundsOnTheEarbudsAreReadAndCompared() {
        // Two sounds: slot 0 id 0x0102030405060708 kind 1, slot 1 id 5 kind 0 (read as 2); slot 1 playing.
        val body = hex(2, 0, 8, 7, 6, 5, 4, 3, 2, 1, 1, 1, 5, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1)
        val s = session("D1301")
        assertTrue(s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_SOUND_LIST, body)))
        assertEquals(listOf(SoundcoreSession.SleepSound(0, 0x0102030405060708L, 1), SoundcoreSession.SleepSound(1, 5, 2)), s.sleepSounds)
        val info = s.groups.first { it.key == "sc_sleep_sounds" }.settings.filterIsInstance<Setting.Information>().associate { it.key to it.value }
        assertEquals("2", info["sc_sleep_sound_count"])
        assertEquals("1: 0102030405060708; 2: 0000000000000005", info[SoundcoreSession.SLEEP_SOUND_SLOTS])
        assertTrue(!s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_SOUND_LIST, hex(2, 0))), "too short, as the app ignores it")
        // The catalogue forgets a slot the earbuds hold another sound in.
        val library = SleepLibrary()
        library.add(SleepLibrary.Entry("aa", 0x0102030405060708L, "rain", 60, 128, 1, 1L))
        library.add(SleepLibrary.Entry("bb", 9L, "waves", 60, 128, 1, 1L))
        library.sent("addr", 0, "aa", 1L)
        library.sent("addr", 1, "bb", 1L)
        assertTrue(library.reconcile("addr", mapOf(0 to 0x0102030405060708L, 1 to 5L)))
        assertEquals(listOf(0), library.slots.filter { it.address == "addr" }.map { it.slot })
        assertTrue(!library.reconcile("addr", emptyMap()))
    }

    @Test
    fun theA30SwitchesToItsSleepSoundsOnceAsleep() {
        val s = session("D1301")
        val on = s.change(SettingChange.Toggle("sc_sleep_auto_switch", true))!!.single()
        assertEquals(SoundcoreCommand.AUTO_SWITCH_ONCE_ASLEEP, on.command)
        assertArrayEquals(hex(1), on.body)
        val audio = s.change(SettingChange.Choice("sc_sleep_post_audio", "local"))!!.single()
        assertEquals(SoundcoreCommand.SET_SLEEP_TIMER, audio.command)
        assertArrayEquals(hex(255, 255, 255, 1), audio.body)
        assertNull(s.change(SettingChange.Choice("sc_sleep_post_audio", "loud")))
        assertTrue(session("A6611").groups.none { g -> g.settings.any { it.key == "sc_sleep_post_audio" } })
    }
}
