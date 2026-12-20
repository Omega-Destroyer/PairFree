package io.github.omegadestroyer.pairfree.protocol.oneplus

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * realme Link 5.8.811.2814's tables on the OPOv1 session (docs/oneplus/PROTOCOL.md section 14). The frames expected here are the bytes the app's
 * own code builds (`TLHeadsetConnectionImp.O5`, `ParamsConverter.A`, `SetCommandManager.l`), read from its decompiled code; no realme earbuds have been tried.
 */
class OneplusRealmeTest {
    private fun parsed(bytes: ByteArray) = OneplusParser().feed(bytes).single()

    private fun reply(command: Int, vararg payload: Int) = OneplusPacket(command or 0x8000, 0, ByteArray(payload.size) { payload[it].toByte() }).bytes()

    private fun hex(p: OneplusPacket) = "%04x".format(p.command) to p.payload.joinToString("") { "%02x".format(it) }

    private fun session(name: String) = OneplusSession(OneplusModels.fromName(name)).also { assertNotNull(it.model) }

    private fun rows(s: OneplusSession) = s.groups.flatMap { it.settings }

    @Test
    fun theModelsComeFromTheAppsConfigsWithTheirIdsAndServices() {
        val air5 = OneplusModels.fromName("realme Buds Air 5 Pro")!!
        assertEquals("061C12", air5.id)
        assertEquals("realme", air5.brand)
        assertTrue(air5.realme)
        assertFalse(air5.selfService)
        assertEquals(listOf(100, 170, 400, 4300, 9500, 12000), air5.customFrequencies)
        assertEquals(listOf(0 to "Nature Balance", 1 to "Bass Boost", 2 to "Clear Vocals", 3 to "Clear Bass"), air5.presets.map { it.index to it.name })
        assertTrue(OneplusModels.fromName("realme Buds T110")!!.selfService)
        assertTrue(OneplusModels.fromName("DIZO Buds Z Power")!!.selfService)
        assertEquals(2, OneplusModels.fromName("realme Buds Air 3S")!!.noiseWriteType)
    }

    @Test
    fun noiseModesAreWrittenAsTheAppsValuesAndTheStartSendsItsOwnReads() {
        val s = session("realme Buds Air 5 Pro")
        val sent = s.start().map { parsed(it) }
        assertEquals("9a07", hex(sent.first { it.command == 0x0102 }).second)
        assertEquals(15, sent.first { it.command == 0x0108 }.payload.size)
        s.receive(reply(0x010C, 0, 1, 1, 0x01))
        // realme Link's O5: the app's noise cancelling (1) is 0x08, normal (2) 0x01, transparency (4) 0x02, light (8) 0x04, medium (16) 0x10, smart (32) 0x20.
        fun write(change: SettingChange) = hex(parsed(s.change(change)!!.single()))
        assertEquals("0404" to "010108", write(SettingChange.Choice(OneplusSession.MODE_KEY, "noise_cancelling")))
        assertEquals("0404" to "010101", write(SettingChange.Choice(OneplusSession.MODE_KEY, "off")))
        assertEquals("0404" to "010102", write(SettingChange.Choice(OneplusSession.MODE_KEY, "transparency")))
        s.receive(reply(0x010C, 0, 1, 1, 0x08))
        assertEquals("0404" to "010104", write(SettingChange.Choice(OneplusSession.STRENGTH_KEY, "light")))
        assertEquals("0404" to "010110", write(SettingChange.Choice(OneplusSession.STRENGTH_KEY, "moderate")))
        assertEquals("0404" to "010120", write(SettingChange.Choice(OneplusSession.STRENGTH_KEY, "smart")))
        assertEquals("0404" to "010108", write(SettingChange.Choice(OneplusSession.STRENGTH_KEY, "strong")))
    }

    @Test
    fun theBudsAir3HasTheAppsStrongAndWeakNoiseLevels() {
        // IotHeadsetManager.D lists the levels as the app's 1 (strong) and 8 (weak); TLHeadsetConnectionImp.O5 writes them as the wire values 0x08 and 0x04.
        val s = session("realme Buds Air 3")
        s.start()
        s.receive(reply(0x010C, 0, 1, 1, 0x08))
        fun write(change: SettingChange) = hex(parsed(s.change(change)!!.single()))
        val row = rows(s).filterIsInstance<Setting.Choice>().first { it.key == OneplusSession.STRENGTH_KEY }
        assertEquals(listOf("strong", "light"), row.options)
        assertEquals("strong", row.value)
        assertEquals("0404" to "010104", write(SettingChange.Choice(OneplusSession.STRENGTH_KEY, "light")))
        assertEquals("0404" to "010108", write(SettingChange.Choice(OneplusSession.STRENGTH_KEY, "strong")))
    }

    @Test
    fun touchKeysAreWrittenWithTheAppsFunctionBytes() {
        val s = session("realme Buds Air 5 Pro")
        s.start()
        // Left earbud (type 1, button 1): double (2) is play or pause (1); right earbud (type 2): hold (4) is the noise control cycle (8).
        s.receive(reply(0x0108, 0, 2, 1, 1, 2, 1, 2, 1, 4, 8))
        val left = s.groups.flatMap { it.settings }.first { it.key == "touch_double_left" } as Setting.Choice
        assertEquals("play_pause", left.value)
        assertTrue(listOf("play_pause", "next", "voice_assistant", "none").all { it in left.options })
        val frames = s.change(SettingChange.Choice("touch_double_left", "next"))!!
        assertEquals("0401" to "01010102" + "06", hex(parsed(frames[0])).let { it.first to it.second })
        assertEquals(0x0108, parsed(frames[1]).command)
        val right = s.change(SettingChange.Choice("touch_hold_right", "voice_assistant"))!!
        assertEquals("0401" to "0102010403", hex(parsed(right[0])))
    }

    @Test
    fun bassIsReadAndWrittenAsTheAppsOwnLayouts() {
        val single = session("realme Buds Air 5 Pro")
        assertTrue(single.start().map { parsed(it).command }.contains(0x0124))
        single.receive(reply(0x0124, 0, 0, 6, 2))
        val level = rows(single).first { it.key == OneplusSession.BASS_PREFIX + 0 } as Setting.Level
        assertEquals(2, level.value)
        assertEquals("041b" to "000605", hex(parsed(single.change(SettingChange.Level(level.key, 5))!!.single())))
        val bands = session("realme Buds Air7")
        assertTrue(bands.start().map { parsed(it).command }.contains(0x012C))
        bands.receive(reply(0x012C, 0, 3, 0, 6, 1, 1, 0, 6, 2, 2, 0, 6, 3, 3))
        assertEquals(listOf(1, 2, 3), rows(bands).filterIsInstance<Setting.Level>().filter { it.key.startsWith(OneplusSession.BASS_PREFIX) }.map { it.value })
        assertEquals("041b" to "00060402", hex(parsed(bands.change(SettingChange.Level(OneplusSession.BASS_PREFIX + 2, 4))!!.single())))
    }

    @Test
    fun theVolumeEnhancerAndTheSwitchesUseTheAppsFeatureIds() {
        val s = session("realme Buds Air 5 Pro")
        val sent = s.start().map { parsed(it) }
        val asked = sent.first { it.command == 0x010D }.payload.drop(1).map { it.toInt() }
        assertTrue(asked.containsAll(listOf(4, 8, 9, 11, 12, 17, 24, 26, 27, 6)))
        s.receive(reply(0x0110, 0, 1))
        assertEquals("0407" to "00", hex(parsed(s.change(SettingChange.Toggle(OneplusSession.ENHANCER_KEY, false))!!.single())))
        s.receive(reply(0x010D, 0, 1, 26, 0))
        assertEquals("0403" to "1a01", hex(parsed(s.change(SettingChange.Toggle("op_sw_26", true))!!.single())))
    }

    @Test
    fun thePersonalisedNoiseTestIsStartedAppliedAndCancelledWithCommand0412() {
        val s = session("realme Buds Air 5 Pro")
        val sent = s.start().map { parsed(it) }
        assertEquals("011a", "%04x".format(sent.first { it.command == 0x011A }.command))
        assertTrue(s.groups.none { it.key == "oneplus_personal_noise" })
        // 011A answers whether the earbuds keep a profile: status, 1
        s.receive(reply(0x011A, 0, 1))
        fun rows() = s.groups.single { it.key == "oneplus_personal_noise" }.settings.map { it.key }
        assertEquals(listOf(OneplusSession.PERSONAL_TEST_KEY, OneplusSession.PERSONAL_APPLY_KEY), rows())
        assertEquals("0412" to "02", hex(parsed(s.change(SettingChange.Press(OneplusSession.PERSONAL_APPLY_KEY))!!.single())))
        assertEquals("0412" to "01", hex(parsed(s.change(SettingChange.Press(OneplusSession.PERSONAL_TEST_KEY))!!.single())))
        // while the test runs, only cancelling is offered; a second start is refused
        assertEquals(listOf(OneplusSession.PERSONAL_TEST_KEY, OneplusSession.PERSONAL_CANCEL_KEY), rows())
        assertNull(s.change(SettingChange.Press(OneplusSession.PERSONAL_TEST_KEY)))
        assertEquals("0412" to "03", hex(parsed(s.change(SettingChange.Press(OneplusSession.PERSONAL_CANCEL_KEY))!!.single())))
        // event 11 ends the test: 2 is a fit that is not snug
        s.change(SettingChange.Press(OneplusSession.PERSONAL_TEST_KEY))
        s.receive(OneplusPacket(0x0204, 0, byteArrayOf(11, 2)).bytes())
        val result = s.groups.single { it.key == "oneplus_personal_noise" }.settings.filterIsInstance<Setting.Information>().single()
        assertEquals("fit", result.value)
        // the HeyMelody models have none of it
        val oneplus = OneplusSession(OneplusModels.byId("062014"))
        oneplus.start()
        oneplus.receive(reply(0x011A, 0, 1))
        assertTrue(oneplus.groups.none { it.key == "oneplus_personal_noise" })
        assertNull(oneplus.change(SettingChange.Press(OneplusSession.PERSONAL_TEST_KEY)))
    }

    /** Issue #434: a realme Buds T200 pushes its noise mode as `03 01 bitmap`, without the type byte. */
    @Test fun aNoisePushWithoutTheTypeByteIsTheCurrentMode() {
        val s = OneplusSession(OneplusModels.byId("065452"))
        assertNotNull(s.model)
        s.receive(reply(0x010C, 0, 1, 1, 0x01))
        val off = s.state.values[Command.ANC_MODE]
        s.receive(OneplusPacket(0x0204, 0xFF, byteArrayOf(3, 1, 0x08)).bytes())
        val cancelling = s.state.values[Command.ANC_MODE]
        assertNotEquals(off, cancelling)
        s.receive(OneplusPacket(0x0204, 0xFF, byteArrayOf(3, 1, 0x01)).bytes())
        assertEquals(off, s.state.values[Command.ANC_MODE])
    }
}
