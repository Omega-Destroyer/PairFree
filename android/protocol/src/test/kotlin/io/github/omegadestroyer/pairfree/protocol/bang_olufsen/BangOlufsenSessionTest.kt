package io.github.omegadestroyer.pairfree.protocol.bang_olufsen

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BangOlufsenSessionTest {
    private val vectors = Json.parseToJsonElement(repoFile("data/bang_olufsen/test_vectors.json").readText()).jsonObject

    private fun read(name: String): ByteArray = vectors.getValue("reads").jsonObject.getValue(name).jsonPrimitive.content.hexBytes()
    private fun write(name: String): ByteArray = vectors.getValue("writes").jsonObject.getValue(name).jsonPrimitive.content.hexBytes()

    private fun received(alias: Int, name: String): ByteArray = GattEnvelope.received(alias, read(name))
    private fun mode(name: String): Int = Command.ANC_MODE.labels.entries.first { it.value == name }.key

    @Test
    fun startAndPollReadOnlyTheAudioControlAndBatteryCharacteristics() {
        val session = BangOlufsenSession(null)
        val start = session.start()
        assertEquals(6, start.size)
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_AUDIO_CONTROL), start[0])
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_BATTERY), start[1])
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_BATTERY_EXTENDED), start[2])
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_VOLUME), start[3])
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_TONE_TOUCH), start[4])
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION), start[5])
        val poll = session.poll()
        assertEquals(2, poll.size)
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_BATTERY), poll[0])
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_AUDIO_CONTROL), poll[1])
        assertTrue(session.start().all(session::allowed))
        assertTrue(session.poll().all(session::allowed))
    }

    @Test
    fun audioControlRepliesSetTheNoiseModeAndAdaptiveRow() {
        val session = BangOlufsenSession(null)
        val baseline = session.feed(received(BangOlufsenWire.ALIAS_AUDIO_CONTROL, "audio_control_baseline"))
        assertEquals(mode("anc"), session.state.number(Command.ANC_MODE))
        assertTrue(baseline.answers.contains(BangOlufsenWire.ALIAS_AUDIO_CONTROL))

        session.feed(received(BangOlufsenWire.ALIAS_AUDIO_CONTROL, "audio_control_preset_1"))
        assertEquals(mode("transparency"), session.state.number(Command.ANC_MODE))

        session.feed(received(BangOlufsenWire.ALIAS_AUDIO_CONTROL, "audio_control_preset_2"))
        assertEquals(mode("off"), session.state.number(Command.ANC_MODE))

        session.feed(received(BangOlufsenWire.ALIAS_AUDIO_CONTROL, "audio_control_adaptive_on"))
        assertEquals(true, session.groups.single().settings.filterIsInstance<Setting.Toggle>().single().on)
    }

    @Test
    fun leftRightBatteryKeepsTheWireOrder() {
        val session = BangOlufsenSession(null)
        session.feed(received(BangOlufsenWire.ALIAS_BATTERY, "left_right_battery"))
        assertEquals(82, session.state.number(Command.BATTERY_RIGHT))
        assertEquals(74, session.state.number(Command.BATTERY_LEFT))
    }

    @Test
    fun ancAndAdaptiveWritesAreTheConfirmedPlayFrames() {
        val session = BangOlufsenSession(null)
        assertArrayEquals(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, write("select_preset_anc")), session.set(Command.ANC_MODE, mode("anc"))!!.single())
        assertArrayEquals(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, write("select_preset_transparency")), session.set(Command.ANC_MODE, mode("transparency"))!!.single())
        assertArrayEquals(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, write("select_preset_off")), session.set(Command.ANC_MODE, mode("off"))!!.single())
        assertArrayEquals(
            GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, write("adaptive_anc_on")),
            session.change(SettingChange.Toggle("bang_olufsen_adaptive", true))!!.single(),
        )
        assertArrayEquals(
            GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, write("adaptive_anc_off")),
            session.change(SettingChange.Toggle("bang_olufsen_adaptive", false))!!.single(),
        )
        val readBacks = session.takeReadBacks()
        assertEquals(1, readBacks.size)
        assertArrayEquals(GattEnvelope.read(BangOlufsenWire.ALIAS_AUDIO_CONTROL), readBacks.single())
        assertTrue(session.takeReadBacks().isEmpty())
    }

    @Test
    fun allowedIsAClosedList() {
        val session = BangOlufsenSession(null)
        assertTrue(session.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, write("select_preset_anc"))))
        assertTrue(session.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, write("adaptive_anc_on"))))
        assertTrue(session.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, write("adaptive_anc_off"))))
        assertFalse(session.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, byteArrayOf(0x10, 3))))
        assertFalse(session.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, byteArrayOf(0x0F, 1))))
        assertFalse(session.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, byteArrayOf(0x04))))
        assertFalse(session.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_BATTERY, byteArrayOf(1, 0))))
        assertFalse(session.allowed(GattEnvelope.read(99)))
        assertFalse(session.allowed(byteArrayOf()))
        assertFalse(session.allowed(byteArrayOf(2, 0, 1, 0)))
    }

    @Test
    fun malformedRepliesAreDroppedWithoutChangingTheState() {
        val session = BangOlufsenSession(null)
        val before = session.state
        val fed = session.feed(byteArrayOf(0, 1))
        assertFalse(fed.changed)
        assertEquals(before, session.state)
        session.feed(GattEnvelope.received(BangOlufsenWire.ALIAS_AUDIO_CONTROL, byteArrayOf(3, 2)))
        assertEquals(before, session.state)
    }

    @Test
    fun volumeToneExtendedBatteryAndWindNoiseAreDecodedAndWritten() {
        val session = BangOlufsenSession(null)
        session.feed(received(BangOlufsenWire.ALIAS_VOLUME, "volume"))
        assertTrue(session.groups.single { it.key == "bang_olufsen_sound" }.settings.any { it is Setting.Level && it.key == "bang_olufsen_volume" && it.value == 88 })
        assertArrayEquals(GattEnvelope.write(BangOlufsenWire.ALIAS_VOLUME, write("volume")), session.change(SettingChange.Level("bang_olufsen_volume", 90))!!.single())

        assertEquals(1, session.takeReadBacks().size)
        session.feed(received(BangOlufsenWire.ALIAS_TONE_TOUCH, "tone_touch"))
        assertArrayEquals(
            GattEnvelope.write(BangOlufsenWire.ALIAS_TONE_TOUCH, write("tone_y_half")),
            session.change(SettingChange.Level("bang_olufsen_tone_y", 50))!!.single(),
        )
        assertEquals(1, session.takeReadBacks().size)

        session.feed(received(BangOlufsenWire.ALIAS_BATTERY_EXTENDED, "battery_extended"))
        val device = session.groups.single { it.key == "bang_olufsen_device" }
        assertTrue(device.settings.any { it is Setting.Information && it.key == "bang_olufsen_battery_health" && it.value == "82%" })

        session.feed(received(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, "headphone_function"))
        assertArrayEquals(GattEnvelope.write(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, write("wind_on")), session.change(SettingChange.Toggle("bang_olufsen_wind_noise", true))!!.single())
        assertArrayEquals(GattEnvelope.write(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, write("wind_off")), session.change(SettingChange.Toggle("bang_olufsen_wind_noise", false))!!.single())
    }


    @Test
    fun nonV2ModelGatesCapabilitiesAndGvaTogglesPreserveEachOther() {
        val h4 = BangOlufsenModels.ALL.first { it.chip == "BeoPlayH4" }
        val old = BangOlufsenSession(h4)
        assertEquals(4, old.start().size)
        assertTrue(old.allowed(GattEnvelope.read(BangOlufsenWire.ALIAS_TONE_TOUCH)))
        assertTrue(!old.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, byteArrayOf(BangOlufsenWire.COMMAND_SELECT_PRESET.toByte(), 0))))
        assertEquals(emptyList<Int>(), old.state.noiseModeValues)
        assertTrue(!old.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_AUDIO_CONTROL, byteArrayOf(5, 0))))
        val v1 = old.change(SettingChange.Level("bang_olufsen_tone_x", 50))!!.single()
        assertEquals(24, GattEnvelope.out(v1)!!.value.size)
        assertTrue(old.allowed(v1))
        assertTrue(!BangOlufsenCapabilities.of("DE10_WFH_UC").windNoise)
        val ex = BangOlufsenSession(null)
        ex.feed(received(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, "headphone_function"))
        val wind = ex.change(SettingChange.Toggle("bang_olufsen_wind_noise", true))!!.single()
        assertArrayEquals(GattEnvelope.write(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, write("wind_on")), wind)
        val auto = ex.change(SettingChange.Toggle("bang_olufsen_auto_standby", false))!!.single()
        assertArrayEquals(GattEnvelope.write(BangOlufsenWire.ALIAS_HEADPHONE_FUNCTION, byteArrayOf(0, 0, 0, 1)), auto)
    }

}
