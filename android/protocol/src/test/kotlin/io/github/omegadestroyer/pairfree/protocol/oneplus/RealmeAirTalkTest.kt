package io.github.omegadestroyer.pairfree.protocol.oneplus

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * realme Buds Air and Air Neo over Airoha's RACE (docs/oneplus/PROTOCOL.md section 15). The expected bytes are what realme Link 5.8.811's `headset/ld` package
 * and the Airoha SDK classes under it build (`MmiStageSetKeyActionToRam`, `RaceCmdRelayPass`, `MmiStageSetGameMode`, `PeqStageSetInternalIndexToRam`,
 * `SettingsConverter`), read from its decompiled code; no realme earbuds have been tried.
 */
class RealmeAirTalkTest {
    private val neo = OneplusModels.fromName("realme Buds Air Neo")!!
    private val air = OneplusModels.fromName("realme Buds Air")!!

    private fun frame(type: Int, id: Int, vararg payload: Int): ByteArray {
        val n = payload.size + 2
        return byteArrayOf(5, type.toByte(), n.toByte(), (n shr 8).toByte(), id.toByte(), (id shr 8).toByte()) + ByteArray(payload.size) { payload[it].toByte() }
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02X".format(it) }

    private fun hexBytes(text: String) = text.chunked(2).map { it.toInt(16) }.toIntArray()

    private val rightKeys = "05" + "00530008000000" + "06" + "005B0008000000" + "01" + "000000FFFFFFFF"
    private val leftKeys = "05" + "005A0008000000" + "06" + "00530008000000" + "01" + "00330008000001"

    /** A talk after the earbuds answered the opening reads: the phone is on the right earbud, the left one is the partner. */
    private fun opened(model: OneplusModel = neo): RealmeAirTalk {
        val talk = RealmeAirTalk(model)
        talk.feed(frame(0x5B, 0x0A00, 0x02, 0x00, 0x00, 0x02))
        talk.feed(frame(0x5B, 0x0D00, 0x05, 0x01))
        talk.feed(frame(0x5D, 0x0A0B, *hexBytes(rightKeys)))
        val inner = frame(0x5D, 0x0A0B, *hexBytes(leftKeys))
        talk.feed(frame(0x5D, 0x0D01, 0x05, 0x01, *inner.map { it.toInt() and 255 }.toIntArray()))
        return talk
    }

    @Test
    fun onlyTheTwoRealmeNamesAreTheAirohaModels() {
        assertTrue(air.airoha)
        assertTrue(neo.airoha)
        assertEquals(air, OneplusModels.fromName("realme Buds Air-GFP"))
        // a longer name stays with the models whose names it holds, and an unknown one is not taken for the short name
        assertFalse(OneplusModels.fromName("realme Buds Air 3")!!.airoha)
        assertNull(OneplusModels.fromName("realme Buds Air 99")?.takeIf { it.airoha })
        assertTrue(neo.gameMode && neo.dynamicBass && neo.volumeEnhancer)
        assertFalse(air.gameMode || air.dynamicBass || air.volumeEnhancer)
    }

    @Test
    fun theOpeningReadsAreTheOnesTheAppSends() {
        val talk = RealmeAirTalk(neo)
        assertEquals(
            listOf(
                "055A0600000AB5F2E803", // NV key F2B5, 1000 bytes: which earbud the phone talks to
                "055A0200000D", // the other earbud
                "055A04000109" + "0600", // game mode (module 6)
                "055A02001116", // PEQ index
                "055A0300D60C00", // battery of this earbud
                "055A02000B0A", // key records
            ),
            talk.start().map { hex(it.bytes()) },
        )
        // the plain Air has no game mode and no PEQ index to read
        assertEquals(
            listOf("055A0600000AB5F2E803", "055A0200000D", "055A0300D60C00", "055A02000B0A"),
            RealmeAirTalk(air).start().map { hex(it.bytes()) },
        )
        assertTrue(talk.start().all(talk::allowed))
    }

    @Test
    fun theKeyRecordsOfBothEarbudsAreReadAndTheOtherOneGoesThroughTheRelay() {
        val talk = RealmeAirTalk(neo)
        talk.feed(frame(0x5B, 0x0A00, 0x02, 0x00, 0x00, 0x02))
        val changed = talk.feed(frame(0x5B, 0x0D00, 0x05, 0x01)).changed
        assertTrue(changed)
        // the partner is there: its key records and battery are asked through the relay (RaceCmdRelayPass: address, then the whole packet)
        assertEquals(
            listOf("055A0A00010D0501055A02000B0A", "055A0B00010D0501055A0300D60C00"),
            talk.takeOutbox().map { hex(it.bytes()) },
        )
    }

    @Test
    fun theTouchRowsFollowTheRecordsAndTheSideOfTheAgent() {
        val talk = opened()
        val groups = talk.groups.associateBy { it.key }
        val left = groups.getValue("touch_left").settings.associateBy { it.key }
        val right = groups.getValue("touch_right").settings.associateBy { it.key }
        assertEquals("next", (left.getValue("touch_double_left") as Setting.Choice).value)
        assertEquals("play_pause", (left.getValue("touch_triple_left") as Setting.Choice).value)
        assertEquals("voice_assistant", (left.getValue("touch_hold_left") as Setting.Choice).value)
        assertEquals("play_pause", (right.getValue("touch_double_right") as Setting.Choice).value)
        assertEquals("previous", (right.getValue("touch_triple_right") as Setting.Choice).value)
        assertEquals("none", (right.getValue("touch_hold_right") as Setting.Choice).value)
        assertEquals(listOf("play_pause", "next", "previous", "voice_assistant", "none"), (left.getValue("touch_hold_left") as Setting.Choice).options)
    }

    @Test
    fun aKeyOfTheEarbudTheAgentIsIsWrittenDirectlyAndTheOtherOneThroughTheRelay() {
        val talk = opened()
        // the right earbud is the agent: records in the order 05, 06, 01, as the app writes them
        val direct = talk.change(SettingChange.Choice("touch_hold_right", "next"))!!.single()
        assertEquals("055A1A000A0A" + "05" + "00530008000000" + "06" + "005B0008000000" + "01" + "005A0008000000", hex(direct.bytes()))
        assertTrue(talk.allowed(direct))
        assertEquals(listOf("055A02000B0A"), talk.takeReadBacks().map { hex(it.bytes()) })
        // the left one is reached through the relay (type 5, id 1 from the reply of 0D00)
        val relayed = talk.change(SettingChange.Choice("touch_double_left", "previous"))!!.single()
        assertEquals(
            "055A2200010D" + "0501" + "055A1A000A0A" + "05" + "005B0008000000" + "06" + "00530008000000" + "01" + "00330008000001",
            hex(relayed.bytes()),
        )
        assertTrue(talk.allowed(relayed))
        assertEquals(listOf("055A0A00010D0501055A02000B0A"), talk.takeReadBacks().map { hex(it.bytes()) })
    }

    @Test
    fun aGuessedKeyRecordOrAnUnknownFunctionIsNotSent() {
        val talk = opened()
        assertNull(talk.change(SettingChange.Choice("touch_hold_right", "volume_up")))
        assertNull(talk.change(SettingChange.Choice("touch_tap_right", "next")))
        val odd = RacePacket(RealmeAirTalk.KEYS_WRITE, hexBytes("05" + "00530008000000" + "06" + "005B0008000000" + "01" + "009900080000AA").let { ints -> ByteArray(ints.size) { ints[it].toByte() } })
        assertFalse(talk.allowed(odd))
        // firmware, factory reset and anything else of the SDK are not on the list
        assertFalse(talk.allowed(RacePacket.of(0x1C07)))
        assertFalse(talk.allowed(RacePacket.of(0x0A01, 1, 2)))
        assertFalse(talk.allowed(RacePacket.of(0x1C00, 0)))
    }

    @Test
    fun gameModeIsReadWithTheMmiModuleAndWrittenWithTheKeyCommand() {
        val talk = opened()
        assertTrue(talk.groups.none { it.settings.any { s -> s.key == "game_mode" } })
        // the reply holds the module (06 00), the status and the state: 1 is on
        assertTrue(talk.feed(frame(0x5B, 0x0901, 0x06, 0x00, 0x00, 0x01)).changed)
        assertEquals(true, talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Toggle>().single { it.key == "game_mode" }.on)
        val off = talk.change(SettingChange.Toggle("game_mode", false))!!.single()
        assertEquals("055A040001" + "11" + "A500", hex(off.bytes()))
        assertEquals("055A040001" + "11" + "A400", hex(talk.change(SettingChange.Toggle("game_mode", true))!!.single().bytes()))
        assertTrue(talk.allowed(off))
        assertEquals(listOf("055A04000109" + "0600"), talk.takeReadBacks().map { hex(it.bytes()) })
    }

    @Test
    fun theTwoSoundSwitchesAreOnePeqIndex() {
        val talk = opened()
        assertNull(talk.change(SettingChange.Toggle(RealmeAirTalk.DYNAMIC_KEY, true)))
        // 4: both on (OnGetInternalIndex)
        assertTrue(talk.feed(frame(0x5B, 0x1611, 0x04)).changed)
        val switches = talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Toggle>().associate { it.key to it.on }
        assertEquals(true, switches[RealmeAirTalk.DYNAMIC_KEY])
        assertEquals(true, switches[RealmeAirTalk.ENHANCER_KEY])
        assertEquals("055A0300" + "1115" + "02", hex(talk.change(SettingChange.Toggle(RealmeAirTalk.DYNAMIC_KEY, false))!!.single().bytes()))
        assertEquals(3, RealmeAirTalk.peqIndexFor(dynamic = true, volume = false))
        assertEquals(2, RealmeAirTalk.peqIndexFor(dynamic = false, volume = true))
        assertEquals(1, RealmeAirTalk.peqIndexFor(dynamic = false, volume = false))
        assertEquals(4, RealmeAirTalk.peqIndexFor(dynamic = true, volume = true))
        // the plain Air has neither switch nor game mode
        val plain = RealmeAirTalk(air)
        plain.feed(frame(0x5B, 0x1611, 0x04))
        assertTrue(plain.groups.none { it.key == "oneplus_bass" || it.key == "oneplus_enhancer" })
        assertFalse(plain.allowed(RacePacket.of(RealmeAirTalk.PEQ_WRITE, 2)))
    }

    @Test
    fun batteryOfEachEarbudComesFromTheSideTheAgentIs() {
        val talk = opened()
        assertTrue(talk.feed(frame(0x5D, 0x0CD6, 0x00, 0x00, 85)).changed)
        val inner = frame(0x5D, 0x0CD6, 0x00, 0x01, 60)
        assertTrue(talk.feed(frame(0x5D, 0x0D01, 0x05, 0x01, *inner.map { it.toInt() and 255 }.toIntArray())).changed)
        assertEquals(85, talk.state.batteryRight)
        assertEquals(60, talk.state.batteryLeft)
        assertNotNull(talk.poll().firstOrNull { it.id == RealmeAirTalk.RELAY })
    }
}
