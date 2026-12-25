package io.github.omegadestroyer.pairfree.protocol.kz

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KzTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    private fun bytes(hex: String): ByteArray = hex.replace(" ", "").let { h -> ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }

    private fun rcspResponse(opcode: Int, data: ByteArray, status: Int = 0): ByteArray =
        KzRcsp.frame(0, opcode, byteArrayOf(status.toByte(), 1) + data)

    private fun attrs(vararg pairs: Pair<Int, ByteArray>): ByteArray =
        pairs.fold(ByteArray(0)) { acc, (type, value) -> acc + KzRcsp.attr(type, value) }

    private fun v12Response(command: Int, data: ByteArray, status: Int = 0): ByteArray =
        KzGaiaPacket.v1v2(command, byteArrayOf(status.toByte()) + data, ack = true).raw()

    private fun v3Response(feature: Int, command: Int, payload: ByteArray = ByteArray(0)): ByteArray =
        KzGaiaPacket.v3(feature, command, KzWire.GAIA_V3_TYPE_RESPONSE, payload).raw()

    private fun v3Notification(feature: Int, command: Int, payload: ByteArray = ByteArray(0)): ByteArray =
        KzGaiaPacket.v3(feature, command, KzWire.GAIA_V3_TYPE_NOTIFICATION, payload).raw()

    private fun group(groups: List<SettingGroup>, key: String): SettingGroup? = groups.firstOrNull { it.key == key }

    private fun find(groups: List<SettingGroup>, key: String): Setting? = groups.flatMap { it.settings }.firstOrNull { it.key == key }

    @Test
    fun jieLiBuildersMatchTheResearchVectors() {
        assertEquals("fedcbac003000601ffffffff00ef", hex(KzRcsp.getTargetInfo()))
        assertEquals("fedcbac007000601ff00000001ef", hex(KzRcsp.getSysInfo(KzWire.RCSP_MASK_BATTERY)))
        assertEquals("fedcbac007000601ff00000002ef", hex(KzRcsp.getSysInfo(KzWire.RCSP_MASK_VOLUME)))
        assertEquals("fedcbac007000601ff00001010ef", hex(KzRcsp.getSysInfo(KzWire.RCSP_MASK_EQ_PRESET_VALUE)))
        assertEquals("fedcbac007000601ff00000800ef", hex(KzRcsp.getSysInfo(KzWire.RCSP_MASK_HIGH_BASS)))
        assertEquals("fedcbac007000601ff00002000ef", hex(KzRcsp.getSysInfo(KzWire.RCSP_MASK_CURRENT_VOICE)))
        assertEquals("fedcbac007000601ff00004000ef", hex(KzRcsp.getSysInfo(KzWire.RCSP_MASK_ALL_VOICE)))
        assertEquals("fedcbac0c1000501ffffffffef", hex(KzRcsp.getAdvInfo()))
        assertEquals("fedcbac008000501ff020120ef", hex(KzRcsp.setVolume(0x20)))
        assertEquals("fedcbac008000d01ff0a0d010000000000000000ef", hex(KzRcsp.setVoiceMode(KzVoiceMode(1, 0, 0, 0, 0))))
        assertEquals("fedcbac008000c01ff090bfffffffe00000004ef", hex(KzRcsp.setHighBass(-2, 4)))
        assertEquals("fedcbac008000f01ff0c040600000000000000000000ef", hex(KzRcsp.setEq(6, List(10) { 0 })))
        assertEquals("fedcbac0190007010101003c0000ef", hex(KzRcsp.searchStart()))
        assertEquals("fedcbac019000701020000000000ef", hex(KzRcsp.searchStop()))
        assertEquals("fedcbac0c000050103014142ef", hex(KzRcsp.setDeviceName("AB".encodeToByteArray())))
    }

    @Test
    fun jieLiResponsesAndTargetInfoAreRead() {
        val battery = KzRcspFrame.decode(bytes("fedcba000700050001020064ef"))
        assertNotNull(battery)
        assertEquals(7, battery!!.opcode)
        assertEquals(0, battery.status)
        val batteryAttrs = KzRcsp.attrs(battery.responseData)
        assertEquals(1, batteryAttrs.size)
        assertEquals(KzCommands.RCSP_SYSINFO_ATTR_0, batteryAttrs[0].type)
        assertEquals(0x64, batteryAttrs[0].value[0].toInt())
        val target = KzRcspFrame.decode(bytes("fedcba000300100001020012020602070a000100020003ef"))
        assertNotNull(target)
        assertEquals(3, target!!.opcode)
        val attrs = KzRcsp.attrs(target.responseData)
        assertEquals(KzCommands.RCSP_TARGET_ATTR_0, attrs[0].type)
        assertEquals(0x12, attrs[0].value[0].toInt())
        assertEquals(KzCommands.RCSP_TARGET_ATTR_6, attrs[1].type)
        assertEquals(KzCommands.RCSP_TARGET_ATTR_10, attrs[2].type)
        assertEquals(6, attrs[2].value.size)
    }

    @Test
    fun theJieLiReaderJoinsPartialFramesAndReadsTwoAtOnce() {
        val reader = KzRcspReader()
        val one = bytes("fedcba000700050001020064ef")
        assertEquals(0, reader.feed(one.copyOfRange(0, 5)).size)
        assertEquals(1, reader.feed(one.copyOfRange(5, one.size)).size)
        val two = reader.feed(one + one)
        assertEquals(2, two.size)
        assertEquals(0, reader.feed(byteArrayOf(1, 2, 3)).size)
    }

    @Test
    fun gaiaPacketsMatchTheResearchVectors() {
        assertEquals("000a0300", hex(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_768).raw()))
        assertEquals("000a031403", hex(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_788, byteArrayOf(3)).raw()))
        assertEquals("000a031201", hex(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_786, byteArrayOf(1)).raw()))
        val ack = KzGaiaPacket.parse(bytes("000a831200"))!!
        assertTrue(ack.isV1V2Response)
        assertEquals(786, ack.baseCommand)
        assertEquals("000a830000030100", hex(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_768, byteArrayOf(0, 3, 1, 0), ack = true).raw()))
        assertEquals("000a83150003", hex(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_789, byteArrayOf(0, 3), ack = true).raw()))
        assertEquals("001d0a00", hex(KzGaiaPacket.v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_0).raw()))
        assertEquals("001d0b0001", hex(KzGaiaPacket.v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_0, KzWire.GAIA_V3_TYPE_RESPONSE, byteArrayOf(1)).raw()))
        assertEquals("001d0a033f", hex(KzGaiaPacket.v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_3, payload = byteArrayOf(63)).raw()))
        assertEquals("001d0a060001005affc4", hex(KzGaiaPacket.v3(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_6,
            payload = byteArrayOf(0, 1, 0x00, 0x5A, 0xFF.toByte(), 0xC4.toByte())).raw()))
        assertEquals("001d000d0700000004", hex(KzGaiaPacket.v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_13, payload = byteArrayOf(7, 0, 0, 0, 4)).raw()))
        assertEquals("001d000705", hex(KzGaiaPacket.v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_7, payload = byteArrayOf(5)).raw()))
        assertEquals("001d000805", hex(KzGaiaPacket.v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_8, payload = byteArrayOf(5)).raw()))
    }

    @Test
    fun theGaiaReaderUnwrapsTheSerialEnvelopeAndSplitsPartialReads() {
        val classic = bytes("ff010004000a830000030100")
        val reader = KzGaiaReader(classic = true)
        assertEquals(0, reader.feed(classic.copyOfRange(0, 3)).size)
        val packets = reader.feed(classic.copyOfRange(3, classic.size))
        assertEquals(1, packets.size)
        assertEquals(KzWire.GAIA_VENDOR, packets[0].vendor)
        assertEquals(768, packets[0].baseCommand)
        assertTrue(packets[0].isV1V2Response)
        val le = KzGaiaReader(classic = false)
        assertEquals(1, le.feed(bytes("001d0a00")).size)
        assertEquals(0, le.feed(bytes("001d")).size)
    }

    @Test
    fun closedListsRefuseTheNeverSendCommandsAndUnknownOnes() {
        val jieli = KzJieLiTalk(null)
        assertTrue(jieli.allowed(KzRcsp.getTargetInfo()))
        assertTrue(jieli.allowed(KzRcsp.setDeviceName("KZ".encodeToByteArray())))
        assertTrue(jieli.allowed(KzRcsp.searchStart()))
        assertTrue(jieli.allowed(KzRcsp.setSelectedVoiceModes(listOf(0, 1))))
        assertFalse(jieli.allowed(KzRcsp.request(KzCommands.RCSP_CMD_231)))
        assertFalse(jieli.allowed(KzRcsp.request(KzCommands.RCSP_CMD_4)))
        assertFalse(jieli.allowed(KzRcsp.request(KzCommands.RCSP_CMD_9)))
        assertFalse(jieli.allowed(KzRcsp.setAdvInfo(KzRcsp.attr(KzCommands.RCSP_ADV_ATTR_1, ByteArray(21) { 'a'.code.toByte() }))))
        assertFalse(jieli.allowed(KzRcsp.setSysInfo(KzRcsp.attr(KzCommands.RCSP_SYSINFO_ATTR_1, byteArrayOf(1)) + KzRcsp.attr(4, byteArrayOf(0, 0)))))

        val gaia = KzGaiaTalk(null, classic = false)
        assertTrue(gaia.allowed(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_768).raw()))
        assertTrue(gaia.allowed(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_788, byteArrayOf(4)).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_788, byteArrayOf(5)).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_773).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_1600).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_16385, byteArrayOf(18)).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v1v2(KzCommands.GAIA_V1V2_CMD_850, byteArrayOf(0)).raw()))
        assertTrue(gaia.allowed(KzGaiaPacket.v3(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_1).raw()))
        assertTrue(gaia.allowed(KzGaiaPacket.v3(5, 3, payload = byteArrayOf(63)).raw()))
        assertTrue(gaia.allowed(KzGaiaPacket.v3(5, 6, payload = byteArrayOf(0, 1, 0, 90, 0xFF.toByte(), 0xC4.toByte())).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v3(5, 6, payload = byteArrayOf(0, 2, 0, 90)).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v3(0, KzCommands.GAIA_V3_BASIC_CMD_9).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v3(2, KzCommands.GAIA_V3_ANC_CMD_1).raw()))
        assertFalse(gaia.allowed(KzGaiaPacket.v3(15, 1).raw()))
    }

    @Test
    fun jieLiSystemAndAdvancedInformationFillTheStateAndRows() {
        val talk = KzJieLiTalk(null)
        val target = rcspResponse(KzCommands.RCSP_CMD_3, attrs(
            KzCommands.RCSP_TARGET_ATTR_0 to byteArrayOf(0x12),
            KzCommands.RCSP_TARGET_ATTR_1 to byteArrayOf(0, 20, 100),
            KzCommands.RCSP_TARGET_ATTR_5 to byteArrayOf(0x12, 0x34),
            KzCommands.RCSP_TARGET_ATTR_6 to byteArrayOf(2),
            KzCommands.RCSP_TARGET_ATTR_19 to byteArrayOf(0x04),
            KzCommands.RCSP_TARGET_ATTR_10 to byteArrayOf(0, 1, 0, 2, 0, 3),
        ))
        assertTrue(talk.feed(target).changed)
        assertEquals("V_1.2.3.4", (talk.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        assertNull(talk.state.values[Command.BATTERY_LEFT])
        val initial = talk.takeOutbox()
        assertEquals(7, initial.size)
        assertEquals(hex(KzRcsp.getAdvInfo()), hex(initial.last()))

        val presetBlock = attrs(
            KzCommands.RCSP_SYSINFO_ATTR_12 to (
                byteArrayOf(10) + KzTables.EQ_FREQUENCIES_HZ.fold(ByteArray(0)) { acc, f -> acc + KzRcsp.u16(f) } +
                    (0 until 7).fold(ByteArray(0)) { acc, mode ->
                        acc + byteArrayOf(mode.toByte()) + KzTables.EQ_PRESET_GAINS[mode].fold(ByteArray(0)) { a, g -> a + g.toByte() }
                    }
                )
            )
        val sys = rcspResponse(KzCommands.RCSP_CMD_7, attrs(
            KzCommands.RCSP_SYSINFO_ATTR_0 to byteArrayOf(0x50),
            KzCommands.RCSP_SYSINFO_ATTR_1 to byteArrayOf(0x20),
            KzCommands.RCSP_SYSINFO_ATTR_4 to byteArrayOf(6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            KzCommands.RCSP_SYSINFO_ATTR_11 to KzRcsp.highBassData(-2, 4),
            KzCommands.RCSP_SYSINFO_ATTR_13 to KzVoiceMode(1, 10, 10, 5, 5).encode(),
            KzCommands.RCSP_SYSINFO_ATTR_14 to (
                byteArrayOf(3) + KzVoiceMode(0, 10, 10, 0, 0).encode() + KzVoiceMode(1, 10, 10, 5, 5).encode() + KzVoiceMode(2, 10, 10, 3, 3).encode()
            ),
        ) + presetBlock)
        assertTrue(talk.feed(sys).changed)
        assertEquals(80, talk.state.number(Command.BATTERY_LEFT))
        assertEquals(1, talk.state.number(Command.ANC_MODE))

        val adv = rcspResponse(KzCommands.RCSP_CMD_193, attrs(
            KzCommands.RCSP_ADV_ATTR_0 to byteArrayOf((0x80 or 50).toByte(), 60, 0x80.toByte()),
            KzCommands.RCSP_ADV_ATTR_1 to "KZ Carol".encodeToByteArray(),
            KzCommands.RCSP_ADV_ATTR_2 to byteArrayOf(1, 1, 5, 2, 1, 4),
            KzCommands.RCSP_ADV_ATTR_3 to byteArrayOf(1, 1, 2, 2, 3, 0),
            KzCommands.RCSP_ADV_ATTR_4 to byteArrayOf(2),
            KzCommands.RCSP_ADV_ATTR_5 to byteArrayOf(2),
            KzCommands.RCSP_ADV_ATTR_8 to byteArrayOf(1),
            KzCommands.RCSP_ADV_ATTR_9 to "en".encodeToByteArray(),
            KzCommands.RCSP_ADV_ATTR_10 to KzRcsp.u32(5),
        ))
        assertTrue(talk.feed(adv).changed)
        assertEquals(50, talk.state.number(Command.BATTERY_LEFT))
        assertEquals(60, talk.state.number(Command.BATTERY_RIGHT))
        assertEquals(0, talk.state.number(Command.BATTERY_CASE))
        assertEquals(Value.Switch(true), talk.state.values[Command.GAME_MODE])
        assertEquals(listOf(0, 2), talk.state.noiseModeValues)

        val groups = talk.groups
        val noise = group(groups, "kz_noise")!!
        assertEquals(SettingTab.HOME, noise.tab)
        val level = find(groups, KzJieLiTalk.KEY_NOISE_LEVEL) as Setting.Level
        assertEquals(5, level.value)
        assertEquals(10, level.max)
        val modes = group(groups, "kz_noise_modes")!!
        assertEquals(SettingTab.HOME, modes.tab)
        val close = modes.settings.first { it.key == KzJieLiTalk.KEY_NOISE_CLOSE } as Setting.Toggle
        assertTrue(close.on)
        assertFalse(close.enabled)
        val anc = modes.settings.first { it.key == KzJieLiTalk.KEY_NOISE_ANC } as Setting.Toggle
        assertFalse(anc.on)
        assertTrue(anc.enabled)
        val transparency = modes.settings.first { it.key == KzJieLiTalk.KEY_NOISE_TRANSPARENCY } as Setting.Toggle
        assertTrue(transparency.on)
        assertFalse(transparency.enabled)

        val high = find(groups, KzJieLiTalk.KEY_HIGH) as Setting.Level
        assertEquals(4, high.value)
        assertEquals(-12, high.min)
        assertEquals(12, high.max)
        val bass = find(groups, KzJieLiTalk.KEY_BASS) as Setting.Level
        assertEquals(-2, bass.value)
        val volume = find(groups, KzJieLiTalk.KEY_VOLUME) as Setting.Level
        assertEquals(32, volume.value)
        assertEquals(100, volume.max)
        assertEquals("KZ Carol", (find(groups, KzJieLiTalk.KEY_DEVICE_NAME) as Setting.Text).value)
        assertEquals("left", (find(groups, KzJieLiTalk.KEY_MIC_CHANNEL) as Setting.Choice).value)
        assertEquals("red", (find(groups, "kz_led_unpaired") as Setting.Information).value)
        assertEquals("blue", (find(groups, "kz_led_disconnected") as Setting.Information).value)
        assertEquals("all_off", (find(groups, "kz_led_connected") as Setting.Information).value)
        assertEquals("1", (find(groups, KzJieLiTalk.KEY_IN_EAR) as Setting.Information).value)
        assertEquals("en", (find(groups, KzJieLiTalk.KEY_LANGUAGE) as Setting.Information).value)
        assertEquals("charging", (find(groups, KzJieLiTalk.KEY_CHARGING_LEFT) as Setting.Information).value)
        assertEquals("not_charging", (find(groups, KzJieLiTalk.KEY_CHARGING_RIGHT) as Setting.Information).value)
        assertEquals("charging", (find(groups, KzJieLiTalk.KEY_CHARGING_CASE) as Setting.Information).value)
        assertFalse((find(groups, KzJieLiTalk.KEY_FIND) as Setting.Action).active)
        val controls = group(groups, "kz_controls")!!
        assertEquals(SettingTab.CONTROLS, controls.tab)
        assertEquals("play_pause", (find(groups, "kz_key_left_single") as Setting.Choice).value)
        assertEquals("next", (find(groups, "kz_key_right_single") as Setting.Choice).value)
    }

    @Test
    fun jieLiChangesAndSharedSettingsProduceTheWrites() {
        val talk = KzJieLiTalk(null)
        talk.feed(rcspResponse(KzCommands.RCSP_CMD_3, attrs(
            KzCommands.RCSP_TARGET_ATTR_1 to byteArrayOf(0, 20, 100),
            KzCommands.RCSP_TARGET_ATTR_5 to byteArrayOf(0x12, 0x34),
        )))
        talk.takeOutbox()
        talk.feed(rcspResponse(KzCommands.RCSP_CMD_7, attrs(
            KzCommands.RCSP_SYSINFO_ATTR_0 to byteArrayOf(0x50),
            KzCommands.RCSP_SYSINFO_ATTR_1 to byteArrayOf(0x20),
            KzCommands.RCSP_SYSINFO_ATTR_4 to byteArrayOf(6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            KzCommands.RCSP_SYSINFO_ATTR_11 to KzRcsp.highBassData(-2, 4),
            KzCommands.RCSP_SYSINFO_ATTR_13 to KzVoiceMode(1, 10, 10, 5, 5).encode(),
            KzCommands.RCSP_SYSINFO_ATTR_14 to (
                byteArrayOf(3) + KzVoiceMode(0, 10, 10, 0, 0).encode() + KzVoiceMode(1, 10, 10, 5, 5).encode() + KzVoiceMode(2, 10, 10, 3, 3).encode()
            ),
        )))
        talk.feed(rcspResponse(KzCommands.RCSP_CMD_193, attrs(
            KzCommands.RCSP_ADV_ATTR_1 to "KZ Carol".encodeToByteArray(),
            KzCommands.RCSP_ADV_ATTR_2 to byteArrayOf(1, 1, 5, 2, 1, 4),
            KzCommands.RCSP_ADV_ATTR_4 to byteArrayOf(2),
            KzCommands.RCSP_ADV_ATTR_10 to KzRcsp.u32(5),
        )))

        val ancOn = talk.change(SettingChange.Toggle(KzJieLiTalk.KEY_NOISE_ANC, true))!!
        assertEquals(hex(KzRcsp.setAdvInfo(KzRcsp.attr(KzCommands.RCSP_ADV_ATTR_10, KzRcsp.u32(7)))), hex(ancOn.single()))
        assertTrue(talk.allowed(ancOn.single()))
        assertEquals(hex(KzRcsp.getAdvInfo()), hex(talk.takeReadBacks().single()))

        val closeOff = talk.change(SettingChange.Toggle(KzJieLiTalk.KEY_NOISE_CLOSE, false))!!
        assertEquals(hex(KzRcsp.setSelectedVoiceModes(listOf(1, 2))), hex(closeOff.single()))
        assertNull(talk.change(SettingChange.Toggle(KzJieLiTalk.KEY_NOISE_TRANSPARENCY, false)))
        assertEquals(hex(KzRcsp.setVoiceMode(KzVoiceMode(1, 10, 10, 7, 7))), hex(talk.change(SettingChange.Level(KzJieLiTalk.KEY_NOISE_LEVEL, 7))!!.single()))
        assertEquals(hex(KzRcsp.setHighBass(-2, 6)), hex(talk.change(SettingChange.Level(KzJieLiTalk.KEY_HIGH, 6))!!.single()))
        assertEquals(hex(KzRcsp.setVolume(50)), hex(talk.change(SettingChange.Level(KzJieLiTalk.KEY_VOLUME, 50))!!.single()))
        assertEquals(hex(KzRcsp.setDeviceName("KZ New".encodeToByteArray())), hex(talk.change(SettingChange.Choice(KzJieLiTalk.KEY_DEVICE_NAME, "KZ New"))!!.single()))
        assertEquals(hex(KzRcsp.setMicChannel(3)), hex(talk.change(SettingChange.Choice(KzJieLiTalk.KEY_MIC_CHANNEL, "right"))!!.single()))
        val key = talk.change(SettingChange.Choice("kz_key_left_single", "volume_up"))!!
        assertEquals(hex(KzRcsp.setKeySettings(listOf(Triple(1, 1, 9), Triple(2, 1, 4)))), hex(key.single()))
        assertTrue(talk.allowed(key.single()))
        assertEquals(hex(KzRcsp.searchStart()), hex(talk.change(SettingChange.Press(KzJieLiTalk.KEY_FIND))!!.single()))
        assertEquals(hex(KzRcsp.searchStop()), hex(talk.change(SettingChange.Press(KzJieLiTalk.KEY_FIND))!!.single()))
        assertEquals(hex(KzRcsp.setVoiceMode(KzVoiceMode(0, 10, 10, 0, 0))), hex(talk.set(Command.ANC_MODE, 0)!!.single()))
        assertEquals(hex(KzRcsp.setWorkMode(1)), hex(talk.set(Command.GAME_MODE, 0)!!.single()))
        assertNull(talk.set(Command.MULTIPOINT, 1))
    }

    @Test
    fun jieLiEqualizerReadsReportsAndWritesPresetsAndCustomCurves() {
        val talk = KzJieLiTalk(null)
        assertFalse(talk.bandEq.available)
        talk.feed(rcspResponse(KzCommands.RCSP_CMD_3, attrs(KzCommands.RCSP_TARGET_ATTR_5 to byteArrayOf(0x12, 0x34))))
        talk.takeOutbox()
        // as JieLi's earbuds answer: the function byte, then the attributes
        talk.feed(rcspResponse(KzCommands.RCSP_CMD_7, byteArrayOf(0xFF.toByte()) + attrs(
            KzCommands.RCSP_SYSINFO_ATTR_4 to byteArrayOf(6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        )))
        val eq = talk.bandEq
        assertTrue(eq.available)
        assertEquals(KzTables.EQ_FREQUENCIES_HZ, eq.eqBandsHz)
        assertEquals(KzTables.EQ_PRESET_NAMES, eq.eqPresetNames)
        assertFalse(eq.eqRestoresOnConnect)
        assertFalse(eq.eqConfirmed)
        val report = eq.eqReport!!
        assertEquals("Custom", report.preset)
        assertEquals(List(10) { 0 }, report.gains)
        assertEquals(12, eq.eqRangeDb)

        val preset = eq.eqPresetFrames("Rock")!!
        assertEquals(hex(KzRcsp.setEq(1, KzTables.EQ_PRESET_GAINS[1])), hex(preset[0]))
        assertEquals(hex(KzRcsp.getSysInfo(KzWire.RCSP_MASK_EQ_PRESET_VALUE)), hex(preset[1]))
        assertTrue(talk.allowed(preset[0]))
        assertNull(eq.eqPresetFrames("No Such"))

        val custom = eq.eqCustomFrames(listOf(1, -2, 3, -4, 5, -6, 7, -8, 9, -10))!!
        assertEquals(hex(KzRcsp.setEq(6, listOf(1, -2, 3, -4, 5, -6, 7, -8, 9, -10))), hex(custom[0]))
        assertEquals(hex(KzRcsp.getSysInfo(KzWire.RCSP_MASK_EQ_PRESET_VALUE)), hex(custom[1]))
        assertTrue(talk.allowed(custom[0]))
        assertEquals(listOf(1, -2, 3, -4, 5, -6, 7, -8, 9, -10), eq.eqReport!!.gains)
        assertEquals(listOf(1.0, -2.0, 3.0, -4.0, 5.0, -6.0, 7.0, -8.0, 9.0, -10.0), eq.eqReport!!.gainsDb)
        assertNull(talk.change(SettingChange.Choice(KzJieLiTalk.KEY_HIGH, "x")))
    }

    @Test
    fun gaiaV1V2NegotiationReadsAndChangesWork() {
        val talk = KzGaiaTalk(null, classic = false)
        assertEquals("000a0300", hex(talk.bytes(talk.start().single())))
        assertTrue(talk.allowed(talk.start().single()))
        val fed = talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_768, byteArrayOf(3, 1, 0)))
        assertTrue(fed.changed)
        assertEquals(1, talk.family)
        assertEquals(3, talk.protocolVersion)
        assertEquals(0, talk.apiMinor)
        val reads = talk.takeOutbox().map { hex(it) }
        assertEquals(listOf("000a0309", "000a0313", "000a0315", "000a0321", "000a0325", "000a0326", "000a0339", "000a0350", "000a0333"), reads)
        assertTrue(talk.takeOutbox().isEmpty())

        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_777, "1.0.1\u0000".encodeToByteArray()))
        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_787, byteArrayOf(1)))
        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_789, byteArrayOf(3)))
        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_801, byteArrayOf(1)))
        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_806, byteArrayOf(1)))
        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_825, byteArrayOf(0x80.toByte())))
        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_805, byteArrayOf(1)))
        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_819, byteArrayOf(1)))
        assertEquals("1.0.1", (talk.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        assertEquals(Value.Switch(true), talk.state.values[Command.GAME_MODE])
        assertEquals(Value.Switch(true), talk.state.values[Command.MULTIPOINT])
        assertEquals(listOf(0, 1, 2), talk.state.noiseModeValues)
        assertNull(talk.state.values[Command.ANC_MODE])

        val groups = talk.groups
        val noise = group(groups, "kz_noise")!!
        assertEquals(SettingTab.HOME, noise.tab)
        val mode = noise.settings.single() as Setting.Choice
        assertEquals("adaptive", mode.value)
        assertEquals(listOf("off", "anc", "transparency", "adaptive", "wind"), mode.options)
        assertTrue((find(groups, KzGaiaTalk.KEY_PROMPT_TONE) as Setting.Toggle).on)
        assertEquals(128, (find(groups, KzGaiaTalk.KEY_HINT_VOLUME) as Setting.Level).value)
        assertEquals("playing", (find(groups, KzGaiaTalk.KEY_PLAYBACK_STATE) as Setting.Information).value)
        assertTrue((find(groups, KzGaiaTalk.KEY_FIND) as Setting.Action).active)
        val playback = group(groups, "kz_playback")!!
        assertEquals(SettingTab.CONTROLS, playback.tab)
        assertEquals(listOf(KzGaiaTalk.KEY_PREVIOUS, KzGaiaTalk.KEY_NEXT, KzGaiaTalk.KEY_PLAY_PAUSE), playback.settings.map { it.key })
        assertNull(group(groups, "kz_controls"))

        val noiseChange = talk.change(SettingChange.Choice(KzGaiaTalk.KEY_NOISE_MODE, "transparency"))!!
        assertEquals("000a031402", hex(noiseChange.single()))
        assertTrue(talk.allowed(noiseChange.single()))
        assertEquals("000a0315", hex(talk.takeReadBacks().single()))
        assertEquals("000a032000", hex(talk.change(SettingChange.Toggle(KzGaiaTalk.KEY_PROMPT_TONE, false))!!.single()))
        assertEquals("000a0338c8", hex(talk.change(SettingChange.Level(KzGaiaTalk.KEY_HINT_VOLUME, 200))!!.single()))
        val prev = talk.change(SettingChange.Press(KzGaiaTalk.KEY_PREVIOUS))!!
        assertEquals("000a0322", hex(prev.single()))
        assertEquals(listOf("000a0325", "000a0350"), talk.takeReadBacks().map { hex(it) })
        assertEquals("000a0323", hex(talk.change(SettingChange.Press(KzGaiaTalk.KEY_NEXT))!!.single()))
        assertEquals("000a0324", hex(talk.change(SettingChange.Press(KzGaiaTalk.KEY_PLAY_PAUSE))!!.single()))
        assertEquals("000a033200", hex(talk.change(SettingChange.Press(KzGaiaTalk.KEY_FIND))!!.single()))
        assertEquals("000a031200", hex(talk.set(Command.GAME_MODE, 0)!!.single()))
        assertEquals("000a032700", hex(talk.set(Command.MULTIPOINT, 0)!!.single()))
        assertEquals("000a031400", hex(talk.set(Command.ANC_MODE, 0)!!.single()))
        assertNull(talk.set(Command.ANC_MODE, 5))
        assertEquals(listOf("000a0325", "000a0350"), talk.poll().map { hex(it) })
    }

    @Test
    fun aGaiaV3ChannelListsItsFeaturesAndEqualizer() {
        val talk = KzGaiaTalk(null, classic = false)
        assertEquals("000a0300", hex(talk.bytes(talk.start().single())))
        talk.feed(v12Response(KzCommands.GAIA_V1V2_CMD_768, byteArrayOf(4, 3, 0)))
        assertEquals(3, talk.family)
        assertEquals(listOf("001d0001"), talk.takeOutbox().map { hex(it) })
        assertTrue(talk.allowed(bytes("001d0001")))

        val features = talk.feed(v3Response(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_1, byteArrayOf(0, 0, 2, 5, 3)))
        assertTrue(features.changed)
        assertEquals(listOf("001d000d0700000004", "001d000705", "001d0a00", "001d0a01", "001d0a02", "001d0a04", "001d0000", "001d0005"), talk.takeOutbox().map { hex(it) })
        for (m in listOf("001d000d0700000004", "001d000705", "001d0a00", "001d0a01", "001d0a02", "001d0a04", "001d0000", "001d0005")) assertTrue(talk.allowed(bytes(m)), m)
        assertEquals(setOf(0, 5), talk.state.gaiaFeatures)
        talk.feed(v3Response(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_5, "3.2.1\u0000".encodeToByteArray()))
        assertEquals("3.2.1", (talk.state.values[Command.FIRMWARE_VERSION] as Value.Text).text)
        talk.feed(v3Response(KzWire.GAIA_V3_FEATURE_BASIC, KzCommands.GAIA_V3_BASIC_CMD_0, byteArrayOf(9)))
        assertEquals(9, talk.gaiaVersion)
        assertFalse(talk.bandEq.available)

        talk.feed(v3Response(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_0, byteArrayOf(1)))
        talk.feed(v3Response(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_1, byteArrayOf(2, 63, 0)))
        talk.feed(v3Response(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_2, byteArrayOf(63)))
        talk.feed(v3Response(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_4, byteArrayOf(2)))
        assertEquals(listOf("001d0a050001"), talk.takeOutbox().map { hex(it) })
        talk.takeOutbox()

        val bands = byteArrayOf(
            0, 1,
            0x00, 0xFA.toByte(), 0x10, 0x00, 13, 0x00, 0x78,
            0x03, 0xE8.toByte(), 0x08, 0x00, 13, 0xFF.toByte(), 0xC4.toByte(),
        )
        talk.feed(v3Response(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_CMD_5, bands))
        val eq = talk.bandEq
        assertTrue(eq.available)
        assertEquals(listOf(250, 1000), eq.eqBandsHz)
        assertEquals(listOf("Custom", "Off"), eq.eqPresetNames)
        assertEquals(0.5, eq.eqGainStepDb)
        val report = eq.eqReport!!
        assertEquals("Custom", report.preset)
        assertEquals(listOf(2, -1), report.gains)
        assertEquals(listOf(2.0, -1.0), report.gainsDb)
        assertFalse(eq.eqConfirmed)
        assertFalse(eq.eqRestoresOnConnect)

        val off = eq.eqPresetFrames("Off")!!
        assertEquals(listOf("001d0a0300", "001d0a02", "001d0a00"), off.map { hex(it) })
        val custom = eq.eqPresetFrames("Custom")!!
        assertEquals(listOf("001d0a033f", "001d0a02", "001d0a00"), custom.map { hex(it) })
        assertNull(eq.eqPresetFrames("Nope"))

        val gains = eq.eqCustomFramesDb(listOf(1.5, -1.0), 0)!!
        assertEquals(listOf("001d0a060001005affc4", "001d0a050001"), gains.map { hex(it) })
        for (g in gains) assertTrue(talk.allowed(g))
        assertEquals(listOf(1.5, -1.0), eq.eqReport!!.gainsDb)
        val customInt = eq.eqCustomFrames(listOf(2, -1))!!
        assertEquals("001d0a0600010078ffc4", hex(customInt[0]))

        talk.feed(v3Notification(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_NTF_2, byteArrayOf(1, 1)))
        assertEquals(listOf("001d0a050101"), talk.takeOutbox().map { hex(it) })
        talk.feed(v3Notification(KzWire.GAIA_V3_FEATURE_MUSIC, KzCommands.GAIA_V3_MUSIC_NTF_1, byteArrayOf(0)))
        assertEquals(listOf("001d0a02", "001d0a050001"), talk.takeOutbox().map { hex(it) })
        assertEquals(0, talk.eqSelected)

        assertNull(talk.set(Command.ANC_MODE, 1))
        assertNull(talk.change(SettingChange.Choice(KzGaiaTalk.KEY_NOISE_MODE, "off")))
        assertTrue(talk.groups.isEmpty())
        assertTrue(talk.poll().isEmpty())
    }

    @Test
    fun aGaiaSerialChannelWrapsTheFrameAndFollowsTheNegotiatedVersion() {
        val talk = KzGaiaTalk(null, classic = true)
        assertEquals("ff010000000a0300", hex(talk.bytes(talk.start().single())))
        val classicResponse = bytes("ff010004000a830000030100")
        assertTrue(talk.feed(classicResponse).changed)
        assertEquals(1, talk.family)
        assertEquals(3, talk.protocolVersion)
        assertEquals(1, talk.framesRead)
        val reads = talk.takeOutbox()
        assertEquals(9, reads.size)
        assertEquals("ff030000000a0309", hex(talk.bytes(reads.first())))
        assertTrue(talk.allowed(reads.first()))
        assertEquals("ff030000000a0313", hex(talk.bytes(reads[1])))
    }

    @Test
    fun jieLiAndGaiaReportSilenceOnAChannelThatNeverAnswers() {
        val jieli = KzJieLiTalk(null)
        assertFalse(jieli.unanswered(jieli.start().single()))
        assertTrue(jieli.closeRequested())
        val gaia = KzGaiaTalk(null, classic = false)
        assertFalse(gaia.unanswered(gaia.start().single()))
        assertTrue(gaia.closeRequested())
    }

    @Test
    fun theModelsTableHasTheTwoCarolProducts() {
        assertEquals(listOf("KZ Carol", "KZ Carol Pro"), KzModels.ALL.map { it.name })
        assertNotNull(KzModels.fromName("carol pro"))
        assertNotNull(KzModels.fromName(" Carol "))
        assertNull(KzModels.fromName("KZ Something"))
    }
}
