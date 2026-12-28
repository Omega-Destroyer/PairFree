package io.github.omegadestroyer.pairfree.protocol.vivo

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The dual-connection and DeepX custom sound effect flows this pass added to [VivoSession] (data/completeness.json's vivo-dual-connection and
 * vivo-custom-sound-effect, now built), plus a round-trip test for [VivoPacket]'s framing: encoding and parsing had disagreed on the length byte
 * until this pass (VivoPacket.kt's own comment), which no prior test caught since vivo had none.
 */
class VivoSessionTest {
    private fun cmd(id: String) = VivoCommands.ALL.first { it.id == id }

    private fun key(id: String): String = if (id == VivoCommands.SPATIAL_AUDIO) "spatial_audio" else "vivo_$id"

    /** A device's reply to [id]'s GET: the ack bit set, vendor 27. */
    private fun reply(id: String, payload: ByteArray = ByteArray(0)): ByteArray = VivoPacket(VivoWire.VENDOR, cmd(id).get or VivoWire.ACK_BIT, payload).bytes()

    private fun macBytes(mac: String): ByteArray = mac.split(":").map { it.toInt(16).toByte() }.toByteArray()

    /** [VivoSession.feedDualDevices]'s layout: status, count, then each mac(6)+cod(3)+connectState(1)+nameLen(1)+name. */
    private fun dualDevicesPayload(vararg devices: Triple<String, Int, String>): ByteArray {
        val out = ArrayList<Byte>()
        out += 0 // status
        out += devices.size.toByte()
        for ((mac, state, name) in devices) {
            out += macBytes(mac).toList()
            out += listOf<Byte>(0, 0, 0) // class of device, unused here
            out += state.toByte()
            val nameBytes = name.encodeToByteArray()
            out += nameBytes.size.toByte()
            out += nameBytes.toList()
        }
        return out.toByteArray()
    }

    /** [VivoSession.feedSoundEffect]'s layout: status, count, then each id(4)+state(1)+operationType(1)+param(10)+nameLen(1)+name. */
    private fun soundEffectPayload(vararg slots: Triple<Long, Int, String>): ByteArray {
        val out = ArrayList<Byte>()
        out += 0 // status
        out += slots.size.toByte()
        for ((id, state, name) in slots) {
            out += listOf((id shr 24).toByte(), (id shr 16).toByte(), (id shr 8).toByte(), id.toByte())
            out += state.toByte()
            out += 0 // operationType, unread on the GET side
            repeat(10) { out += 50.toByte() }
            val nameBytes = name.encodeToByteArray()
            out += nameBytes.size.toByte()
            out += nameBytes.toList()
        }
        return out.toByteArray()
    }

    @Test
    fun encodedPacketParsesBackToItself() {
        val packet = VivoPacket(VivoWire.VENDOR, cmd(VivoCommands.LOCAL_MAC).get or VivoWire.ACK_BIT, byteArrayOf(0, 1, 2, 3, 4, 5, 6, 3, 65, 66, 67))
        val parsed = VivoParser().feed(packet.bytes())
        assertEquals(1, parsed.size)
        assertEquals(packet, parsed.single())
        assertArrayEquals(packet.payload, parsed.single().payload)
    }

    @Test
    fun localMacIsReadOnConnectAndDecoded() {
        val session = VivoSession(null)
        assertTrue(session.start().any { VivoParser().feed(it).single().asked == cmd(VivoCommands.LOCAL_MAC).get })
        val payload = byteArrayOf(0, 0x12, 0x34, 0x56.toByte(), 0x78, 0x9A.toByte(), 0xBC.toByte(), 0)
        session.feed(reply(VivoCommands.LOCAL_MAC, payload))
        // Nothing reads localMac directly; it shows up as the device list's thisDeviceId once that GET also answers.
        session.feed(reply(VivoCommands.DUAL_CONNECTION_DEVICES, dualDevicesPayload()))
        val devices = session.groups.flatMap { it.settings }.filterIsInstance<Setting.DeviceList>().single()
        assertEquals("12:34:56:78:9A:BC", devices.thisDeviceId)
    }

    @Test
    fun dualConnectionDevicesListsTheOtherDeviceAndNotThisPhone() {
        val session = VivoSession(null)
        session.feed(reply(VivoCommands.LOCAL_MAC, byteArrayOf(0, 0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0)))
        session.feed(reply(VivoCommands.DUAL_CONNECTION_DEVICES, dualDevicesPayload(Triple("AA:BB:CC:DD:EE:FF", 1, "Other Phone"))))
        val devices = session.groups.flatMap { it.settings }.filterIsInstance<Setting.DeviceList>().single()
        assertEquals(1, devices.entries.size)
        assertEquals("Other Phone", devices.entries.single().name)
        assertTrue(devices.entries.single().connected)
        assertEquals("AA:BB:CC:DD:EE:FF", devices.entries.single().id)
    }

    @Test
    fun dualConnectionEnableNeedsTheLocalMacFirst() {
        val session = VivoSession(null)
        // Before 608 answers, PairFree has no MAC to send: the change refuses rather than writing garbage.
        assertNull(session.change(SettingChange.Toggle(key(VivoCommands.DUAL_CONNECTION_ENABLE), true)))
    }

    @Test
    fun dualConnectionEnableWritesThisPhonesMacAndTheFlagOn332() {
        val session = VivoSession(null)
        session.feed(reply(VivoCommands.LOCAL_MAC, byteArrayOf(0, 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte(), 0)))
        val out = session.change(SettingChange.Toggle(key(VivoCommands.DUAL_CONNECTION_ENABLE), true))
        assertNotNull(out)
        val packet = VivoParser().feed(out!!.single()).single()
        assertEquals(cmd(VivoCommands.DUAL_CONNECTION_ENABLE).set, packet.asked)
        assertArrayEquals(byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte(), 1), packet.payload)
    }

    @Test
    fun removingTheOtherDeviceWritesBothMacsOn333AndNeverRemovesThisPhone() {
        val session = VivoSession(null)
        session.feed(reply(VivoCommands.LOCAL_MAC, byteArrayOf(0, 0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0)))
        session.feed(reply(VivoCommands.DUAL_CONNECTION_DEVICES, dualDevicesPayload(Triple("AA:BB:CC:DD:EE:FF", 1, "Other Phone"))))
        // Removing this phone's own entry is refused: that goes through the enable toggle instead.
        assertNull(session.change(SettingChange.Remove(key(VivoCommands.DUAL_CONNECTION_DEVICES), "11:11:11:11:11:11")))
        val out = session.change(SettingChange.Remove(key(VivoCommands.DUAL_CONNECTION_DEVICES), "AA:BB:CC:DD:EE:FF"))
        assertNotNull(out)
        val packet = VivoParser().feed(out!!.single()).single()
        assertEquals(cmd(VivoCommands.DUAL_CONNECTION_REMOVE).set, packet.asked)
        assertArrayEquals(
            byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte(), 0x11, 0x11, 0x11, 0x11, 0x11, 0x11),
            packet.payload,
        )
    }

    @Test
    fun creatingAPresetSavesThenActivatesWithOperationType1() {
        val session = VivoSession(null)
        session.feed(reply(VivoCommands.CUSTOMIZED_SOUND_EFFECT, soundEffectPayload()))
        val bands = List(10) { it * 10 }
        val out = session.change(SettingChange.Preset(key(VivoCommands.CUSTOMIZED_SOUND_EFFECT), "", SettingChange.PresetAction.CREATE, "My profile", bands))
        assertNotNull(out)
        assertEquals(2, out!!.size)
        val save = VivoParser().feed(out[0]).single()
        val activate = VivoParser().feed(out[1]).single()
        assertEquals(cmd(VivoCommands.CUSTOMIZED_SOUND_EFFECT).set, save.asked)
        assertEquals(cmd(VivoCommands.AUDIO_EFFECT).set, activate.asked)
        // save: id(4) + state(1)=1 + operationType(1)=1(create) + 10 params + nameLength + name.
        assertEquals(1, save.payload[4].toInt())
        assertEquals(1, save.payload[5].toInt())
        assertArrayEquals(ByteArray(10) { bands[it].toByte() }, save.payload.copyOfRange(6, 16))
        assertEquals("My profile", save.payload.copyOfRange(17, 17 + save.payload[16]).decodeToString())
        // activate: the same body, prefixed with the custom-sound command byte (16).
        assertEquals(16, activate.payload[0].toInt())
        assertArrayEquals(save.payload, activate.payload.copyOfRange(1, activate.payload.size))
        // The groups now show the new slot active and the plain preset cleared.
        val presets = session.groups.flatMap { it.settings }.filterIsInstance<Setting.Presets>().single()
        assertEquals(1, presets.slots.size)
        assertEquals("My profile", presets.slots.single().name)
        assertEquals(presets.slots.single().id, presets.activeId)
    }

    @Test
    fun aFourthSlotIsRefused() {
        val session = VivoSession(null)
        session.feed(reply(VivoCommands.CUSTOMIZED_SOUND_EFFECT, soundEffectPayload(Triple(1L, 0, "A"), Triple(2L, 0, "B"), Triple(3L, 1, "C"))))
        assertNull(session.change(SettingChange.Preset(key(VivoCommands.CUSTOMIZED_SOUND_EFFECT), "", SettingChange.PresetAction.CREATE, "D", List(10) { 50 })))
    }

    @Test
    fun selectingAnExistingSlotActivatesWithoutSavingAndOperationType0() {
        val session = VivoSession(null)
        session.feed(reply(VivoCommands.CUSTOMIZED_SOUND_EFFECT, soundEffectPayload(Triple(42L, 1, "First"), Triple(99L, 0, "Second"))))
        val out = session.change(SettingChange.Preset(key(VivoCommands.CUSTOMIZED_SOUND_EFFECT), "99", SettingChange.PresetAction.SELECT))
        assertNotNull(out)
        assertEquals(1, out!!.size)
        val activate = VivoParser().feed(out.single()).single()
        assertEquals(cmd(VivoCommands.AUDIO_EFFECT).set, activate.asked)
        assertEquals(16, activate.payload[0].toInt())
        assertEquals(1, activate.payload[5].toInt()) // state
        assertEquals(0, activate.payload[6].toInt()) // operationType SELECT
        val presets = session.groups.flatMap { it.settings }.filterIsInstance<Setting.Presets>().single()
        assertEquals("99", presets.activeId)
    }

    @Test
    fun deletingASlotSavesOnlyWithState0AndOperationType3() {
        val session = VivoSession(null)
        session.feed(reply(VivoCommands.CUSTOMIZED_SOUND_EFFECT, soundEffectPayload(Triple(7L, 1, "Gone"))))
        val out = session.change(SettingChange.Preset(key(VivoCommands.CUSTOMIZED_SOUND_EFFECT), "7", SettingChange.PresetAction.DELETE))
        assertNotNull(out)
        assertEquals(1, out!!.size)
        val save = VivoParser().feed(out.single()).single()
        assertEquals(cmd(VivoCommands.CUSTOMIZED_SOUND_EFFECT).set, save.asked)
        assertEquals(0, save.payload[4].toInt()) // state
        assertEquals(3, save.payload[5].toInt()) // operationType DELETE
        val presets = session.groups.flatMap { it.settings }.filterIsInstance<Setting.Presets>().single()
        assertTrue(presets.slots.isEmpty())
        assertNull(presets.activeId)
    }

    @Test fun theLinkAloneLogsASentMessage() {
        val session = VivoSession(null)
        assertNull(session.describe(session.start().first()))
    }
}
