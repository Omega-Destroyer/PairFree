package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BaseusCatalogueTalkTest {
    @Test
    fun usesExactCatalogueNamesAndVendorRoutes() {
        assertEquals(141, BaseusModels.all.size)
        assertEquals(140, BaseusModels.all.count { it.supported })
        assertEquals(83, BaseusModels.all.count { it.transport == BaseusTransport.GATT })
        assertEquals(78, BaseusModels.all.count { it.gatt != null })
        assertEquals(Maker.BASEUS, Identify.maker("Bowie WX5 Pro", emptyList()))
        assertEquals("Baseus Bowie MC2 NC", product("Bowie MC2 NC").name)
        assertNull(BaseusModels.fromName("Baseus FloClip"))
        assertFalse(product("Bowie Test").supported)
    }

    @Test
    fun followsGattNotificationBoundariesAndGatesSplitGestureWrites() {
        val talk = BaseusTalk(product("Baseus Eli Sport 1"), maxWrite = 248)
        assertTrue(talk.start().all(talk::allowed))
        assertFalse(talk.allowed(hex("ba220103ff")))
        talk.feed(hex("aa024b004601"))
        talk.feed(hex("aa274f"))
        talk.feed(hex("aa21010203"))
        assertEquals(75, talk.state.batteryLeft)
        assertEquals(70, talk.state.batteryRight)
        assertEquals(79, talk.state.batteryCase)
        val leftTriple = SettingChange.Choice("baseus_gesture_0_1", "next_track")
        val frames = talk.change(leftTriple)!!
        assertArrayEquals(hex("ba220103ff"), frames.first())
        assertTrue(frames.all(talk::allowed))
        assertFalse(talk.allowed(hex("ba220103ff00")))
        assertFalse(talk.allowed(hex("ba22010102")))
        assertFalse(talk.allowed(hex("ba80")))
    }

    @Test
    fun wrapsRequestsAndParsesFragmentedCrcCheckedStatusRecords() {
        val talk = BaseusTalk(product("Baseus Bowie MC2 NC"))
        assertArrayEquals(hex("789c000a020101ff2993"), talk.bytes(hex("ba01")))
        assertArrayEquals(hex("789c000a02010102a852"), talk.bytes(hex("ba02")))
        assertArrayEquals(hex("789c000a020101307dd3"), talk.bytes(hex("ba30")))
        val status = wrappedReply("020106021e001f010219")  // wrong record layout
        assertFalse(talk.feed(status).changed)
        val combined = wrappedReply("020105024b004601031900") // second record is truncated
        assertFalse(talk.feed(combined).changed)
        val battery = wrappedReply("020105024b004601")
        assertFalse(talk.feed(battery.copyOfRange(0, 4)).changed)
        assertTrue(talk.feed(battery.copyOfRange(4, battery.size)).changed)
        assertEquals(75, talk.state.batteryLeft)
        val damaged = wrappedReply("0201050264006401")
        damaged[8] = 0x55
        assertFalse(talk.feed(damaged).changed)
        assertEquals(75, talk.state.batteryLeft)
        val v2 = wrappedReply("0201028b01")
        talk.feed(v2)
        assertTrue(talk.takeOutbox().any { it.contentEquals(hex("ba8c0000")) })
    }

    @Test
    fun usesTheApkGridAndAcknowledgesCustomEq() {
        val model = product("Baseus Bowie MC2 NC")
        val talk = BaseusTalk(model)
        val smallMtu = BaseusTalk(product("Bowie H1"), maxWrite = 20)
        smallMtu.feed(hex("aa3000"))
        assertNull(smallMtu.eqCustomFrames(List(8) { 0 }))
        talk.feed(wrappedReply("0201023000024200"))
        assertEquals(listOf(65, 125, 250, 500, 1000, 2000, 5000, 12000), talk.eqBandsHz)
        val eqFrames = talk.eqCustomFrames(List(8) { 1 })!!
        assertArrayEquals(hex("ba3165410082000c000100"), eqFrames.first().copyOf(11))
        assertTrue(eqFrames.all(talk::allowed))
        talk.bytes(eqFrames.first())
        talk.feed(wrappedReply("0201023101023065"))
        assertEquals(List(8) { 1.0 }, talk.eqReport?.gainsDb)
    }

    @Test
    fun separatesAlarmProtocolFromAudioCommands() {
        val talk = BaseusSleepTalk()
        assertArrayEquals(hex("55aa000801019455"), talk.start().first())
        assertTrue(talk.start().all(talk::allowed))
        assertFalse(talk.allowed(hex("ba02")))
        talk.feed(BaseusWire.alarm(6, 1, byteArrayOf(70)))
        talk.feed(BaseusWire.alarm(0x13, 1, byteArrayOf(1)))
        val group = talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().single()
        assertEquals("standard", group.value)
        assertEquals(70, talk.state.batteryLeft)
        val toggle = talk.change(SettingChange.Choice(group.key, "enhanced"))!!
        assertEquals(2, toggle.count(talk::allowed))
    }

    private fun product(name: String): BaseusProduct = requireNotNull(BaseusModels.fromName(name))
    private fun hex(text: String): ByteArray = text.hexBytes()
    private fun wrappedReply(content: String): ByteArray {
        val body = hex(content)
        val frame = pa(0x78, 0x9c) + (body.size + 6).be16() + body
        return frame + BaseusWire.crc(frame).be16()
    }
}
