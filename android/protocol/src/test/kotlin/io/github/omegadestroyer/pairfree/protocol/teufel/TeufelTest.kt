package io.github.omegadestroyer.pairfree.protocol.teufel

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TeufelTest {
    private fun model(name: String): TeufelModel = TeufelModels.ALL.first { it.name == name }

    private fun hex(value: String): ByteArray = value.split(' ').filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()

    private fun vectors(): Map<String, ByteArray> {
        val root = Json.parseToJsonElement(repoFile("data/teufel/research/vectors.json").readText()).jsonObject
        return root.getValue("vectors").jsonArray.associate {
            val o = it.jsonObject
            o.getValue("name").jsonPrimitive.content to hex(o.getValue("bytes").jsonPrimitive.content)
        }
    }

    @Test
    fun wireVectorsMatchTheCodec() {
        val v = vectors()
        assertArrayEquals(v.getValue("gaia1_battery_read_qualcomm"), TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.GET_BATTERY_LEVEL))
        assertArrayEquals(
            v.getValue("gaia1_register_battery_events_headphones"),
            TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.REGISTER_NOTIFICATION, byteArrayOf(0x8A.toByte())),
        )
        assertArrayEquals(
            v.getValue("gaia1_noise_control_anc"),
            TeufelCodec.gaia1(TeufelWire.VENDOR_TEUFEL, TeufelCommands.TEUFEL_SET_NOISE_CONTROL_MODE, byteArrayOf(1)),
        )
        assertArrayEquals(
            v.getValue("gaia1_auto_off_30min_qualcomm"),
            TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.SET_TIMER_CONFIGURATION, byteArrayOf(0, 0x07, 0x08)),
        )
        assertArrayEquals(
            v.getValue("gaia1_anc_button_low_mid_transparency"),
            TeufelCodec.gaia1(TeufelWire.VENDOR_TEUFEL, TeufelCommands.TEUFEL_SET_ANC_LEVEL_CYCLE, byteArrayOf(1, 3)),
        )
        assertArrayEquals(v.getValue("gaia3_battery_read"), TeufelCodec.gaia3(TeufelCommands.BATTERY_GET))
        assertArrayEquals(
            v.getValue("gaia3_noise_control_anc"),
            TeufelCodec.gaia3(TeufelCommands.NOISE_CONTROL_MODE_SET, byteArrayOf(1)),
        )
        assertArrayEquals(v.getValue("gaia3_noise_control_read"), TeufelCodec.gaia3(TeufelCommands.NOISE_CONTROL_MODE_GET))
        assertArrayEquals(
            v.getValue("gaia3_adaptive_anc_on"),
            TeufelCodec.gaia3(TeufelCommands.ANC_ACTIVE_LEVEL_SET, byteArrayOf(1)),
        )
        assertArrayEquals(
            v.getValue("gaia3_auto_off_900s"),
            TeufelCodec.gaia3(TeufelCommands.AUTO_OFF_SET, byteArrayOf(0x03, 0x84.toByte())),
        )
        assertArrayEquals(
            v.getValue("gaia3_touch_left_double_next_track"),
            TeufelCodec.gaia3(TeufelCommands.TOUCH_ACTION_SET, byteArrayOf(0, 1, 2)),
        )
        assertArrayEquals(
            v.getValue("gaia3_smart_pause_both"),
            TeufelCodec.gaia3(TeufelCommands.TWS_ON_EAR_DETECTION_SET, byteArrayOf(2)),
        )
        assertArrayEquals(v.getValue("race_airy_tws_2_noise_cancelling_on"), TeufelCodec.race(TeufelCommands.SET_NOISE_CONTROL_MODE, byteArrayOf(1)))
        assertArrayEquals(
            v.getValue("race_t3_left_double_tap_volume_up"),
            TeufelCodec.race(TeufelCommands.SET_KEY_MEDIA_FUNCTION, byteArrayOf(0, 2, 7)),
        )
        assertArrayEquals(v.getValue("race_battery_read_local"), TeufelCodec.race(TeufelCommands.GET_BATTERY_LEVEL_RACE, byteArrayOf(0)))
        assertArrayEquals(
            v.getValue("race_auto_off_1800s"),
            TeufelCodec.race(TeufelCommands.SET_AUTO_OFF, byteArrayOf(0x08, 0x07)),
        )
        val inner = TeufelCodec.race(TeufelCommands.GET_BATTERY_LEVEL_RACE, byteArrayOf(0))
        assertArrayEquals(
            v.getValue("race_relay_battery_read_peer_02"),
            TeufelCodec.race(TeufelCommands.RELAY_COMMAND, byteArrayOf(5, 2) + inner),
        )
        assertArrayEquals(v.getValue("race_get_available_destination"), TeufelCodec.race(TeufelCommands.GET_AVAILABLE_DESTINATION))
        assertArrayEquals(
            v.getValue("race_noise_control_filter_id_anc"),
            TeufelCodec.race(TeufelCommands.SET_ANC, byteArrayOf(0, 0x0A, 1, 1, 1)),
        )
    }

    @Test
    fun eqPadVectorsMatchTheCurve() {
        val v = vectors()
        val spec = model("AIRY TWS PRO").pad!!
        val neutral = TeufelPad.gaia3Frames(TeufelPad.curve(spec, 0.5f, 0.5f))
        assertArrayEquals(v.getValue("gaia3_eq_pad_neutral"), neutral.single())
        val quarter = TeufelPad.gaia3Frames(TeufelPad.curve(spec, 0.25f, 0.25f))
        assertArrayEquals(v.getValue("gaia3_eq_pad_025_025"), quarter.single())
        // Named pad points through the session's BandEq API.
        val talk = TeufelGaia3Talk(model("AIRY TWS PRO"))
        val preset = talk.eqPresetFrames("Neutral")!!
        assertArrayEquals(neutral.single(), preset.single())
        assertEquals("Neutral", talk.eqReport?.preset)
        assertNull(talk.eqPresetFrames("No such point"))
    }

    @Test
    fun openingFramesAreAllowedForEveryBuiltModel() {
        for (m in TeufelModels.ALL.filter { it.built }) {
            val talk = teufelTalk(m)!!
            val frames = talk.start()
            assertTrue(frames.isNotEmpty(), m.name)
            for (frame in frames) assertTrue(talk.allowed(frame), "${m.name} start frame ${frame.joinToString(" ") { "%02x".format(it) }}")
            assertEquals(1, talk.poll().size, m.name)
            assertTrue(talk.allowed(talk.poll().single()), m.name)
        }
        assertNull(teufelTalk(model("ROCKSTER AIR 2")))
        assertNull(teufelTalk(model("MOTIV GO 2")))
    }

    @Test
    fun gaia3StateAndRows() {
        val talk = TeufelGaia3Talk(model("AIRY TWS PRO"))
        val battery = TeufelCodec.gaia3(TeufelCommands.BATTERY_GET, byteArrayOf(80, 0xFF.toByte()), type = TeufelWire.GAIA3_TYPE_RESPONSE)
        assertTrue(talk.feed(battery).changed)
        assertEquals(80, talk.state.number(Command.BATTERY_LEFT))
        assertNull(talk.state.number(Command.BATTERY_RIGHT))
        // The charger notification comes from Qualcomm basic feature 0 on vendor 001D.
        val charger = TeufelCodec.gaia3(0, byteArrayOf(1), type = TeufelWire.GAIA3_TYPE_NOTIFICATION, feature = TeufelWire.GAIA3_FEATURE_BASIC, vendor = TeufelWire.VENDOR_QUALCOMM_GAIA3)
        talk.feed(charger)
        assertTrue(talk.allowed(talk.bytes(TeufelCodec.gaia3(TeufelCommands.NOISE_CONTROL_MODE_SET, byteArrayOf(1)))))
        // Touch state read remembers which side was asked.
        val get = TeufelCodec.gaia3(TeufelCommands.TOUCH_STATE_GET, byteArrayOf(2))
        assertTrue(talk.allowed(get))
        talk.bytes(get)
        val state = TeufelCodec.gaia3(TeufelCommands.TOUCH_STATE_GET, byteArrayOf(1), type = TeufelWire.GAIA3_TYPE_RESPONSE)
        assertTrue(talk.feed(state).changed)
        assertTrue(talk.groups.any { g -> g.settings.any { it.key == "teufel_touch_slider" } })
        // Set choices and toggles go out through the talk and are allowed.
        val autoOff = talk.change(SettingChange.Choice("teufel_auto_off", "m30"))!!
        assertArrayEquals(TeufelCodec.gaia3(TeufelCommands.AUTO_OFF_SET, byteArrayOf(0x07, 0x08)), autoOff.single())
        assertTrue(talk.allowed(autoOff.single()))
        val touch = talk.change(SettingChange.Choice("teufel_touch_left_double", "next"))!!
        assertArrayEquals(TeufelCodec.gaia3(TeufelCommands.TOUCH_ACTION_SET, byteArrayOf(0, 1, 2)), touch.single())
        assertTrue(talk.allowed(touch.single()))
        assertTrue(talk.change(SettingChange.Toggle("teufel_adaptive_anc", true))!!.all(talk::allowed))
        assertTrue(talk.change(SettingChange.Toggle("teufel_touch_slider", false))!!.all(talk::allowed))
        assertTrue(talk.set(Command.ANC_MODE, 2)!!.all(talk::allowed))
        assertTrue(talk.set(Command.MULTIPOINT, 1)!!.all(talk::allowed))
        assertTrue(talk.set(Command.IN_EAR_DETECTION, 1)!!.all(talk::allowed))
        // Firmware layout: payload bytes 7.8.9.
        val fw = TeufelCodec.gaia3(
            TeufelCommands.BLUETOOTH_FIRMWARE_VERSION_GET,
            byteArrayOf(0, 1, 0, 2, 0, 3, 0, 4, 5, 6, 0),
            type = TeufelWire.GAIA3_TYPE_RESPONSE,
        )
        talk.feed(fw)
        assertEquals("4.5.6", (talk.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        // Not allowed: another feature, a notification as a command, an error packet.
        assertFalse(talk.allowed(TeufelCodec.gaia3(TeufelCommands.BATTERY_GET, feature = 1)))
        assertFalse(talk.allowed(TeufelCodec.gaia3(TeufelCommands.BATTERY_GET, type = TeufelWire.GAIA3_TYPE_NOTIFICATION)))
        assertFalse(talk.allowed(TeufelCodec.gaia3(TeufelCommands.AUTO_OFF_SET, byteArrayOf(0x30, 0x00))))
    }

    @Test
    fun gaia1BatteryTablesAndReads() {
        // REAL BLUE uses table B; readings at or below 3000 mV show 100 % (app quirk).
        val talk = TeufelGaia1Talk(model("REAL BLUE"))
        fun ack(cmd: Int, payload: ByteArray, vendor: Int = TeufelWire.VENDOR_QUALCOMM): ByteArray =
            TeufelCodec.gaia1(vendor, cmd or 0x8000, payload)
        talk.feed(ack(TeufelCommands.GET_BATTERY_LEVEL, byteArrayOf(0, 0x0E, 0x10))) // 3600 mV -> 40 %
        assertEquals(40, talk.state.number(Command.BATTERY_LEFT))
        talk.feed(ack(TeufelCommands.GET_BATTERY_LEVEL, byteArrayOf(0, 0x0B, 0xB8.toByte()))) // 3000 mV -> 100 %
        assertEquals(100, talk.state.number(Command.BATTERY_LEFT))
        talk.feed(ack(TeufelCommands.GET_BATTERY_LEVEL, byteArrayOf(0, 0x0D, 0xE8.toByte()))) // 3560 mV -> 40 %
        assertEquals(40, talk.state.number(Command.BATTERY_LEFT))
        // REAL BLUE PRO's battery is a percentage.
        val pro = TeufelGaia1Talk(model("REAL BLUE PRO"))
        pro.feed(ack(TeufelCommands.GET_BATTERY_LEVEL, byteArrayOf(0, 87)))
        assertEquals(87, pro.state.number(Command.BATTERY_LEFT))
        // Auto-off ack: status 00, timer 00, seconds u16 BE.
        talk.feed(ack(TeufelCommands.GET_TIMER_CONFIGURATION, byteArrayOf(0, 0, 0x07, 0x08)))
        assertTrue(talk.groups.any { g -> g.settings.any { it.key == "teufel_auto_off" && (it as io.github.omegadestroyer.pairfree.protocol.Setting.Choice).value == "m30" } })
        // System sounds are inverted on REAL BLUE: raw 01 means off.
        talk.feed(ack(TeufelCommands.TEUFEL_GET_SOUND_ICONS_STATUS, byteArrayOf(0, 1), TeufelWire.VENDOR_TEUFEL))
        assertTrue(talk.groups.any { g -> g.settings.any { it.key == "teufel_system_sounds" && (it as io.github.omegadestroyer.pairfree.protocol.Setting.Toggle).on == false } })
        // Real Blue Pro's non-inverted model? It is inverted too; check raw 00 -> on.
        talk.feed(ack(TeufelCommands.TEUFEL_GET_SOUND_ICONS_STATUS, byteArrayOf(0, 0), TeufelWire.VENDOR_TEUFEL))
        assertTrue(talk.groups.any { g -> g.settings.any { it.key == "teufel_system_sounds" && (it as io.github.omegadestroyer.pairfree.protocol.Setting.Toggle).on == true } })
        // G1 start frames and sets are allowed.
        for (m in TeufelModels.ALL.filter { it.built && it.family == TeufelFamily.GAIA1 }) {
            val t = TeufelGaia1Talk(m)
            assertTrue(t.start().all(t::allowed), m.name)
            assertTrue(t.change(SettingChange.Choice("teufel_auto_off", "m10"))!!.all(t::allowed), m.name)
            assertTrue(t.change(SettingChange.Level("teufel_pad_x", 50))!!.all(t::allowed), m.name)
            assertFalse(t.allowed(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, 0x0640)), m.name) // VM upgrade
            assertFalse(t.allowed(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.GET_BATTERY_LEVEL or 0x8000)), m.name)
        }
        assertFalse(talk.allowed(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.GET_BATTERY_LEVEL, byteArrayOf(1))))
        assertFalse(talk.allowed(TeufelCodec.gaia1(TeufelWire.VENDOR_TEUFEL, TeufelCommands.TEUFEL_SET_NOISE_CONTROL_MODE, byteArrayOf(1))))
    }

    @Test
    fun gaia1FirmwareAndMimi() {
        val talk = TeufelGaia1Talk(model("REAL BLUE PRO"))
        val p = ByteArray(17)
        p[0] = 0
        TeufelCodec.putU16be(p, 1, 1)
        TeufelCodec.putU16be(p, 3, 2)
        TeufelCodec.putU16be(p, 5, 3)
        TeufelCodec.putU16be(p, 7, 4)
        TeufelCodec.putU16be(p, 9, 5)
        TeufelCodec.putU16be(p, 11, 6)
        TeufelCodec.putU16be(p, 13, 0x0102)
        TeufelCodec.putU16be(p, 15, 0x0304)
        talk.feed(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION or 0x8000, p))
        assertEquals("258.3.4", (talk.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        // A model other than REAL BLUE PRO shows lsbHi.lsbLo.
        val other = TeufelGaia1Talk(model("REAL BLUE"))
        other.feed(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION or 0x8000, p))
        assertEquals("258.772", (other.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        // Mimi intensity write is u16 BE floor(value / 100 * 32767) and active bool.
        val active = talk.change(SettingChange.Toggle("teufel_mimi_enabled", true))!!
        assertArrayEquals(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.SET_MIMI_ACTIVE, byteArrayOf(1)), active.single())
        assertTrue(talk.allowed(active.single()))
        val intensity = talk.change(SettingChange.Level("teufel_mimi_intensity", 50))!!
        assertArrayEquals(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.SET_MIMI_INTENSITY, byteArrayOf(0x3F, 0xFF.toByte())), intensity.single())
        assertTrue(talk.allowed(intensity.single()))
        talk.feed(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.GET_MIMI_ACTIVE or 0x8000, byteArrayOf(0, 1)))
        talk.feed(TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.GET_MIMI_INTENSITY or 0x8000, byteArrayOf(0, 0x3F, 0xFF.toByte())))
        assertTrue(talk.groups.any { g -> g.settings.any { it.key == "teufel_mimi_enabled" } })
        assertTrue(talk.groups.any { g -> g.settings.any { it.key == "teufel_mimi_intensity" } })
        // G1 EQ frames are the three expected commands and all allowed.
        val frames = TeufelPad.gaia1Frames(model("REAL BLUE PRO").pad!!, TeufelPad.curve(model("REAL BLUE PRO").pad!!, 0.5f, 0.5f))
        assertEquals(3, frames.size)
        assertTrue(frames.all(talk::allowed))
        assertEquals(TeufelCommands.SET_EQ_CONTROL, TeufelGaiaParser().feed(frames[0]).single().command)
        assertEquals(TeufelCommands.SET_USER_EQ_PARAMETER, TeufelGaiaParser().feed(frames[1]).single().command)
        assertEquals(TeufelCommands.SET_USER_EQ_GROUP_PARAMETER, TeufelGaiaParser().feed(frames[2]).single().command)
    }

    @Test
    fun raceBatteryRelayAndAutoOff() {
        val talk = TeufelRaceTalk(model("AIRY TWS 2"))
        // The side read (F2B5) sets which channel is local.
        val sideRead = TeufelCodec.race(TeufelCommands.READ_NV_KEY, byteArrayOf(0xB5.toByte(), 0xF2.toByte(), 5, 0))
        talk.bytes(sideRead)
        assertTrue(talk.feed(TeufelCodec.race(TeufelCommands.READ_NV_KEY, byteArrayOf(0, 0, 0, 1), type = TeufelWire.RACE_RESPONSE)).changed)
        val dest = TeufelCodec.race(TeufelCommands.GET_AVAILABLE_DESTINATION, byteArrayOf(5, 2), type = TeufelWire.RACE_RESPONSE)
        talk.feed(dest)
        val outbox = talk.takeOutbox()
        assertEquals(3, outbox.size)
        assertTrue(outbox.all(talk::allowed))
        assertArrayEquals(
            TeufelCodec.race(TeufelCommands.RELAY_COMMAND, byteArrayOf(5, 2) + TeufelCodec.race(TeufelCommands.GET_BATTERY_LEVEL_RACE, byteArrayOf(0))),
            outbox[0],
        )
        val local = TeufelCodec.race(TeufelCommands.GET_BATTERY_LEVEL_RACE, byteArrayOf(0, 0, 90), type = TeufelWire.RACE_INDICATION)
        talk.feed(local)
        assertEquals(90, talk.state.number(Command.BATTERY_LEFT))
        val peerInner = TeufelCodec.race(TeufelCommands.GET_BATTERY_LEVEL_RACE, byteArrayOf(0, 0, 75), type = TeufelWire.RACE_INDICATION)
        val relayReply = TeufelCodec.race(TeufelCommands.RELAY_COMMAND, byteArrayOf(5, 2) + peerInner, type = TeufelWire.RACE_INDICATION)
        talk.feed(relayReply)
        assertEquals(75, talk.state.number(Command.BATTERY_RIGHT))
        // Auto-off reply on a TWS is bytes 0-1 LE; set writes locally and relays to the peer.
        talk.feed(TeufelCodec.race(TeufelCommands.GET_AUTO_OFF, byteArrayOf(0x08, 0x07), type = TeufelWire.RACE_RESPONSE))
        val autoSet = talk.change(SettingChange.Choice("teufel_auto_off", "m10"))!!
        assertEquals(2, autoSet.size)
        assertArrayEquals(TeufelCodec.race(TeufelCommands.SET_AUTO_OFF, byteArrayOf(0x58, 0x02)), autoSet[0])
        assertTrue(talk.allowed(autoSet[0]) && talk.allowed(autoSet[1]))
        // Headphones read the auto-off value at bytes 1-2.
        val nc3 = TeufelRaceTalk(model("REAL BLUE NC 3"))
        nc3.feed(TeufelCodec.race(TeufelCommands.GET_AUTO_OFF, byteArrayOf(0, 0x08, 0x07), type = TeufelWire.RACE_RESPONSE))
        assertTrue(nc3.groups.any { g -> g.settings.any { it.key == "teufel_auto_off" && (it as io.github.omegadestroyer.pairfree.protocol.Setting.Choice).value == "m30" } })
        // Noise set on TWS, and never-send ids refused.
        assertArrayEquals(
            TeufelCodec.race(TeufelCommands.SET_NOISE_CONTROL_MODE, byteArrayOf(1)),
            talk.set(Command.ANC_MODE, 1)!!.single(),
        )
        assertFalse(talk.allowed(TeufelCodec.race(0x1C00)))
        assertFalse(talk.allowed(TeufelCodec.race(0x0E01)))
        assertFalse(talk.allowed(TeufelCodec.race(0x0851)))
        assertFalse(talk.allowed(TeufelCodec.race(TeufelCommands.SET_EQ, byteArrayOf(0, 1, 0))))
        assertFalse(talk.allowed(TeufelCodec.race(TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE)))
        assertTrue(talk.allowed(TeufelCodec.race(TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE, byteArrayOf(1, 0xFF.toByte()))))
    }

    @Test
    fun raceTouchAndP2Eq() {
        val t3 = TeufelRaceTalk(model("REAL BLUE TWS 3"))
        val touch = t3.change(SettingChange.Choice("teufel_touch_left_double", "volume_up"))!!
        assertArrayEquals(TeufelCodec.race(TeufelCommands.SET_KEY_MEDIA_FUNCTION, byteArrayOf(0, 2, 7)), touch.single())
        assertTrue(t3.allowed(touch.single()))
        assertNull(t3.change(SettingChange.Choice("teufel_touch_left_triple", "volume_up")))
        assertTrue(t3.set(Command.IN_EAR_DETECTION, 1)!!.all(t3::allowed))
        assertTrue(t3.change(SettingChange.Toggle("teufel_touch_left", false))!!.all(t3::allowed))
        // Read replies use the pending read's side and gesture.
        val q = TeufelCodec.race(TeufelCommands.GET_KEY_MEDIA_FUNCTION, byteArrayOf(0, 2))
        t3.bytes(q)
        t3.feed(TeufelCodec.race(TeufelCommands.GET_KEY_MEDIA_FUNCTION, byteArrayOf(0, 7), type = TeufelWire.RACE_RESPONSE))
        assertTrue(t3.groups.any { g -> g.key == "teufel_touch" && g.settings.any { it.key == "teufel_touch_left_double" && (it as io.github.omegadestroyer.pairfree.protocol.Setting.Choice).value == "volume_up" } })

        val p2 = TeufelRaceTalk(model("REAL BLUE PRO 2"))
        assertEquals(listOf(100, 1000, 10000), p2.eqBandsHz)
        assertEquals(6, p2.eqRangeDb)
        val bass = p2.eqPresetFrames("BASS")!!
        assertEquals(6, bass.size)
        assertArrayEquals(TeufelCodec.race(TeufelCommands.SET_EQ_PARAMETER_GAIN, byteArrayOf(0, 60)), bass[0])
        assertArrayEquals(TeufelCodec.race(TeufelCommands.SET_EQ_PARAMETER_GAIN, byteArrayOf(1, 0)), bass[1])
        assertArrayEquals(TeufelCodec.race(TeufelCommands.SET_EQ_PARAMETER_GAIN, byteArrayOf(2, (-20).toByte())), bass[2])
        assertArrayEquals(TeufelCodec.race(TeufelCommands.GET_EQ_PARAMETER_GAIN, byteArrayOf(0)), bass[3])
        assertTrue(bass.all(p2::allowed))
        assertEquals("BASS", p2.eqReport?.preset)
        // Read replies: byte 2 is tenths of a dB, signed.
        for (i in 0..2) {
            p2.bytes(TeufelCodec.race(TeufelCommands.GET_EQ_PARAMETER_GAIN, byteArrayOf(i.toByte())))
            val value = when (i) { 0 -> 60; 1 -> 0; else -> -20 }
            p2.feed(TeufelCodec.race(TeufelCommands.GET_EQ_PARAMETER_GAIN, byteArrayOf(0, i.toByte(), value.toByte()), type = TeufelWire.RACE_RESPONSE))
        }
        assertEquals("BASS", p2.eqReport?.preset)
        assertEquals(listOf(6.0, 0.0, -2.0), p2.eqReport?.gainsDb)
        // MIMI intensity is 0..100 in one byte.
        val mimi = p2.change(SettingChange.Level("teufel_mimi_intensity", 40))!!
        assertArrayEquals(TeufelCodec.race(TeufelCommands.SET_MIMI_INTENSITY_RACE, byteArrayOf(40)), mimi.single())
        assertTrue(p2.allowed(mimi.single()))
        // P2 touch call rows.
        val call = p2.change(SettingChange.Choice("teufel_call_left_single", "accept_end"))!!
        assertArrayEquals(TeufelCodec.race(TeufelCommands.SET_KEY_CALL_FUNCTION, byteArrayOf(0, 1, 1)), call.single())
        assertTrue(p2.allowed(call.single()))
        // Noise control on T2 is Airoha's 0E06/0901 pair.
        val t2 = TeufelRaceTalk(model("REAL BLUE TWS 2"))
        assertArrayEquals(
            TeufelCodec.race(TeufelCommands.SET_ANC, byteArrayOf(0, 0x0A, 1, 1, 1)),
            t2.set(Command.ANC_MODE, 1)!!.single(),
        )
        t2.feed(TeufelCodec.race(TeufelCommands.GET_PARAMETER, byteArrayOf(0, 0, 0, 9, 0, 0), type = TeufelWire.RACE_RESPONSE))
        assertEquals(2, t2.state.number(Command.ANC_MODE))
    }

    @Test
    fun racePadEqWriteSequence() {
        val talk = TeufelRaceTalk(model("AIRY TWS 2"))
        // Discover the peer so the TWS steps are relayed first.
        talk.feed(TeufelCodec.race(TeufelCommands.GET_AVAILABLE_DESTINATION, byteArrayOf(5, 2), type = TeufelWire.RACE_RESPONSE))
        talk.takeOutbox()
        val frames = talk.eqPresetFrames("Neutral")!!
        assertTrue(frames.all(talk::allowed))
        // 0900 group, 0E03 DSP blob, then four reclaim+write steps (two frames each, relayed and local on TWS).
        val packets = frames.map { TeufelRaceParser().feed(it).single() }
        assertEquals(TeufelCommands.SET_PARAMETER, packets.first().id)
        assertTrue(packets.any { it.id == TeufelCommands.SET_EQ_DSP })
        assertTrue(packets.any { it.id == TeufelCommands.SAVE_STATUS_HOSTAUDIO_PEQ && it.payload.contentEquals(byteArrayOf(0, 0x7C, 0xF2.toByte())) })
        assertEquals(8, packets.count { it.id == TeufelCommands.RELAY_COMMAND })
        val dsp = packets.first { it.id == TeufelCommands.SET_EQ_DSP }
        assertEquals(425, dsp.payload.size)
        assertEquals("Neutral", talk.eqReport?.preset)
        // Non-TWS model: no relays.
        val nc3 = TeufelRaceTalk(model("REAL BLUE NC 3"))
        val nc3Frames = nc3.eqPresetFrames("Neutral")!!
        assertTrue(nc3Frames.all(nc3::allowed))
        val nc3Packets = nc3Frames.map { TeufelRaceParser().feed(it).single() }
        assertFalse(nc3Packets.any { it.id == TeufelCommands.RELAY_COMMAND })
        assertTrue(nc3Packets.any { it.id == TeufelCommands.SAVE_STATUS_HOSTAUDIO_PEQ && it.payload.contentEquals(byteArrayOf(0, 0x2C, 0xE4.toByte())) })
    }

    @Test
    fun firmwareParseRace() {
        val talk = TeufelRaceTalk(model("REAL BLUE TWS 3"))
        // TWS 1C07 reply: byte 3 length, last L bytes, leading v removed, cut to 5 chars.
        val fw = TeufelCodec.race(TeufelCommands.GET_BLUETOOTH_FIRMWARE_VERSION_RACE, byteArrayOf(0, 0, 0, 8, 'v'.code.toByte()) + "1.2.3456".toByteArray(), type = TeufelWire.RACE_INDICATION)
        talk.feed(fw)
        assertEquals("1.2.3", (talk.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        val p2 = TeufelRaceTalk(model("REAL BLUE PRO 2"))
        val mcu = TeufelCodec.race(TeufelCommands.GET_MCU_VERSION, byteArrayOf(0x01, 0xAB.toByte(), 0x0C), type = TeufelWire.RACE_RESPONSE)
        p2.feed(mcu)
        assertNotNull(p2.state.values[Command.FIRMWARE_VERSION])
        assertEquals("ab0c", (p2.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
    }

    @Test fun theLinkAloneLogsASentMessage() {
        val talk = TeufelGaia3Talk(model("AIRY TWS PRO"))
        assertNull(talk.describe(talk.start().first()))
    }
}
