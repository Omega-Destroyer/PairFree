package io.github.omegadestroyer.pairfree.protocol.epos

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.sennheiser.NautilusPacket
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EposTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun text(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** The packets the app's own library built for these commands (run in the research harness; docs/epos/PROTOCOL.md). */
    private val fromTheLibrary = listOf(
        Triple(EposCommands.GET_ADAPTIVE_NOISE_CANCELATION_STATE, intArrayOf(), "ebfe0100010000000400800017000400"),
        Triple(EposCommands.GET_SW_VERSION, intArrayOf(), "ebfe0100010000000400f80001000300"),
        Triple(EposCommands.GET_BATTERY_PERCENT, intArrayOf(), "ebfe0100010000000400a50012000300"),
        Triple(EposCommands.GET_LEVEL_AND_STATE, intArrayOf(), "ebfe0100010000000400db0012000500"),
        Triple(EposCommands.SET_PRESET, intArrayOf(4), "ebfe010001000000060084000a0007000400"),
        Triple(EposCommands.SET_SIDE_TONE_GAIN, intArrayOf(200), "ebfe01000100000006007d000a000b00c800"),
        Triple(EposCommands.ANC_SET_MODE_EX, intArrayOf(3), "ebfe0100010000000600640017001f000300"),
        Triple(EposCommands.SET_AUTO_POWER_OFF_TIMER_VALUE, intArrayOf(1800), "ebfe0100010000000600e300010021000807"),
        Triple(EposCommands.CONFIGURE_MMI, intArrayOf(2, 1), "ebfe0100010000000a00ac000800ef000a0002000100"),
        Triple(EposCommands.SET_EQ_MODE, intArrayOf(4, 2), "ebfe0100010000000a00c2000a00ff00070004000200"),
        Triple(EposCommands.GET_DLC, intArrayOf(4), "ebfe010001000000080002000a00ff000a000400"),
        Triple(EposCommands.CONFIGURE_BOOM_ARM_MMI_ACTION, intArrayOf(1, 1), "ebfe01000100000008001c0008001d0001000100"),
    )

    @Test
    fun packetsAreTheLibrarys() {
        for ((key, params, packet) in fromTheLibrary) assertEquals(packet, text(EposFrame.packet(key, *params)), "key $key")
    }

    /** The app escapes `2A` and `3F` and puts one delimiter after the packet. */
    @Test
    fun framingEscapesAndEndsWithTheDelimiter() {
        assertArrayEquals(hex("3f2f003f3f012a"), EposFrame.escape(hex("2a003f01")))
    }

    /** A packet as a headset would answer: the request's header and the numbers. */
    private fun reply(key: Int, vararg words: Int): ByteArray = EposFrame.of(key, *words)

    @Test
    fun parserTakesPacketsWithAndWithoutDelimiters() {
        val a = EposFrame.packet(EposCommands.GET_BATTERY_PERCENT, 80)
        val b = EposFrame.packet(EposCommands.GET_PRESET, 2)
        // Back to back with nothing between, in two reads, with noise before.
        val all = byteArrayOf(0x00, 0x11) + a + b
        val parser = EposParser()
        val got = parser.feed(all.copyOfRange(0, 5)) + parser.feed(all.copyOfRange(5, all.size))
        assertEquals(2, got.size)
        assertEquals(2, parser.feed(EposFrame.escape(a) + EposFrame.escape(b)).size)
        // A wrong checksum is dropped and the next packet still arrives.
        val bad = a.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertEquals(1, EposParser().feed(bad + b).size)
    }

    private fun session(name: String) = EposSession(EposModels.fromName(name))

    /** True when [message] is a packet of [key]'s header. */
    private fun isFor(message: ByteArray, key: Int): Boolean {
        val body = EposParser().feed(message).single()
        val header = EposFrame.header(key)
        return body.size >= header.size && header.indices.all { body[it] == header[it] }
    }

    private fun EposSession.answer(key: Int, vararg words: Int) {
        for (m in start()) {
            if (isFor(m, key)) {
                bytes(m)
                break
            }
        }
        feed(reply(key, *words))
    }

    private fun EposSession.row(key: String): Setting? = groups.flatMap { it.settings }.firstOrNull { it.key == key }

    @Test
    fun everyMessageItSendsIsAllowedAndNothingElse() {
        for (model in EposModels.ALL + listOf(null)) {
            val s = EposSession(model)
            for (m in s.start()) assertTrue(s.allowed(m), "${model?.identifier}: ${text(m)}")
        }
        val s = session("EPOS IMPACT 1060 ANC")
        // Factory reset, production reset, the pairing list and firmware update are never sent.
        for (key in EposNeverSend.KEYS) {
            assertFalse(s.allowed(EposFrame.of(key)), "key $key")
            assertFalse(s.allowed(EposFrame.of(key, 0)), "key $key")
        }
        assertTrue(EposNeverSend.KEYS.size >= 10)
        // The serial number (module 1, command 000B) and the display name (module 6, command 0051) are on the never-send list too.
        assertTrue(EposFrame.key(0x01, 0, 0x0B) in EposNeverSend.KEYS && EposFrame.key(0x06, 0, 0x51) in EposNeverSend.KEYS)
        assertFalse(s.allowed(EposFrame.of(EposCommands.SET_PRESET, 5)))
        assertFalse(s.allowed(EposFrame.of(EposCommands.SET_VP_LANGUAGE, 6)))
        assertFalse(s.allowed(EposFrame.of(EposCommands.SET_AUTO_POWER_OFF_TIMER_VALUE, 15)))
        assertFalse(s.allowed(EposFrame.of(EposCommands.CONFIGURE_MMI, 2, 3)))
        assertFalse(s.allowed(EposFrame.of(EposCommands.SET_VOICE_ASSISTANT_MODE, 1)))
    }

    @Test
    fun impact1060AncReadsNoiseAndShowsTheSharedModes() {
        val s = session("EPOS IMPACT 1060 ANC")
        s.answer(EposCommands.ANC_GET_MODE_EX, 1)
        s.answer(EposCommands.GET_ADAPTIVE_ANC_STATUS, 0)
        s.answer(EposCommands.ANC_GET_ADJUSTABLE_ANC_LEVEL, 2)
        s.answer(EposCommands.GET_ADJUSTABLE_HEAR_THROUGH_LEVEL, 0)
        assertEquals(1, (s.state.values[Command.ANC_MODE] as io.github.omegadestroyer.pairfree.protocol.Value.Number).value)
        assertEquals(listOf(0, 1, 2), s.state.noiseModeValues)
        assertEquals("high", (s.row(EposSession.KEY_ANC_LEVEL) as Setting.Choice).value)
        assertNull(s.row(EposSession.KEY_HT_LEVEL), "the TalkThrough level is TalkThrough's")
        val out = s.set(Command.ANC_MODE, 2)
        assertNotNull(out)
        assertEquals(text(EposFrame.of(EposCommands.ANC_SET_MODE_EX, 2)), text(out!!.single()))
        assertTrue(s.allowed(out.single()))
        for (m in s.takeReadBacks()) assertTrue(s.allowed(m))
        assertNull(s.set(Command.ANC_MODE, 3))
        // Now in TalkThrough: its level shows and the noise cancelling rows are gone.
        assertEquals("low", (s.row(EposSession.KEY_HT_LEVEL) as Setting.Choice).value)
        assertNull(s.row(EposSession.KEY_ANC_LEVEL))
        assertNull(s.row(EposSession.KEY_ADAPTIVE))
        // With adaptive on, the app greys the level: PairFree leaves it out.
        s.set(Command.ANC_MODE, 1)
        s.answer(EposCommands.GET_ADAPTIVE_ANC_STATUS, 1)
        assertNotNull(s.row(EposSession.KEY_ADAPTIVE))
        assertNull(s.row(EposSession.KEY_ANC_LEVEL))
    }

    @Test
    fun adapt660ShowsTheSwitchStateAndTheDirectorSettings() {
        val s = session("EPOS ADAPT 660")
        s.answer(EposCommands.GET_ADAPTIVE_NOISE_CANCELATION_STATE, 2)
        s.answer(EposCommands.GET_ADAPTIVE_NOISE_CANCELATION_LEVEL, 7)
        s.answer(EposCommands.GET_PRESET, 4)
        s.answer(EposCommands.GET_EQ_MODE, 2)
        s.answer(EposCommands.GET_DLC, 1)
        assertEquals("adaptive", (s.row(EposSession.KEY_NOISE_STATE) as Setting.Information).value)
        assertTrue((s.row(EposSession.KEY_NOISE_LEVEL) as Setting.Level).enabled)
        assertNull(s.set(Command.ANC_MODE, 0), "the headset's own switch sets it")
        assertEquals("rumble", (s.row(EposSession.KEY_BOOST) as Setting.Choice).value)
        val out = s.change(SettingChange.Choice(EposSession.KEY_BOOST, "voice_boost"))!!
        assertEquals(text(EposFrame.of(EposCommands.SET_EQ_MODE, 4, 3)), text(out.single()))
        // Outside the director preset they are gone and cannot be written.
        s.answer(EposCommands.GET_PRESET, 0)
        assertNull(s.row(EposSession.KEY_BOOST))
        assertNull(s.change(SettingChange.Toggle(EposSession.KEY_DLC, false)))
    }

    @Test
    fun theWearSwitchesAreToldApartByTheReadThatIsOut() {
        val s = session("EPOS IMPACT 1060")
        val reads = s.start().filter { isFor(it, EposCommands.CONFIGURE_MMI) }
        assertEquals(3, reads.size)
        // Answered one at a time, in the order they go out: answer call, mute, smart pause.
        for ((m, v) in reads.zip(listOf(1, 0, 1))) {
            s.bytes(m)
            s.feed(reply(EposCommands.CONFIGURE_MMI, v))
        }
        assertTrue((s.row(EposSession.KEY_ANSWER_WEAR) as Setting.Toggle).on)
        assertFalse((s.row(EposSession.KEY_MUTE_WEAR) as Setting.Toggle).on)
        assertTrue((s.row(EposSession.KEY_SMART_PAUSE) as Setting.Toggle).on)
        val out = s.change(SettingChange.Toggle(EposSession.KEY_MUTE_WEAR, true))!!
        assertEquals(text(EposFrame.of(EposCommands.CONFIGURE_MMI, 0, 1)), text(out.single()))
    }

    @Test
    fun e1ReadsItsBatteriesAndItsOwnPresets() {
        val s = session("EPOS ADAPT E1")
        s.answer(EposCommands.GET_LEVEL_AND_STATE, 4, 2, 3, 80, 0, 3, 1, 75, 0, 4, 2, 60, 0, 0, 0, 0, 0)
        s.answer(EposCommands.GET_PRESET, 1)
        s.answer(EposCommands.GET_AUDIO_PROMPTS_MODE, 5)
        assertEquals(80, s.state.batteryLeft)
        assertEquals(75, s.state.batteryRight)
        assertEquals(60, s.state.batteryCase)
        assertEquals("charging", (s.row(EposSession.KEY_CHARGING) as Setting.Information).value)
        assertEquals("voice", (s.row(EposSession.KEY_PRESET_E1) as Setting.Choice).value)
        assertNull(s.row(EposSession.KEY_PRESET))
        assertEquals(listOf("dnd", "voice_and_tones"), (s.row(EposSession.KEY_PROMPTS) as Setting.Choice).options)
    }

    @Test
    fun sidetoneFollowsTheAppsScale() {
        assertEquals(255, EposSession.rawOf(100))
        assertEquals(128, EposSession.rawOf(50))
        for (p in 0..100) assertEquals(p, EposSession.percentOf(EposSession.rawOf(p)), "at $p")
        val s = session("EPOS IMPACT 1060")
        s.answer(EposCommands.GET_SIDE_TONE_GAIN, 32768)
        assertFalse((s.row(EposSession.KEY_SIDETONE) as Setting.Level).enabled)
        assertNull(s.change(SettingChange.Level(EposSession.KEY_SIDETONE, 10)))
    }

    @Test
    fun noPromptsDuringCallsIsOnWhenTheHeadsetPlaysNone() {
        val s = session("EPOS IMPACT 1060")
        s.answer(EposCommands.GET_PRODUCT_SOUNDS_DURING_CALL_STATUS, 0)
        assertTrue((s.row(EposSession.KEY_NO_PROMPTS_IN_CALLS) as Setting.Toggle).on)
        val out = s.change(SettingChange.Toggle(EposSession.KEY_NO_PROMPTS_IN_CALLS, false))!!
        assertEquals(text(EposFrame.of(EposCommands.ENABLE_DISABLE_PRODUCT_SOUNDS_DURING_CALL, 1)), text(out.single()))
    }

    @Test
    fun autoOffTurnsTheTimerOnThenSetsIt() {
        val s = session("EPOS ADAPT 260")
        s.answer(EposCommands.GET_AUTO_POWER_OFF_TIMER_STATUS, 0)
        s.answer(EposCommands.GET_AUTO_POWER_OFF_TIMER_VALUE, 60)
        assertEquals("off", (s.row(EposSession.KEY_AUTO_OFF) as Setting.Choice).value)
        val out = s.change(SettingChange.Choice(EposSession.KEY_AUTO_OFF, "m120"))!!
        assertEquals(
            listOf(text(EposFrame.of(EposCommands.ENABLE_DISABLE_AUTO_POWER_OFF_TIMER, 1)), text(EposFrame.of(EposCommands.SET_AUTO_POWER_OFF_TIMER_VALUE, 120))),
            out.map { text(it) },
        )
    }

    /** Every read of the list goes out for at least one product, and each product's features name reads the session knows. */
    @Test
    fun productsAndReadsAgree() {
        // `language_more` picks the longer language list and reads nothing of its own.
        val known = EposSession.READS.flatMap { it.features }.toSet() + "language_more"
        for (m in EposModels.ALL) assertTrue(known.containsAll(m.features), "${m.identifier}: ${m.features - known}")
        for (r in EposSession.READS) assertTrue(EposModels.ALL.any { m -> r.features.any { it in m.features } }, r.id)
        assertEquals(22, EposModels.ALL.size)
        assertTrue(NautilusPacket.PREFIX.size == 8)
    }
}
