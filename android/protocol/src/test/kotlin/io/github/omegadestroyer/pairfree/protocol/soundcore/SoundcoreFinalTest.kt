package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.PowerActions
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.Value
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The settings of the last Soundcore pass (2026-12-12), each read from Soundcore 5.0.35's own screen and writer: the unread state fields (wind noise detection,
 * auto play and pause, Dolby Audio, colourful lights, immersive experience, press sensitivity, the Motion+'s power-off duration, personalised noise cancelling),
 * the Sleep A30's auto stop timer, the Sleep A20's and A30's sound controls, the Sleep Earbuds 4's alarms and the R50i's service. Nothing here was recorded
 * on earbuds; the bodies are what the app's code builds.
 */
class SoundcoreFinalTest {
    private fun hex(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** A session that has read a state of zeros with [fields] set (name to bytes). */
    private fun session(model: String, vararg fields: Pair<String, ByteArray>): SoundcoreSession {
        val layout = SoundcoreLayout.of(model)!!
        val body = ByteArray(layout.fields.sumOf { it.size })
        for ((name, value) in fields) value.copyInto(body, layout.locate(name)!!.first)
        val s = SoundcoreSession(model)
        assertTrue(s.receive(SoundcorePacket(SoundcoreCommand.STATE, body)), model)
        return s
    }

    private fun rows(s: SoundcoreSession) = s.groups.flatMap { it.settings }

    private fun sent(packets: List<SoundcorePacket>?): Pair<Int, List<Int>> {
        val p = packets!!.single()
        return p.command to p.body.map { it.toInt() and 0xFF }
    }

    @Test
    fun windNoiseDetectionIsTheSportX10sSwitch() {
        val s = session("A3961", "sound_modes" to hex(0, 0, 0, 0), "wind_noise_detection" to hex(1))
        val row = rows(s).filterIsInstance<Setting.Toggle>().first { it.key == "sc_wind_noise_detection" }
        assertTrue(row.on && row.enabled)
        assertEquals(SoundcoreCommand.WIND_NOISE_DETECTION to listOf(0), sent(s.change(SettingChange.Toggle("sc_wind_noise_detection", false))))
        // In normal mode the app greys it out and shows it off.
        val normal = session("A3961", "sound_modes" to hex(2, 0, 0, 0), "wind_noise_detection" to hex(1))
        val off = rows(normal).filterIsInstance<Setting.Toggle>().first { it.key == "sc_wind_noise_detection" }
        assertTrue(!off.on && !off.enabled)
        assertNull(normal.change(SettingChange.Toggle("sc_wind_noise_detection", true)))
        // The other models parse the byte and show no setting for it (their screens have none).
        for (model in listOf("A3933", "A3939", "A3982", "A3983", "A3992", "A3993")) {
            assertTrue(rows(session(model)).none { it.key == "sc_wind_noise_detection" }, model)
        }
    }

    @Test
    fun theThreeIFamilyHasTheTwoDeviceSwitchTheAppReadsAtByte137() {
        // `A3933DeviceManager.c1` reads byte 137 as the two-connection switch, and its dual device screen (`A3933DualDeviceCommandHandler`) sends `0B 01`, `0B 81` to `0B 85`.
        for (model in listOf("A3982", "A3983", "A3992", "A3993")) {
            val s = session(model, "dual_connections_enabled" to hex(1))
            assertTrue(s.listsPeers, model)
            assertEquals(Value.Switch(true), s.state.values[Command.MULTIPOINT], model)
            val frame = s.set(Command.MULTIPOINT, 0)!!
            assertEquals(listOf(0x0B, 0x84, 0), listOf(frame[5], frame[6], frame[9]).map { it.toInt() and 0xFF }, model)
        }
        assertTrue(!session("A3933").listsPeers)
        // The Q20i's reply holds it at byte 50, right after its six sound mode bytes (`A3004AnalysisService.e1`).
        val q20i = session("A3004", "dual_connections_enabled" to hex(1))
        assertTrue(q20i.listsPeers)
        assertEquals(Value.Switch(true), q20i.state.values[Command.MULTIPOINT])
    }

    @Test
    fun theLibertyAir2ShowsAutomaticEarDetectionOnlyWhereItsFirmwareSendsAZeroOrAOne() {
        // `A3909DeviceManager.y0`/`u0` read byte 49 and `r0` accepts 0 and 1 only; the button fragment's switch writes `01 81`.
        val on = session("A3910", "wearing_detection" to hex(1))
        assertTrue(rows(on).filterIsInstance<Setting.Toggle>().first { it.key == "sc_wearing_detection" }.on)
        assertEquals(SoundcoreCommand.WEARING_DETECTION to listOf(0), sent(on.change(SettingChange.Toggle("sc_wearing_detection", false))))
        assertTrue(rows(session("A3910", "wearing_detection" to hex(0xFE))).none { it.key == "sc_wearing_detection" })
    }

    @Test
    fun theSleepA10sVoicePromptIsTheTouchToneCommand() {
        // `A6610AnalysisService.e1` byte 80 is the voice prompt switch and `A6610MoreVM` writes it with `CmmBtCmdService.Z1` (`01 83`).
        val s = session("A6610", "voice_tone" to hex(1))
        assertTrue(rows(s).filterIsInstance<Setting.Toggle>().first { it.key == "sc_voice_tone" }.on)
        assertEquals(SoundcoreCommand.TOUCH_TONE to listOf(0), sent(s.change(SettingChange.Toggle("sc_voice_tone", false))))
    }

    @Test
    fun theQ20iOffersTheAutoPowerOffListItsScreenHas() {
        // `A3004AnalysisService.e1` bytes 52 and 53 (firmware 4.27 on); `A3952PowerOffModel` has no list for the model, so the plain 30, 60, 90 and 120 minutes; `01 86` with the switch and the index.
        val s = session("A3004", "auto_power_off" to hex(1, 1))
        val row = rows(s).filterIsInstance<Setting.Choice>().first { it.key == "a3954_auto_power_off_duration" }
        assertEquals("60", row.value)
        assertEquals(listOf("off", "30", "60", "90", "120"), row.options)
        assertEquals(0x0186 to listOf(1, 3), sent(s.change(SettingChange.Choice("a3954_auto_power_off_duration", "120"))))
        assertEquals(0x0186 to listOf(0, 3), sent(s.change(SettingChange.Choice("a3954_auto_power_off_duration", "off"))))
        assertTrue(rows(s).none { it.key == "sc_auto_power_off" })
    }

    @Test
    fun theQ20isSingleTapCyclesTheModesItsTouchBlockHolds() {
        // The user's report (firmware 05.08) holds 03 04 07 at bytes 54 to 56: the length byte, the single tap action and the cycle bits (`A3004AnalysisService.e1`, bit n - 1 for `K(b, n)`).
        val s = session("A3004", "sound_mode_cycle" to hex(0b101))
        val touch = s.touch!!
        assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.NORMAL), touch.noiseCycle)
        val change = touch.setNoiseCycle(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY, AmbientMode.NORMAL))!!
        assertEquals(listOf(0x0682 to listOf(7)), change.packets.map { it.command to it.body.map { b -> b.toInt() } })
    }

    @Test
    fun theQ20iPlusReadsAndWritesLikeTheQ20i() {
        // `A3004CAnalysisService.e1` and `A3004cCmdService` are the Q20i's (compared 2026-12-22).
        val s = session("A3004C", "dual_connections_enabled" to hex(1), "auto_power_off" to hex(1, 0), "sound_mode_cycle" to hex(3))
        assertTrue(s.listsPeers)
        assertEquals("30", rows(s).filterIsInstance<Setting.Choice>().first { it.key == "a3954_auto_power_off_duration" }.value)
        assertEquals(setOf(AmbientMode.NOISE_CANCELLING, AmbientMode.TRANSPARENCY), s.touch!!.noiseCycle)
    }

    @Test
    fun theLifeP3ReadsItsEnabledFlagsFromTheBytesOfTheNewFirmware() {
        // `A3933DeviceManager.a1` and `S0`: from firmware number 701 the double and long enabled flags come from bytes 137 to 140.
        fun fw(v: String) = (v + v).encodeToByteArray()
        val block = hex(0, 0x21, 0, 0x32, 0, 0x43, 0, 0x54, 0, 0x65, 0, 0x76)
        val s = session("A3939", "tws_status" to hex(1, 1), "dual_firmware" to fw("07.01"), "buttons" to block, "button_enables" to hex(0x01, 0x10, 0x11, 0x00))
        val group = s.touch!!.groups.single().second.associateBy { it.side to it.press }
        assertEquals(1, group.getValue(TouchSide.LEFT to TouchPress.DOUBLE).actionId)
        assertNull(group.getValue(TouchSide.LEFT to TouchPress.LONG).actionId)
        assertEquals(3, group.getValue(TouchSide.RIGHT to TouchPress.DOUBLE).actionId)
        assertNull(group.getValue(TouchSide.RIGHT to TouchPress.LONG).actionId)
        val change = s.touch!!.setButton(s.touch!!.groups.single().first, TouchSide.LEFT, TouchPress.LONG, 4)!!
        assertEquals(listOf(0x0481 to listOf(0, 1, 0x34), 0x0483 to listOf(0, 1, 0x11)), change.packets.map { it.command to it.body.map { b -> b.toInt() and 0xFF } })
        // Older firmware keeps the plain enabled bytes of the block.
        val old = session("A3939", "tws_status" to hex(1, 1), "dual_firmware" to fw("06.50"), "buttons" to block)
        assertEquals(ButtonByte.SINGLE, old.touch!!.groups.single().first.presses.getValue(TouchPress.DOUBLE).enabled)
    }

    @Test
    fun theSportX10ReadsItsSinglePressFromFirmware179() {
        // `A3933DeviceManager.f1` reads bytes 138 to 141 (switch and action for each side, one nibble for both earbuds in and one for one) and `k1` writes the switch with a trailing 1.
        val v = "01.79".encodeToByteArray()
        val s = session("A3961", "tws_status" to hex(1, 1), "dual_firmware" to v + v, "single_buttons_new" to hex(0x01, 0x21, 0x00, 0x32))
        val groups = s.touch!!.groups
        assertEquals(2, groups.size)
        val single = groups.last()
        assertEquals(listOf(1, null), single.second.map { it.actionId })
        val change = s.touch!!.setButton(single.first, TouchSide.RIGHT, TouchPress.SINGLE, 4)!!
        assertEquals(listOf(0x0481 to listOf(1, 2, 0x34), 0x0483 to listOf(1, 2, 0x01, 1)), change.packets.map { it.command to it.body.map { b -> b.toInt() and 0xFF } })
        // Below firmware 179 the variant does not apply, so the base spec's own plain-byte single group reads instead
        // (its own test covers the bytes and the writes); the `min_firmware: 179` variant replaces it, it does not add to it.
        val old = session("A3961", "tws_status" to hex(1, 1), "dual_firmware" to "01.60".encodeToByteArray().let { it + it })
        assertEquals(2, old.touch!!.groups.size)
        assertEquals(ButtonByte.SINGLE, old.touch!!.groups.last().first.presses.getValue(TouchPress.SINGLE).action)
    }

    @Test
    fun theSportX10sOlderFirmwareReadsItsSinglePressAsThePlainBytesOfTheA3933() {
        // Below firmware 179 `A3933DeviceManager.f1` reads a plain switch byte and a plain action byte for each side
        // (app bytes 120 to 123, `single_buttons_old`), the same layout the A3933 itself always uses. The write side is
        // not firmware-gated at all: `BaseCustomUiSelectedVM.setCustomItem` always calls `A3933DeviceManager.q1` (`04 81`),
        // and the switch is always `o1` (`04 83`, one plain byte), exactly as the generic single-button engine sends them.
        val v = "01.60".encodeToByteArray()
        val s = session(
            "A3961",
            "tws_status" to hex(1, 1),
            "dual_firmware" to v + v,
            "single_buttons_old" to hex(1, 1, 1, 3),
        )
        val groups = s.touch!!.groups
        assertEquals(2, groups.size)
        val single = groups.last()
        assertEquals(TouchPress.SINGLE, single.first.presses.keys.single())
        assertEquals(ButtonByte.SINGLE, single.first.presses.getValue(TouchPress.SINGLE).enabled)
        assertEquals(ButtonByte.SINGLE, single.first.presses.getValue(TouchPress.SINGLE).action)
        assertEquals(listOf(1, 3), single.second.map { it.actionId })
        val change = s.touch!!.setButton(single.first, TouchSide.RIGHT, TouchPress.SINGLE, 4)!!
        assertEquals(listOf(0x0481 to listOf(1, 2, 4)), change.packets.map { it.command to it.body.map { b -> b.toInt() and 0xFF } })
        // Turning the switch off from either side turns both off together, as `updateCustomBtnSingleSwitch` keeps
        // the two in step while the earbuds are paired; each goes as its own plain-byte `04 83` write.
        val offChange = s.touch!!.setButton(single.first, TouchSide.LEFT, TouchPress.SINGLE, null)!!
        assertEquals(
            listOf(0x0483 to listOf(0, 2, 0), 0x0483 to listOf(1, 2, 0)),
            offChange.packets.map { it.command to it.body.map { b -> b.toInt() and 0xFF } },
        )
    }

    @Test
    fun autoPlayPauseIsTheWearDetectionCommand() {
        for (model in listOf("A3035", "A3947")) {
            val s = session(model, "auto_play_pause" to hex(1))
            assertTrue(rows(s).filterIsInstance<Setting.Toggle>().first { it.key == "sc_auto_play_pause" }.on, model)
            assertEquals(SoundcoreCommand.WEARING_DETECTION to listOf(0), sent(s.change(SettingChange.Toggle("sc_auto_play_pause", false))), model)
        }
    }

    @Test
    fun dolbyAudioIsThe3dSwitchAndNotWithLdac() {
        val s = session("A3062", "dolby_audio" to hex(0), "ldac" to hex(0))
        assertEquals(SoundcoreCommand.SURROUND_SOUND to listOf(1), sent(s.change(SettingChange.Toggle("sc_dolby_audio", true))))
        val ldac = session("A3062", "dolby_audio" to hex(1), "ldac" to hex(1))
        assertTrue(!rows(ldac).filterIsInstance<Setting.Toggle>().first { it.key == "sc_dolby_audio" }.enabled)
        assertNull(ldac.change(SettingChange.Toggle("sc_dolby_audio", false)))
        // The Liberty Buds' 3D sound (D1200) is the same switch under the shared key.
        assertEquals(SoundcoreCommand.SURROUND_SOUND to listOf(1), sent(session("D1200", "surround_sound" to hex(0)).change(SettingChange.Toggle("sc_surround_sound", true))))
    }

    @Test
    fun theImmersiveExperienceKeepsTheLastModeInTheLowBits() {
        for (model in listOf("A3955", "A3937")) {
            // Status 2 (movie) in the high four bits, last mode 2 in the low four.
            val s = session(model, "immersive_experience" to hex(0x22))
            val row = rows(s).filterIsInstance<Setting.Choice>().first { it.key == "sc_immersive" }
            assertEquals("movie", row.value, model)
            assertEquals(listOf("off", "game", "movie"), row.options)
            assertEquals(SoundcoreCommand.IMMERSIVE_EXPERIENCE to listOf(0), sent(s.change(SettingChange.Choice("sc_immersive", "off"))), model)
            // Off keeps the movie mode as the last one.
            assertEquals("off", rows(s).filterIsInstance<Setting.Choice>().first { it.key == "sc_immersive" }.value)
            assertEquals(0x02, s.lastState!!.byte("immersive_experience"))
            assertEquals(SoundcoreCommand.IMMERSIVE_EXPERIENCE to listOf(1), sent(s.change(SettingChange.Choice("sc_immersive", "game"))), model)
            assertEquals(0x11, s.lastState!!.byte("immersive_experience"))
            assertNull(s.change(SettingChange.Choice("sc_immersive", "cinema")))
        }
    }

    @Test
    fun personalisedNoiseCancellingHasItsSwitch() {
        for (model in listOf("A3955", "A3937")) {
            val s = session(model, "anc_personalized" to hex(1))
            assertTrue(rows(s).filterIsInstance<Setting.Toggle>().first { it.key == "sc_personal_anc_switch" }.on, model)
            assertEquals(SoundcoreCommand.PERSONAL_ANC_SWITCH to listOf(0), sent(s.change(SettingChange.Toggle("sc_personal_anc_switch", false))), model)
        }
    }

    @Test
    fun theLiberty5HasSpatialAudioAndAPressSensitivityFromTheNewerFirmware() {
        val firmware = "03.8803.88".toByteArray()
        val s = session("A3957", "spatial_audio" to hex(1, 2, 3), "press_sensitivity" to hex(2), "dual_firmware" to firmware)
        assertTrue(rows(s).filterIsInstance<Setting.Toggle>().first { it.key == "sc_spatial_audio" }.on)
        // The switch changes only its own byte; the effect and the sound mode go back as they were.
        assertEquals(SoundcoreCommand.SPATIAL_AUDIO to listOf(0, 2, 3), sent(s.change(SettingChange.Toggle("sc_spatial_audio", false))))
        val press = rows(s).filterIsInstance<Setting.Choice>().first { it.key == "sc_press_sensitivity" }
        assertEquals("high", press.value)
        assertEquals(listOf("low", "medium", "high"), press.options)
        assertEquals(SoundcoreCommand.PRESS_SENSITIVITY to listOf(0), sent(s.change(SettingChange.Choice("sc_press_sensitivity", "low"))))
        // An older firmware (3.80, hundreds odd, below 3.88) has no such screen; for an even hundred the gate is 4.88.
        for (old in listOf("03.8003.80", "04.8704.87")) {
            assertTrue(rows(session("A3957", "press_sensitivity" to hex(1), "dual_firmware" to old.toByteArray())).none { it.key == "sc_press_sensitivity" }, old)
        }
        assertTrue(rows(session("A3957", "press_sensitivity" to hex(1), "dual_firmware" to "04.8804.88".toByteArray())).any { it.key == "sc_press_sensitivity" })
    }

    @Test
    fun theLibertyBudsHaveTwoPressLevelsOnTheSameFirmwareRangesAsTheLibertyBuds2() {
        val s = session("D1200", "press_sensitivity" to hex(1), "dual_firmware" to "01.7701.77".toByteArray())
        val press = rows(s).filterIsInstance<Setting.Choice>().first { it.key == "sc_press_sensitivity" }
        assertEquals("sensitive", press.value)
        assertEquals(listOf("default", "sensitive"), press.options)
        assertEquals(SoundcoreCommand.PRESS_SENSITIVITY to listOf(0), sent(s.change(SettingChange.Choice("sc_press_sensitivity", "default"))))
        assertTrue(rows(session("D1200", "press_sensitivity" to hex(1), "dual_firmware" to "02.0002.00".toByteArray())).none { it.key == "sc_press_sensitivity" })
    }

    @Test
    fun theMotionPlusOffersItsAutoPowerOffMinutes() {
        val s = session("A3116", "auto_power_off_duration" to hex(3))
        val row = rows(s).filterIsInstance<Setting.Choice>().first { it.key == "sc_auto_power_off_minutes" }
        assertEquals("30", row.value)
        assertEquals(listOf("5", "10", "30", "60"), row.options)
        assertEquals(SoundcoreCommand.A3116_AUTO_POWER_OFF to listOf(4), sent(s.change(SettingChange.Choice("sc_auto_power_off_minutes", "60"))))
        assertEquals(0x0183, SoundcoreCommand.A3116_AUTO_POWER_OFF)
        assertNull(s.change(SettingChange.Choice("sc_auto_power_off_minutes", "15")))
    }

    @Test
    fun theMotionPlusVolumeNotificationsDoNotChangeItsBattery() {
        val s = session("A3116", "single_battery_charging_first" to hex(0, 5), "volume" to hex(0))
        assertEquals(100, s.state.batteryLeft)
        // While a song plays the Motion+ sends its volume changes as 01 03 (log of 2026-12-21: 0, 1, 3, 4, 5, 4, 3);
        // its battery stays byte 1 of the state (01 01).
        for (volume in listOf(0, 1, 3, 4, 5, 4, 3)) {
            assertFalse(s.receive(SoundcorePacket(SoundcoreCommand.BATTERY, hex(volume))))
            assertEquals(100, s.state.batteryLeft, "battery after volume $volume")
            assertEquals(volume, s.lastState!!.byte("volume"))
        }
    }

    @Test
    fun theMotionPlusOffersItsPowerOffAction() {
        val s = session("A3116")
        val group = s.groups.first { it.key == PowerActions.GROUP }
        assertEquals(listOf(Setting.Action(SoundcoreMore.POWER_OFF)), group.settings)
        assertEquals(SoundcoreCommand.A3116_POWER_OFF to emptyList<Int>(), sent(s.change(SettingChange.Press(SoundcoreMore.POWER_OFF))))
        assertEquals(0x0185, SoundcoreCommand.A3116_POWER_OFF)
        // The A3116 sends no checksum: header, 01 85, total length 9, no body.
        assertArrayEquals(
            hex(0x08, 0xEE, 0x00, 0x00, 0x00, 0x01, 0x85, 0x09, 0x00),
            SoundcorePacket.build(SoundcoreCommand.A3116_POWER_OFF, ByteArray(0), checksum = false),
        )
        // Other models neither show the action nor accept it; the Life NC's 01 85 is its max volume command, not a power off.
        val other = session("A3201")
        assertTrue(other.groups.none { it.key == PowerActions.GROUP })
        assertNull(other.change(SettingChange.Press(SoundcoreMore.POWER_OFF)))
        assertEquals(0x0185, SoundcoreCommand.MAX_VOLUME)
    }

    @Test
    fun theV20iHasItsColourfulLights() {
        // On, brightness 5, off after 30 minutes, breathing, the app's default colour 00CBEB.
        val s = session("A3876", "colorful_lights" to hex(1, 5, 30, 1, 0x00, 0xCB, 0xEB))
        val lights = s.groups.first { it.key == SoundcoreMore.LIGHTS_GROUP }.settings
        assertEquals(true, (lights.first { it.key == SoundcoreMore.LIGHT } as Setting.Toggle).on)
        assertEquals("breathing", (lights.first { it.key == SoundcoreMore.LIGHT_MODE } as Setting.Choice).value)
        assertEquals(5, (lights.first { it.key == SoundcoreMore.LIGHT_BRIGHTNESS } as Setting.Level).value)
        assertEquals(30, (lights.first { it.key == SoundcoreMore.LIGHT_TIME } as Setting.Level).value)
        assertEquals("#00CBEB", (lights.first { it.key == SoundcoreMore.LIGHT_COLOUR } as Setting.Text).value)
        assertEquals(SoundcoreCommand.A3876_LIGHT_BRIGHTNESS to listOf(8), sent(s.change(SettingChange.Level(SoundcoreMore.LIGHT_BRIGHTNESS, 8))))
        assertEquals(0x0E82, SoundcoreCommand.A3876_LIGHT_BRIGHTNESS)
        assertEquals(SoundcoreCommand.A3876_LIGHT_TIME to listOf(60), sent(s.change(SettingChange.Level(SoundcoreMore.LIGHT_TIME, 60))))
        assertEquals(SoundcoreCommand.A3876_LIGHT_MODE to listOf(2), sent(s.change(SettingChange.Choice(SoundcoreMore.LIGHT_MODE, "flash"))))
        assertEquals(SoundcoreCommand.A3876_LIGHT_COLOUR to listOf(255, 128, 0), sent(s.change(SettingChange.Choice(SoundcoreMore.LIGHT_COLOUR, "#FF8000"))))
        assertEquals(SoundcoreCommand.A3876_LIGHT_SWITCH to listOf(0), sent(s.change(SettingChange.Toggle(SoundcoreMore.LIGHT, false))))
        assertNull(s.change(SettingChange.Level(SoundcoreMore.LIGHT_BRIGHTNESS, 11)))
        assertNull(s.change(SettingChange.Level(SoundcoreMore.LIGHT_TIME, 121)))
        assertNull(s.change(SettingChange.Choice(SoundcoreMore.LIGHT_COLOUR, "red")))
        // The writes show on screen at once.
        val after = s.groups.first { it.key == SoundcoreMore.LIGHTS_GROUP }.settings
        assertEquals("flash", (after.first { it.key == SoundcoreMore.LIGHT_MODE } as Setting.Choice).value)
        assertEquals("#FF8000", (after.first { it.key == SoundcoreMore.LIGHT_COLOUR } as Setting.Text).value)
    }

    @Test
    fun inMusicModeTheV20iLocksBrightnessAndColour() {
        val s = session("A3876", "colorful_lights" to hex(1, 5, 30, 3, 0, 0xCB, 0xEB))
        val brightness = s.groups.first { it.key == SoundcoreMore.LIGHTS_GROUP }.settings.first { it.key == SoundcoreMore.LIGHT_BRIGHTNESS } as Setting.Level
        assertFalse(brightness.enabled)
        assertNull(s.change(SettingChange.Level(SoundcoreMore.LIGHT_BRIGHTNESS, 3)))
        assertNull(s.change(SettingChange.Choice(SoundcoreMore.LIGHT_COLOUR, "#112233")))
        assertNotNull(s.change(SettingChange.Choice(SoundcoreMore.LIGHT_MODE, "on")))
    }

    @Test
    fun theSleepA30sAutoStopTimerIsReadAndWritten() {
        val s = session("D1301")
        val asks = s.requestLists().map { (it[5].toInt() and 0xFF) shl 8 or (it[6].toInt() and 0xFF) }
        assertTrue(SoundcoreCommand.SLEEP_TIMER in asks, "15 03 is asked for with the lists")
        assertTrue(rows(s).none { it.key == SoundcoreAutoStop.TOGGLE }, "nothing is shown before the earbuds answer")
        // On, 45 minutes, the byte kept for the switch to sleep sounds 1, 100 seconds left.
        assertTrue(s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_TIMER, hex(1, 45, 0, 1, 100, 0, 0, 0))))
        val shown = rows(s)
        assertEquals(true, (shown.first { it.key == SoundcoreAutoStop.TOGGLE } as Setting.Toggle).on)
        assertEquals(45, (shown.first { it.key == SoundcoreAutoStop.MINUTES } as Setting.Level).value)
        // The write is the first four bytes, the last as it was read (OpenSCQ30 `set_auto_stop_timer`).
        assertEquals(SoundcoreCommand.SET_SLEEP_TIMER to listOf(1, 90, 0, 1), sent(s.change(SettingChange.Level(SoundcoreAutoStop.MINUTES, 90))))
        assertEquals(SoundcoreCommand.SET_SLEEP_TIMER to listOf(0, 90, 0, 1), sent(s.change(SettingChange.Toggle(SoundcoreAutoStop.TOGGLE, false))))
        // Off, the minutes cannot be moved; turning it on again keeps them.
        assertNull(s.change(SettingChange.Level(SoundcoreAutoStop.MINUTES, 10)))
        assertEquals(SoundcoreCommand.SET_SLEEP_TIMER to listOf(1, 90, 0, 1), sent(s.change(SettingChange.Toggle(SoundcoreAutoStop.TOGGLE, true))))
        assertNull(s.change(SettingChange.Level(SoundcoreAutoStop.MINUTES, 241)))
        // Without minutes held it starts from the dialog's 30.
        val fresh = session("D1301")
        fresh.receive(SoundcorePacket(SoundcoreCommand.SLEEP_TIMER, hex(0, 0, 0, 0, 0, 0, 0, 0)))
        assertEquals(SoundcoreCommand.SET_SLEEP_TIMER to listOf(1, 30, 0, 0), sent(fresh.change(SettingChange.Toggle(SoundcoreAutoStop.TOGGLE, true))))
        // The A20's timer is a field of its state, not this reply.
        assertTrue(SoundcoreSession("A6611").requestLists().none { (it[5].toInt() and 0xFF) == 0x15 })
    }

    @Test
    fun theSleepA20PlaysChoosesAndSetsTheVolumeOfItsSounds() {
        val s = session("A6611", "sleep_volume" to hex(40), "smart_music_index" to hex(1))
        // Two sounds, slot 0 and slot 1; slot 1 is chosen and plays.
        val list = hex(2, 0, 8, 7, 6, 5, 4, 3, 2, 1, 1, 1, 5, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1)
        assertTrue(s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_SOUND_LIST, list)))
        val sounds = s.groups.first { it.key == "sc_sleep_sounds" }.settings
        val play = sounds.first { it.key == "sc_sleep_play" } as Setting.Choice
        assertEquals("2", play.value)
        assertEquals(listOf("off", "1", "2"), play.options)
        assertEquals(40, (sounds.first { it.key == "sc_sleep_volume" } as Setting.Level).value)
        assertEquals("2", (sounds.first { it.key == "sc_smart_switch_sound" } as Setting.Choice).value)
        assertEquals(SoundcoreCommand.SLEEP_SOUND_PLAY to listOf(0, 1), sent(s.change(SettingChange.Choice("sc_sleep_play", "1"))))
        assertEquals(0x1302, SoundcoreCommand.SLEEP_SOUND_PLAY)
        assertEquals(SoundcoreCommand.SLEEP_SOUND_PLAY to listOf(0, 0), sent(s.change(SettingChange.Choice("sc_sleep_play", "off"))))
        assertEquals(SoundcoreCommand.SLEEP_SOUND_VOLUME to listOf(75), sent(s.change(SettingChange.Level("sc_sleep_volume", 75))))
        assertEquals(0x1305, SoundcoreCommand.SLEEP_SOUND_VOLUME)
        assertEquals(SoundcoreCommand.SMART_SWITCH_SOUND to listOf(0), sent(s.change(SettingChange.Choice("sc_smart_switch_sound", "1"))))
        assertEquals(0x1587, SoundcoreCommand.SMART_SWITCH_SOUND)
        assertNull(s.change(SettingChange.Choice("sc_sleep_play", "9")))
        assertNull(s.change(SettingChange.Level("sc_sleep_volume", 101)))
        // The volume and the chosen sound show at once, the earbuds' next list confirms.
        val after = s.groups.first { it.key == "sc_sleep_sounds" }.settings
        assertEquals(75, (after.first { it.key == "sc_sleep_volume" } as Setting.Level).value)
        assertEquals("1", (after.first { it.key == "sc_smart_switch_sound" } as Setting.Choice).value)
    }

    @Test
    fun theSleepA30HasTheVolumeButNoSmartSwitchSound() {
        val s = session("D1301", "sleep_volume" to hex(60))
        s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_SOUND_LIST, hex(1, 0, 8, 7, 6, 5, 4, 3, 2, 1, 1, 0, 0)))
        val sounds = s.groups.first { it.key == "sc_sleep_sounds" }.settings
        assertEquals("off", (sounds.first { it.key == "sc_sleep_play" } as Setting.Choice).value)
        assertEquals(60, (sounds.first { it.key == "sc_sleep_volume" } as Setting.Level).value)
        assertTrue(sounds.none { it.key == "sc_smart_switch_sound" })
    }

    @Test
    fun theSleepEarbuds4KeepUpToSevenAlarmsOfTheA30sRecord() {
        for (model in listOf("D1302", "D1303")) {
            val layout = SoundcoreLayout.of(model)!!
            assertTrue(SoundcoreAlarms.FEATURE in layout.features, model)
            val s = SoundcoreSession(model)
            // A state of one record is enough for the rows to show.
            assertTrue(s.receive(SoundcorePacket(SoundcoreCommand.STATE, hex(1, 1, 0))), model)
            val asks = s.requestLists().map { (it[5].toInt() and 0xFF) shl 8 or (it[6].toInt() and 0xFF) }
            assertTrue(SoundcoreCommand.SLEEP_ALARMS in asks, model)
            // Six alarms of eight bytes each: slots 0 to 5, so a seventh can be added, where the A30 stops at five.
            s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_ALARMS, ByteArray(6 * 8) { i -> if (i % 8 == 0) (i / 8).toByte() else 0 }))
            assertTrue(s.groups.first { it.key == SoundcoreAlarms.GROUP }.settings.any { it.key == SoundcoreAlarms.NEW }, model)
            s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_ALARMS, ByteArray(7 * 8) { i -> if (i % 8 == 0) (i / 8).toByte() else 0 }))
            assertTrue(s.groups.first { it.key == SoundcoreAlarms.GROUP }.settings.none { it.key == SoundcoreAlarms.NEW }, model)
            // The tunes are the A30's and the snooze is off, 5 or 10 minutes.
            s.receive(SoundcorePacket(SoundcoreCommand.SLEEP_ALARMS, hex(0, 1, 0xD1, 0x01, 0x00, 0x01, 50, 5)))
            s.change(SettingChange.Press("sc_alarm_edit_0_07:45"))
            val editor = s.groups.first { it.key == SoundcoreAlarms.EDITOR }.settings
            assertEquals("glow", (editor.first { it.key == SoundcoreAlarms.TUNE } as Setting.Choice).value, model)
            assertEquals(listOf("0", "5", "10"), (editor.first { it.key == SoundcoreAlarms.SNOOZE } as Setting.Choice).options, model)
            assertArrayEquals(hex(0, 1, 0xD1, 0x01, 0x00, 0x01, 50, 5), s.change(SettingChange.Press(SoundcoreAlarms.SAVE))!!.single().body, model)
        }
    }

    @Test
    fun theR50iOpensItsOwnServiceWhenThePhoneListsNone() {
        val r50 = SoundcoreModels.identify("Soundcore R50i", listOf("00001101-0000-1000-8000-00805f9b34fb"))!!
        assertEquals("A3949", r50.model)
        assertEquals("0cf12d31-fac3-4553-bd80-d6832e7b394b", r50.service)
        // What the phone lists wins, and the P20i and P25i go on as they did.
        assertEquals("0cf12d31-fac3-4553-bd80-d6832e7b394b", SoundcoreModels.identify("R50i", listOf("0cf12d31-fac3-4553-bd80-d6832e7b394b"))!!.service)
        assertNull(SoundcoreModels.identify("Soundcore P20i", emptyList())!!.service)
        assertNull(SoundcoreModels.identify("Soundcore P25i", emptyList())!!.service)
    }
}
