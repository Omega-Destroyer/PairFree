package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DellTest {
    @Test
    fun catalogueRecognizesAllNineWithIndependentProductIds() {
        assertEquals(DELL_CATALOG.keys, DellProduct.entries.map { it.name }.toSet())
        assertEquals(9, DellProduct.entries.map { it.productId }.toSet().size)
        for (product in DellProduct.entries) {
            assertEquals(product, DellProduct.fromId(product.productId.lowercase()))
            for (alias in product.model.names) {
                assertEquals(Maker.DELL, Identify.maker(alias, emptyList()))
                assertEquals(product, DellProduct.fromName(alias))
            }
            val talk = DellTalk(product)
            assertTrue(talk.start().all(talk::allowed))
            assertFalse(talk.allowed(RacePacket.of(0x1101, 0x96, 0)))
            assertFalse(talk.allowed(RacePacket.of(0x0101, 0)))
            assertFalse(talk.allowed(RacePacket.nvRead(0xf500, 100)))
        }
        assertEquals(Maker.DELL, Identify.maker("LEA-Dell WL5024 Headset", emptyList()))
        assertNull(Identify.maker("Dell Laptop", listOf(JblRace.SPP_UUID)))
    }

    @Test
    fun fragmentedEarbudBatteryUsesPhysicalSidesAndCaseNotification() {
        val talk = DellTalk(DellProduct.EB525)
        val right = reply(JblRace.BATTERY, 0, 0, 80)
        assertArrayEquals(byteArrayOf(5, 0x5a, 3, 0, 0xd6.toByte(), 0x0c, 0), talk.poll()[1].bytes())
        assertFalse(talk.feed(right.copyOf(5)).changed)
        assertFalse(talk.feed(right.copyOfRange(5, right.size)).changed)
        assertNull(talk.state.batteryRight)
        val channel = reply(JblRace.AGENT_CHANNEL, 0, 1)
        val partner = reply(JblRace.BATTERY, 0, 1, 66)
        val case = reply(JblRace.MMI_GET, 103, 0, 0, 74, type = JblRace.TYPE_INDICATION)
        assertTrue(talk.feed(channel + partner + case).changed)
        assertEquals(66, talk.state.batteryLeft)
        assertEquals(80, talk.state.batteryRight)
        assertEquals(74, talk.state.batteryCase)
        assertTrue(talk.poll().contains(RacePacket.of(0x0cc7)))
        assertTrue(talk.feed(reply(0x0cc7, 0, 0xd0, 0xc6, 0xc9, 0, 0, 0xaa)).changed)
        assertEquals(73, talk.state.batteryCase)
        assertFalse(talk.feed(reply(0x0cc7, 0, 0xd0, 0xc6, 0x49)).changed)
        assertFalse(talk.feed(reply(0x0cc7, 0, 0xd0, 0xc6, 0xff)).changed)
        assertTrue(talk.feed(reply(0x0cc7, 0, 0xd0, 0xc6, 0x80)).changed)
        assertEquals(0, talk.state.batteryCase)
        assertFalse(talk.feed(reply(JblRace.BATTERY, 0, 1, 255)).changed)
    }

    @Test
    fun onlyEarbudsQueryCaseFirmwareAndOnlyAcceptTheVersionSelector() {
        val earbuds = DellTalk(DellProduct.EB525)
        val headset = DellTalk(DellProduct.WL727)
        val request = RacePacket.of(0x0cc8, 0, 5)
        assertTrue(earbuds.start().contains(request))
        assertFalse(headset.allowed(request))
        val text = "0x123".encodeToByteArray()
        val idReply = RacePacket(0x0cc8, byteArrayOf(0, 0, 3) + text, JblRace.TYPE_RESPONSE)
        val fwReply = RacePacket(0x0cc8, byteArrayOf(0, 0, 5) + text + ByteArray(12), JblRace.TYPE_RESPONSE)
        assertFalse(earbuds.answers(request, idReply))
        assertFalse(earbuds.feed(idReply.bytes()).changed)
        assertTrue(earbuds.answers(request, fwReply))
        assertTrue(earbuds.feed(fwReply.bytes()).changed)
        assertFalse(headset.feed(fwReply.bytes()).changed)
        assertEquals(
            Setting.Information("dell_case_firmware", "1.2.3"),
            earbuds.groups.flatMap { it.settings }.filterIsInstance<Setting.Information>().single(),
        )
    }

    @Test
    fun customAncUsesDifferentWriteAndReadFieldOrderAndOnlyOffersAdaptiveOnTwoModels() {
        val capable = listOf(DellProduct.EB525, DellProduct.WL527, DellProduct.WL727)
        val read = RacePacket.of(0x46)
        val adaptive = RacePacket.of(0x45, 0, 5)
        for (product in DellProduct.entries) {
            val talk = DellTalk(product)
            assertEquals(product in capable, talk.start().contains(read))
            assertFalse(talk.allowed(adaptive))
            assertNull(talk.set(Command.ANC_MODE, 1))
            assertFalse(talk.feed(reply(0x46, 1, 5, 0)).changed)
            assertEquals(product in capable, talk.feed(reply(0x46, 0, 5, 0)).changed)
            if (product !in capable) continue
            val supportsAdaptive = product != DellProduct.EB525
            assertEquals(1, talk.state.number(Command.ANC_MODE))
            val toggle = Setting.Toggle("dell_adaptive_anc", true)
            val rows = talk.groups.flatMap { it.settings }
            assertEquals(supportsAdaptive, toggle in rows)
            assertEquals(adaptive.takeIf { supportsAdaptive }, talk.change(SettingChange.Toggle(toggle.key, true))?.single())
            assertEquals(supportsAdaptive, talk.allowed(adaptive))
            if (supportsAdaptive) {
                val disable = talk.change(SettingChange.Toggle(toggle.key, false))!!.single()
                assertEquals(RacePacket.of(0x45, 0, 1), disable)
                assertTrue(talk.allowed(disable))
            }
            assertTrue(talk.feed(reply(0x46, 0, 2, 0x30)).changed)
            assertEquals(
                Setting.Level("dell_transparency_level", 3, 1, 5),
                talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Level>().single(),
            )
            assertNull(talk.change(SettingChange.Toggle(toggle.key, true)))
            val change = talk.change(SettingChange.Level("dell_transparency_level", 5))!!.single()
            assertArrayEquals(byteArrayOf(5, 0x5a, 4, 0, 0x45, 0, 0x50, 2), change.bytes())
            assertTrue(talk.allowed(change))
            assertFalse(talk.allowed(RacePacket.of(0x45, 2, 0x50)))
            assertFalse(talk.allowed(RacePacket.of(JblRace.ANC, 0, 0x0b)))
            assertNull(talk.change(SettingChange.Level("dell_transparency_level", 0)))
            assertEquals(listOf(read), talk.takeReadBacks())
            assertEquals(RacePacket.of(0x45, 0, 1), talk.set(Command.ANC_MODE, 1)?.single())
        }
    }

    @Test
    fun settingsRequireAValidReadAndUseExactPayloads() {
        val talk = DellTalk(DellProduct.WL7024)
        val light = SettingChange.Toggle("dell_busy_light", true)
        assertNull(talk.change(light))
        talk.feed(reply(0x23, 1, 0))
        assertNull(talk.change(light))
        talk.feed(reply(0x23, 0, 0))
        assertEquals(RacePacket.of(0x22, 1), talk.change(light)!!.single())
        assertEquals(listOf(RacePacket.of(0x23)), talk.takeReadBacks())
        talk.feed(reply(0x21, 0, 0x75, 0x80))
        val paused = talk.change(SettingChange.Toggle("dell_wear_pause", true))!!.single()
        assertEquals(RacePacket.of(0x20, 0x77, 0x80), paused)
        assertTrue(talk.allowed(paused))
        assertFalse(talk.allowed(RacePacket.of(0x20, 1, 0)))
        talk.feed(reply(0x2b, 0, 0x79, 0))
        val timeout = talk.change(SettingChange.Choice("dell_auto_off", "480"))!!.single()
        assertEquals(RacePacket.of(0x2a, 0x81, 0x07), timeout)
        assertTrue(talk.allowed(timeout))
        assertNull(talk.change(SettingChange.Choice("dell_auto_off", "35")))
    }

    @Test
    fun sidetoneReadsKeepTheSwitchAndLevelSeparate() {
        val talk = DellTalk(DellProduct.WL527)
        val changes = SettingChange.Level("dell_sidetone_level", 4)
        talk.feed(reply(JblRace.CONFIG_GET, 0, 6, 0, 2, 0))
        assertNull(talk.change(changes))
        talk.feed(reply(JblRace.CONFIG_GET, 0, 7, 0, 1))
        val frames = talk.change(changes)!!
        assertEquals(listOf(RacePacket.configSet(7, 1), RacePacket.configSet(6, 4, 0)), frames)
        assertTrue(frames.all(talk::allowed))
        assertEquals(listOf(RacePacket.configGet(7), RacePacket.configGet(6)), talk.takeReadBacks())
    }

    @Test
    fun gestureRewriteUsesExactSevenBytesAndTheReportedContext() {
        val talk = DellTalk(DellProduct.EB525)
        talk.feed(reply(0x2d, 0, 2, 0x13, 0, 0, 0, 4, 7, 0, 4, 0, 0, 0, 4, 6, 1))
        val settings = talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>()
        assertEquals("next", settings.single { it.key == "dell_gesture_left_double" }.value)
        assertEquals("answer", settings.single { it.key == "dell_gesture_right_double_call" }.value)
        val change = talk.change(SettingChange.Choice("dell_gesture_left_double", "previous"))!!.single()
        assertArrayEquals(byteArrayOf(5, 0x5a, 9, 0, 0x2c, 0, 0x14, 0, 0, 0, 4, 7, 0), change.bytes())
        assertTrue(talk.allowed(change))
        assertNull(talk.change(SettingChange.Choice("dell_gesture_left_double", "answer")))
        assertFalse(talk.allowed(RacePacket.of(0x2c, 0x14, 0, 0, 0, 0, 7, 0)))
        assertFalse(DellTalk(DellProduct.WL127).allowed(change))
    }

    @Test
    fun firmwareReadsGateNoiseAndPeqAndChooseActualPresetIndices() {
        val talk = DellTalk(DellProduct.WL7024)
        talk.feed(reply(JblRace.MMI_GET, 5, 0, 0, 0))
        assertNull(talk.set(Command.ANC_MODE, 1))
        talk.feed(nv("AB158x".encodeToByteArray()))
        val readPath = talk.takeOutbox().single()
        assertEquals(RacePacket.nvRead(0xe401, 1000), readPath)
        assertTrue(talk.allowed(readPath))
        assertEquals(RacePacket.of(JblRace.ANC, 0, 0x0a, 1, 0), talk.set(Command.ANC_MODE, 1)!!.first())
        talk.feed(nv(byteArrayOf(1, 0, 0, 0, 2, 0xe4.toByte())))
        assertEquals(RacePacket.nvRead(0xe402, 1000), talk.takeOutbox().single())
        talk.feed(nv(byteArrayOf(2, 0, 1, 0, 0, 0, 0x10, 0xe4.toByte(), 1, 0, 0, 0, 0x11, 0xe4.toByte())))
        assertEquals(RacePacket.mmiGet(0), talk.takeOutbox().single())
        talk.feed(reply(JblRace.MMI_GET, 0, 0, 0, 1))
        assertEquals(listOf("Default", "Bass Boost"), talk.bandEq.eqPresetNames)
        val preset = talk.bandEq.eqPresetFrames("Bass Boost")!!.single()
        assertArrayEquals(byteArrayOf(5, 0x5a, 5, 0, 0, 9, 0, 0, 2), preset)
        assertNull(talk.bandEq.eqPresetFrames("Speech Boost"))
        val curve = RaceParser().feed(talk.bandEq.eqCustomFrames(listOf(0, 1, 2, 1, 0))!!.single()).single()
        assertEquals(JblRace.PEQ_REALTIME, curve.id)
        assertEquals(2, curve.payload.u8(1))
        assertEquals(1, curve.payload.u16(5))
        assertTrue(talk.isEqWrite(curve))
        talk.bytes(curve)
        assertTrue(talk.feed(reply(JblRace.PEQ_REALTIME, 0)).changed)
        assertEquals(listOf(0, 1, 2, 1, 0), talk.bandEq.eqReport?.gains)
    }

    @Test
    fun selectingAnExistingCustomSlotReadsItsStoredCurveWithoutWritingNv() {
        val talk = DellTalk(DellProduct.WL727)
        val path = byteArrayOf(1, 0, 0, 0, 2, 0xe4.toByte())
        val subset = byteArrayOf(2, 0, 1, 0, 0, 0, 0x10, 0xe4.toByte(), 1, 0, 0, 0, 0x2d, 0xe4.toByte())
        talk.feed(nv("AB158x".encodeToByteArray()))
        repeat(2) { attempt ->
            assertEquals(RacePacket.nvRead(0xe401, 1000), talk.takeOutbox().single())
            talk.feed(nv(path))
            assertEquals(RacePacket.nvRead(0xe402, 1000), talk.takeOutbox().single())
            talk.feed(nv(subset))
            assertEquals(RacePacket.mmiGet(0), talk.takeOutbox().single())
            talk.feed(reply(JblRace.MMI_GET, 0, 0, 0, attempt + 1))
            if (attempt == 0) {
                assertEquals(listOf("Default", "Custom 2"), talk.bandEq.eqPresetNames)
                assertEquals("Default", talk.bandEq.eqReport?.preset)
                assertNull(talk.bandEq.eqPresetFrames("Custom 1"))
                val select = RaceParser().feed(talk.bandEq.eqPresetFrames("Custom 2")!!.single()).single()
                assertEquals(RacePacket.of(0x0900, 0, 0, 2), select)
                assertTrue(talk.isEqWrite(select))
                assertEquals(listOf(RacePacket.mmiGet(0)), talk.eqReadBack(listOf(select)))
                talk.feed(reply(JblRace.MMI_GET, 0, 0, 0, 2))
            }
        }
        assertEquals(RacePacket.nvRead(0xef01, 1000), talk.takeOutbox().single())
        assertFalse(talk.allowed(RacePacket.of(JblRace.NV_WRITE, 1, 0xef, 1, 0, 0, 0, 0)))
        val curve = ByteArray(185)
        curve[0] = 1
        for ((band, hz) in listOf(125, 250, 1000, 4000, 8000).withIndex()) {
            val at = 5 + band * 18
            curve[at] = 1
            curve[at + 1] = 2
            for ((field, number) in listOf(hz * 100, 200, hz * 100, 100).withIndex()) {
                for (b in 0..3) curve[at + 2 + field * 4 + b] = (number shr (b * 8)).toByte()
            }
        }
        assertTrue(talk.feed(nv(curve)).changed)
        assertEquals("Custom 2", talk.bandEq.eqReport?.preset)
        assertEquals(List(5) { 2 }, talk.bandEq.eqReport?.gains)
        assertTrue(talk.takeOutbox().isEmpty())
    }

    private fun nv(data: ByteArray): ByteArray =
        RacePacket(JblRace.NV_READ, byteArrayOf(data.size.toByte(), (data.size shr 8).toByte()) + data, JblRace.TYPE_RESPONSE).bytes()

    private fun reply(id: Int, vararg data: Int, type: Int = JblRace.TYPE_RESPONSE): ByteArray =
        RacePacket(id, ByteArray(data.size) { data[it].toByte() }, type).bytes()
}
