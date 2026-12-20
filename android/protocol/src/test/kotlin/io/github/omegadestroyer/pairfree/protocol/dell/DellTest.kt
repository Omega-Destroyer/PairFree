package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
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
    fun theEarbudsGetThePhonesLocalTimeAsTheAppSendsIt() {
        val clock = io.github.omegadestroyer.pairfree.protocol.jbl.JblWallClock(2026, 12, 20, 0, 9, 5, 7)
        val talk = DellTalk(DellProduct.EB525) { clock }
        val write = RacePacket.of(0x0cc9, 20, 26, 12, 20, 9, 5, 7, 0)
        assertTrue(write in talk.start())
        assertTrue(talk.allowed(write))
        assertFalse(talk.allowed(RacePacket.of(0x0cc9, 20, 26, 12, 20, 9, 5, 7, 1)))
        assertTrue(DellTalk(DellProduct.WL727) { clock }.start().none { it.id == 0x0cc9 })
        assertTrue(DellTalk(DellProduct.EB525).start().none { it.id == 0x0cc9 })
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
            assertEquals(product in capable, talk.feed(reply(0x46, 1, 5, 0)).changed)
            assertFalse(talk.feed(reply(0x46, 0, 5, 0)).changed)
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
    fun caseChargingComesFromAnEarbudNotificationAndPreservesTheBatteryValue() {
        val talk = DellTalk(DellProduct.EB525)
        val headset = DellTalk(DellProduct.WL527)
        fun chargeRows(t: DellTalk) = t.groups.flatMap { it.settings }.filter { it.key == "dell_case_charging" }
        talk.feed(reply(0x0cc7, 0, 0xc1, 0xc2, 0xce))
        assertEquals(78, talk.state.batteryCase)
        assertTrue(chargeRows(talk).isEmpty())
        assertFalse(talk.feed(reply(0x0090, 0, 1, 0, type = JblRace.TYPE_INDICATION)).changed)
        assertFalse(talk.feed(reply(0x0090, 0, 3, 0, 1, type = JblRace.TYPE_INDICATION)).changed)
        assertFalse(talk.feed(reply(0x0090, 0, 1, 0, 1)).changed)
        val charging = reply(0x0090, 0xa5, 1, 0x20, 5, type = JblRace.TYPE_INDICATION)
        assertTrue(talk.feed(charging).changed)
        assertFalse(headset.feed(charging).changed)
        assertEquals(Setting.Information("dell_case_charging", "charging"), chargeRows(talk).single())
        assertFalse(talk.feed(charging).changed)
        assertTrue(talk.feed(reply(0x0090, 0xa5, 1, 0x20, 4, type = JblRace.TYPE_INDICATION)).changed)
        assertEquals(Setting.Information("dell_case_charging", "idle"), chargeRows(talk).single())
        assertEquals(78, talk.state.batteryCase)
    }

    @Test
    fun findSoundIsSupportedOnThreeProductsAndFailedStopCanBeRetried() {
        val supported = setOf(DellProduct.EB525, DellProduct.WL327, DellProduct.WL527)
        val action = SettingChange.Press("dell_find_sound")
        val start = RacePacket.of(0x002e, 0, 1)
        val stop = RacePacket.of(0x002e, 0, 0)
        for (product in DellProduct.entries) {
            val talk = DellTalk(product)
            assertNull(talk.change(action))
            assertFalse(talk.allowed(start))
            assertFalse(talk.start().contains(start))
            talk.feed(reply(JblRace.FIRMWARE, 0, 0, 3, 0x31, 0x2e, 0x30))
            assertEquals(product in supported, talk.allowed(start))
            assertFalse(talk.allowed(RacePacket.of(0x002e, 1, 1)))
            if (product !in supported) {
                assertNull(talk.change(action))
                continue
            }
            assertEquals(start, talk.change(action)?.single())
            assertArrayEquals(byteArrayOf(5, 0x5a, 4, 0, 0x2e, 0, 0, 1), talk.bytes(start))
            talk.unanswered(start)
            assertTrue(talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Action>().single().active)
            assertEquals(stop, talk.change(action)?.single())
            talk.bytes(stop)
            assertTrue(talk.feed(reply(0x002e, 1)).changed)
            assertTrue(talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Action>().single().active)
            assertEquals(stop, talk.change(action)?.single())
            talk.bytes(stop)
            assertFalse(talk.feed(reply(0x002e, 0)).changed)
            assertFalse(talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Action>().single().active)
        }
    }

    @Test
    fun wl727RecognizesTheCombinedNoiseModeFromReadsAndHardwareEvents() {
        val talk = DellTalk(DellProduct.WL727)
        val other = DellTalk(DellProduct.WL527)
        val flags = reply(0x0090, 0xa5, 3, 0x70, 0, type = JblRace.TYPE_INDICATION)
        val focus = Setting.Information("dell_conversation_focus", "active")
        assertFalse(talk.feed(flags).changed)
        assertTrue(talk.feed(reply(0x0046, 0, 3, 0)).changed)
        assertTrue(focus in talk.groups.flatMap { it.settings })
        assertNull(talk.state.number(Command.ANC_MODE))
        assertFalse(talk.allowed(RacePacket.of(0x0045, 0, 3)))
        assertEquals(RacePacket.of(0x0045, 0, 1), talk.set(Command.ANC_MODE, 1)?.single())
        assertTrue(talk.feed(reply(0x0090, 0xa5, 3, 0x50, 0, type = JblRace.TYPE_INDICATION)).changed)
        assertEquals(1, talk.state.number(Command.ANC_MODE))
        assertTrue(Setting.Toggle("dell_adaptive_anc", true) in talk.groups.flatMap { it.settings })
        assertTrue(talk.feed(flags).changed)
        assertTrue(focus in talk.groups.flatMap { it.settings })
        assertTrue(talk.feed(reply(0x0090, 0xa5, 3, 0x20, 0, type = JblRace.TYPE_INDICATION)).changed)
        assertEquals(2, talk.state.number(Command.ANC_MODE))
        other.feed(reply(0x0046, 0, 1, 0))
        assertFalse(other.feed(flags).changed)
        assertEquals(1, other.state.number(Command.ANC_MODE))
    }

    @Test
    fun quickPauseUsesBothBitsAndKeepsOtherWearFlags() {
        val talk = DellTalk(DellProduct.WL7024)
        val toggle = SettingChange.Toggle("dell_quick_pause", true)
        val sensitivity = SettingChange.Toggle("dell_quick_pause_sensitivity", true)
        assertNull(talk.change(toggle))
        talk.feed(reply(0x21, 0, 0x0d, 0xa0))
        assertNull(talk.change(sensitivity))
        val enable = talk.change(toggle)!!.single()
        assertEquals(RacePacket.of(0x20, 0x1d, 0xa0), enable)
        assertTrue(talk.allowed(enable))
        assertFalse(talk.allowed(RacePacket.of(0x20, 0x3d, 0xa0)))
        assertEquals(listOf(RacePacket.of(0x21)), talk.takeReadBacks())
        talk.feed(reply(0x21, 0, 0x1d, 0xa0))
        assertTrue(Setting.Toggle(toggle.key, true) in talk.groups.flatMap { it.settings })
        val high = talk.change(sensitivity)!!.single()
        assertEquals(RacePacket.of(0x20, 0x2d, 0xa0), high)
        assertTrue(talk.allowed(high))
        talk.feed(reply(0x21, 0, 0x2d, 0xa0))
        assertTrue(Setting.Toggle(toggle.key, true) in talk.groups.flatMap { it.settings })
        assertTrue(Setting.Toggle(sensitivity.key, true) in talk.groups.flatMap { it.settings })
        assertEquals(RacePacket.of(0x20, 0x0d, 0xa0), talk.change(toggle.copy(on = false))!!.single())
        talk.feed(reply(0x21, 0, 0x2c, 0xa0))
        assertTrue(Setting.Toggle(toggle.key, true, false) in talk.groups.flatMap { it.settings })
        assertNull(talk.change(toggle))
        assertNull(talk.change(sensitivity))
        val other = DellTalk(DellProduct.WL527)
        other.feed(reply(0x21, 0, 0x0d, 0xa0))
        assertNull(other.change(toggle))
        assertFalse(other.allowed(enable))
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

    @Test
    fun saveActiveCustomSlotChecksEveryStageAndReadsBackPersistentRecords() {
        verifySave(DellProduct.WL527)
        verifySave(DellProduct.EB525)
    }

    @Test
    fun createsFirstSlotFromStockWithoutChangingItsGroupAndUpdatesThePresetList() {
        verifySave(DellProduct.WL527, creates = true)
        verifySave(DellProduct.EB525, creates = true)
    }

    private fun verifySave(product: DellProduct, creates: Boolean = false) {
        val originalSubset = if (creates) dellEqSubset.copyOf(8).also { it[0] = 1 } else dellEqSubset
        val talk = liveEditOnStoredCustomSlot(product, originalSubset, if (creates) 1 else 2)
        val paired = product == DellProduct.EB525
        val destination = byteArrayOf(5, 7)
        val startSave = SettingChange.Press(if (creates) "dell_create_eq" else "dell_save_eq")
        assertEquals(!creates, "Custom 1" in talk.bandEq.eqPresetNames)
        if (creates) assertNull(talk.change(SettingChange.Press("dell_save_eq")))
        val oldMetadata = byteArrayOf(101, 0, 0, 0, 7, 0, 0, 0, 6, 0, 0, 0, 5, 0, 0, 0, 0, 0)
        val newMetadata = byteArrayOf(101, 0, 0, 0, -1, -1, -1, -1, 6, 0, 0, 0, 5, 0, 0, 0, 0, 0)
        var step = talk.change(startSave)!!.single()
        assertNull(talk.change(startSave))
        assertNull(talk.bandEq.eqPresetFrames("Default"))
        assertFalse(talk.feed(reply(JblRace.MMI_GET, 0, 0, 0, 1)).changed)
        assertTrue(talk.takeOutbox().isEmpty())
        fun advance(expected: RacePacket, response: ByteArray) {
            assertEquals(expected, step)
            assertTrue(talk.allowed(step))
            talk.bytes(step)
            talk.feed(response)
            step = talk.takeOutbox().single()
        }

        fun advancePeer(expected: RacePacket, response: ByteArray) {
            val command = RacePacket(JblRace.RELAY, destination + expected.bytes())
            assertEquals(command, step)
            val ack = RacePacket(JblRace.RELAY, destination + response, JblRace.TYPE_INDICATION)
            val wrong = RacePacket(JblRace.RELAY, byteArrayOf(5, 8) + response, JblRace.TYPE_INDICATION)
            assertTrue(talk.answers(step, ack))
            assertFalse(talk.answers(step, wrong))
            assertFalse(talk.answers(step, RacePacket(JblRace.RELAY, byteArrayOf(0), JblRace.TYPE_RESPONSE)))
            advance(command, ack.bytes())
        }

        val currentGroup = reply(JblRace.MMI_GET, 0, 0, 0, if (creates) 1 else 2)
        val readGroup = RacePacket.mmiGet(0)
        advance(readGroup, currentGroup)
        advance(RacePacket.nvRead(0xe401, 1000), nv(dellEqPath))
        advance(RacePacket.nvRead(0xe402, 1000), nv(originalSubset))
        if (!creates) advance(RacePacket.nvRead(0xef10, 1000), nv(oldMetadata))
        if (paired) {
            advance(RacePacket.of(JblRace.RELAY_DST), reply(JblRace.RELAY_DST, 1, 0, 5, 7))
            advancePeer(RacePacket.nvRead(0xe401, 1000), nv(dellEqPath))
            advancePeer(RacePacket.nvRead(0xe402, 1000), nv(originalSubset))
            if (!creates) advancePeer(RacePacket.nvRead(0xef10, 1000), nv(oldMetadata))
        }
        fun saveRecord(key: Int, peerReserveSize: Int? = null): ByteArray {
            val reserve = if (paired) RaceParser().feed(step.payload.copyOfRange(2, step.payload.size)).single() else step
            assertEquals(0x0a03, reserve.id)
            if (paired) advancePeer(reserve, reply(0x0a03, 1)) else advance(reserve, reply(0x0a03, 1))
            val write = if (paired) RaceParser().feed(step.payload.copyOfRange(2, step.payload.size)).single() else step
            assertEquals(JblRace.NV_WRITE, write.id)
            assertEquals(key, write.payload.u16(0))
            val record = write.payload.copyOfRange(2, write.payload.size)
            assertEquals(if (paired) peerReserveSize ?: record.size else record.size, reserve.payload.u16(0))
            if (paired) {
                advancePeer(write, reply(JblRace.NV_WRITE, 0))
                advance(RacePacket.of(0x0a03, record.size and 255, record.size shr 8), reply(0x0a03, 1))
            }
            advance(write, reply(JblRace.NV_WRITE, 0))
            return record
        }

        val ui = saveRecord(0xef00)
        assertArrayEquals(byteArrayOf(1, 0, 0, 0, 0, 1, 2), ui.copyOf(7))
        assertEquals(12500, ui.u16(7))
        assertEquals(300, ui.u16(11))
        if (creates) assertArrayEquals(newMetadata, saveRecord(0xef10, peerReserveSize = 185))
        val coefficients = saveRecord(0xe42c)
        assertEquals(2, coefficients.u16(0))
        assertArrayEquals(dellEqSubset, saveRecord(0xe402))
        val reservePath = RacePacket.of(0x0a03, dellEqPath.size, 0)
        val status = RacePacket.of(0x09fd, 0, 0x2c, 0xe4)
        if (paired) advancePeer(reservePath, reply(0x0a03, 1))
        advance(reservePath, reply(0x0a03, 1))
        if (paired) advancePeer(status, reply(0x09fd, 0))
        advance(status, reply(0x09fd, 0))
        advance(RacePacket.nvRead(0xe401, 1000), nv(dellEqPath))
        advance(RacePacket.nvRead(0xe402, 1000), nv(dellEqSubset))
        advance(RacePacket.nvRead(0xef00, 1000), nv(ui))
        if (creates) advance(RacePacket.nvRead(0xef10, 1000), nv(newMetadata))
        advance(RacePacket.nvRead(0xe42c, 1000), nv(coefficients))
        if (paired) {
            advancePeer(RacePacket.nvRead(0xe401, 1000), nv(dellEqPath))
            advancePeer(RacePacket.nvRead(0xe402, 1000), nv(dellEqSubset))
            advancePeer(RacePacket.nvRead(0xef00, 1000), nv(ui))
            if (creates) advancePeer(RacePacket.nvRead(0xef10, 1000), nv(newMetadata))
            advancePeer(RacePacket.nvRead(0xe42c, 1000), nv(coefficients))
        }
        advance(RacePacket.of(JblRace.MMI_SET, 0, 0, 2), reply(JblRace.MMI_SET, 0, 0, 0))
        assertEquals(readGroup, step)
        talk.bytes(step)
        assertTrue(talk.feed(reply(JblRace.MMI_GET, 0, 0, 0, 2)).changed)
        assertTrue(talk.takeOutbox().isEmpty())
        assertTrue("Custom 1" in talk.bandEq.eqPresetNames)
        assertEquals("Custom 1", talk.bandEq.eqReport?.preset)
        assertEquals(listOf(3, 0, 0, 0, 0), talk.bandEq.eqReport?.gains)
        assertEquals(Setting.Information("dell_eq_save_status", "saved"),
            talk.groups.flatMap { it.settings }.single { it.key == "dell_eq_save_status" })
        assertNull(talk.change(startSave))
    }

    @Test
    fun saveRefusesAnUnexpectedSlotAndStopsBeforeWritingOnAReserveFailure() {
        val action = SettingChange.Press("dell_save_eq")
        val buds = liveEditOnStoredCustomSlot(DellProduct.EB525)
        var budStep = buds.change(action)!!.single()
        for (response in listOf(
            reply(JblRace.MMI_GET, 0, 0, 0, 2),
            nv(dellEqPath),
            nv(dellEqSubset),
            nv(byteArrayOf(101, 0, 0, 0, 7, 0, 0, 0, 6, 0, 0, 0, 5, 0, 0, 0, 0, 0)),
        )) {
            buds.bytes(budStep)
            buds.feed(response)
            budStep = buds.takeOutbox().single()
        }
        assertEquals(RacePacket.of(JblRace.RELAY_DST), budStep)
        buds.bytes(budStep)
        assertTrue(buds.feed(reply(JblRace.RELAY_DST, 1, 0)).changed)
        assertTrue(buds.takeOutbox().isEmpty())
        assertFalse(buds.allowed(RacePacket.of(JblRace.NV_WRITE, 0, 0xef, 1)))

        val talk = liveEditOnStoredCustomSlot(DellProduct.WL7024)
        val request = talk.change(action)!!.single()
        assertFalse(talk.unanswered(request))
        talk.bytes(request)
        talk.feed(reply(JblRace.MMI_GET, 0, 0, 0, 1))
        assertTrue(talk.takeOutbox().isEmpty())
        assertEquals("failed", (talk.groups.flatMap { it.settings }.single { it.key == "dell_eq_save_status" } as Setting.Information).value)

        var next = talk.change(action)!!.single()
        for (response in listOf(
            reply(JblRace.MMI_GET, 0, 0, 0, 2),
            nv(dellEqPath),
            nv(dellEqSubset),
            nv(byteArrayOf(101, 0, 0, 0, 7, 0, 0, 0, 6, 0, 0, 0, 5, 0, 0, 0, 0, 0)),
        )) {
            talk.bytes(next)
            talk.feed(response)
            next = talk.takeOutbox().single()
        }
        assertEquals(RacePacket.of(0x0a03, 185, 0), next)
        talk.bytes(next)
        assertTrue(talk.feed(reply(0x0a03, 0)).changed)
        assertTrue(talk.takeOutbox().isEmpty())
        assertFalse(talk.allowed(RacePacket.of(JblRace.NV_WRITE, 0, 0xef, 1)))
        val retry = talk.change(action)!!.single()
        talk.bytes(retry)
        assertTrue(talk.unanswered(retry))
        assertTrue(talk.takeOutbox().isEmpty())
    }

    @Test
    fun connectedDevicesComeFromBothHostReadsOnceEach() {
        val talk = DellTalk(DellProduct.WL527)
        assertTrue(talk.start().containsAll(listOf(RacePacket.of(0x0cc5), RacePacket.of(0x0cc6))))
        fun host(name: String) = ByteArray(7) + byteArrayOf(name.length.toByte(), 0, 0, 0) + name.encodeToByteArray()
        fun hosts(id: Int, vararg names: String) = RacePacket(
            id, names.fold(byteArrayOf(0)) { all, name -> all + host(name) }, JblRace.TYPE_RESPONSE,
        ).bytes()
        assertTrue(talk.feed(hosts(0x0cc5, "Phone")).changed)
        assertTrue(talk.feed(hosts(0x0cc6, "Phone", "Laptop")).changed)
        val row = talk.groups.flatMap { it.settings }.single { it.key == "dell_connected" }
        assertEquals(Setting.Information("dell_connected", "Phone, Laptop"), row)
        val short = RacePacket(0x0cc6, byteArrayOf(0) + host("Laptop").copyOf(13), JblRace.TYPE_RESPONSE)
        assertFalse(talk.feed(short.bytes()).changed)
    }

    @Test
    fun theUsersFrequencyAndQReachTheCurveAndTheStoredRecordWhileUntouchedBandsStayAsTheyWere() {
        val talk = liveEditOnStoredCustomSlot(DellProduct.WL527)
        val eq = talk.bandEq
        assertEquals(listOf(125, 250, 1000, 4000, 8000), eq.eqBaseBands.map { it.hz })
        assertEquals(List(5) { 1.0 }, eq.eqBaseBands.map { it.q })
        val gains = listOf(3.0, 0.0, 0.0, 0.0, 0.0)
        val defaults = eq.eqBaseBands.map { EqBandTune(it.hz, it.q) }
        assertArrayEquals(eq.eqCustomFramesDb(gains, 0)!!.single(), eq.eqTunedFrames(gains, defaults, 0)!!.single())
        val moved = listOf(EqBandTune(150, 2.0)) + defaults.drop(1)
        val curve = RaceParser().feed(eq.eqTunedFrames(gains, moved, 0)!!.single()).single()
        talk.bytes(curve)
        talk.feed(reply(JblRace.PEQ_REALTIME, 0))
        assertEquals(moved, eq.eqReport?.tune)

        var step = talk.change(SettingChange.Press("dell_save_eq"))!!.single()
        val metadata = byteArrayOf(101, 0, 0, 0, 7, 0, 0, 0, 6, 0, 0, 0, 5, 0, 0, 0, 0, 0)
        for (response in listOf(reply(JblRace.MMI_GET, 0, 0, 0, 2), nv(dellEqPath), nv(dellEqSubset), nv(metadata), reply(0x0a03, 1))) {
            talk.bytes(step)
            talk.feed(response)
            step = talk.takeOutbox().single()
        }
        assertEquals(JblRace.NV_WRITE, step.id)
        val record = step.payload.copyOfRange(2, step.payload.size)
        assertEquals(15000, record.u16(7))
        assertEquals(7500, record.u16(15))
        assertEquals(200, record.u16(19))
    }

    @Test
    fun noiseModeIsKeptAsTheAppKeepsItAndOffIsNot() {
        val talk = DellTalk(DellProduct.WL5024)
        talk.feed(nv("AB158x".encodeToByteArray()))
        talk.takeOutbox()
        talk.feed(reply(JblRace.MMI_GET, JblRace.MMI_ANC, 0, 0, 0))
        val off = talk.set(Command.ANC_MODE, 0)!!
        assertEquals(1, off.size)

        val writes = talk.set(Command.ANC_MODE, 2)!!
        var step = writes.last()
        assertEquals(RacePacket.nvRead(0xe1e0, 1000), step)
        val held = byteArrayOf(1, 1, 7, 7, 10, 0, 20, 0, 0, 0, 0, 0)
        val record = byteArrayOf(1, 9, 0, 0, 10, 0, 0, 0, 1, 0, 0, 0)
        fun advance(expected: RacePacket, response: ByteArray) {
            assertEquals(expected, step)
            assertTrue(talk.allowed(step))
            talk.bytes(step)
            talk.feed(response)
            step = talk.takeOutbox().singleOrNull() ?: RacePacket.of(0)
        }
        val write = RacePacket(JblRace.NV_WRITE, byteArrayOf(0xe0.toByte(), 0xe1.toByte()) + record)
        val reserve = RacePacket.of(0x0a03, 12, 0)
        advance(step, nv(held))
        advance(reserve, reply(0x0a03, 1))
        advance(write, reply(JblRace.NV_WRITE, 0))
        assertEquals(RacePacket.of(0), step)
        assertFalse(talk.allowed(write))
    }

    @Test
    fun theCustomNoiseModelsNeverUseTheStandardCommandAndReportWhatTheyWereTold() {
        for (product in listOf(DellProduct.EB525, DellProduct.WL527, DellProduct.WL727)) {
            val talk = DellTalk(product)
            talk.feed(nv("AB158x".encodeToByteArray()))
            talk.takeOutbox()
            talk.feed(reply(JblRace.MMI_GET, JblRace.MMI_ANC, 0, 0, 0))
            assertEquals(0, talk.state.number(Command.ANC_MODE))
            assertTrue(talk.allowed(RacePacket.of(0x45, 0, 1)))
            assertFalse(talk.allowed(RacePacket.of(JblRace.ANC, 0, 0x0a, 1, 0)))
            assertTrue(RacePacket.of(0x46) in talk.poll())
            assertEquals("Noise path:      custom command 0045/0046, not answered", talk.noiseReport.first())
            assertTrue("  standard read: 05 00 00 00" in talk.noiseReport)
            assertEquals(RacePacket.of(0x45, 0, 1), talk.set(Command.ANC_MODE, 1)?.single())
            assertEquals(1, talk.state.number(Command.ANC_MODE))

            talk.feed(reply(0x0046, 1, 0, 0))
            assertEquals(0, talk.state.number(Command.ANC_MODE))
            assertEquals("Noise path:      custom command 0045/0046", talk.noiseReport.first())
            assertTrue("  read 0046: 01 00 00" in talk.noiseReport)
            assertEquals(RacePacket.of(0x45, 0, 0), talk.set(Command.ANC_MODE, 0)?.single())
        }
    }

    @Test
    fun eb525OffersAndSendsCustomNoiseWhenOnlyTheStandardReadAnswered() {
        val talk = DellTalk(DellProduct.EB525)
        talk.feed(nv("AB158x".encodeToByteArray()))
        talk.takeOutbox()
        talk.feed(reply(JblRace.MMI_GET, JblRace.MMI_ANC, 0, 0, 0))
        assertTrue(talk.state.supports(Command.ANC_MODE))
        assertEquals(0, talk.state.number(Command.ANC_MODE))
        assertFalse(talk.allowed(RacePacket.of(JblRace.ANC, 0, 0x0a, 1, 0)))
        val write = talk.set(Command.ANC_MODE, 1)
        assertEquals(listOf(RacePacket.of(0x45, 0, 1)), write)
        assertEquals(1, talk.state.number(Command.ANC_MODE))
        assertTrue(talk.allowed(RacePacket.of(0x45, 0, 1)))
        assertFalse(talk.allowed(RacePacket.of(JblRace.ANC, 0, 0x0a, 1, 0)))
        assertEquals(listOf(RacePacket.of(0x46)), talk.takeReadBacks())
        assertEquals("Noise path:      custom command 0045/0046, not answered", talk.noiseReport.first())
    }

    @Test
    fun customNoiseReadIgnoresStatusAndMapsShortAndOutOfRangePayloadsLikeTheApp() {
        val eb = DellTalk(DellProduct.EB525)
        assertTrue(eb.feed(reply(0x0046, 1, 2, 0x30)).changed)
        assertEquals(2, eb.state.number(Command.ANC_MODE))
        assertEquals(
            Setting.Level("dell_transparency_level", 3, 1, 5),
            eb.groups.flatMap { it.settings }.filterIsInstance<Setting.Level>().single(),
        )
        assertEquals("Noise path:      custom command 0045/0046", eb.noiseReport.first())
        assertTrue("  read 0046: 01 02 30" in eb.noiseReport)

        val short = DellTalk(DellProduct.EB525)
        assertTrue(short.feed(reply(0x0046, 7)).changed)
        assertEquals(0, short.state.number(Command.ANC_MODE))
        assertTrue("  read 0046: 07" in short.noiseReport)

        val invalid = DellTalk(DellProduct.WL727)
        assertTrue(invalid.feed(reply(0x0046, 0, 2, 0x70)).changed)
        assertEquals(2, invalid.state.number(Command.ANC_MODE))
        assertEquals(
            Setting.Level("dell_transparency_level", 1, 1, 5),
            invalid.groups.flatMap { it.settings }.filterIsInstance<Setting.Level>().single(),
        )
    }

    @Test
    fun customModelsWithoutACustomReadStillSendTheCustomTransparencyWrite() {
        val talk = DellTalk(DellProduct.EB525)
        talk.feed(nv("AB158x".encodeToByteArray()))
        talk.takeOutbox()
        talk.feed(reply(JblRace.MMI_GET, JblRace.MMI_ANC, 0, 0, 5))
        assertEquals(2, talk.state.number(Command.ANC_MODE))
        val write = talk.set(Command.ANC_MODE, 2)
        assertEquals(listOf(RacePacket.of(0x45, 0x10, 0x02)), write)
        assertTrue(talk.allowed(write!!.single()))
    }

    @Test
    fun theWl727sCurveCoversFourSampleRatesAndTheOthersTwo() {
        for ((product, ids) in listOf(DellProduct.WL727 to listOf(1, 2, 5, 6), DellProduct.WL527 to listOf(1, 2))) {
            val talk = liveEditOnStoredCustomSlot(product)
            val curve = RaceParser().feed(talk.bandEq.eqCustomFrames(listOf(3, 0, 0, 0, 0))!!.single()).single().payload
            assertEquals(ids.size, curve.u8(1))
            var at = 5
            val found = ids.map {
                val id = curve.u8(at)
                at += 4 + curve.u16(at + 2) * 2
                id
            }
            assertEquals(ids, found)
            assertEquals(curve.size, at)
        }
    }

    private fun liveEditOnStoredCustomSlot(
        product: DellProduct,
        subset: ByteArray = dellEqSubset,
        active: Int = 2,
    ): DellTalk {
        val talk = DellTalk(product)
        talk.feed(nv("AB158x".encodeToByteArray()))
        talk.takeOutbox()
        talk.feed(nv(dellEqPath))
        talk.takeOutbox()
        talk.feed(nv(subset))
        talk.takeOutbox()
        talk.feed(reply(JblRace.MMI_GET, 0, 0, 0, active))
        if (active == 2) {
            talk.takeOutbox()
            talk.feed(nv(ByteArray(185)))
        }
        val apply = RaceParser().feed(talk.bandEq.eqCustomFrames(listOf(3, 0, 0, 0, 0))!!.single()).single()
        talk.bytes(apply)
        talk.feed(reply(JblRace.PEQ_REALTIME, 0))
        return talk
    }

    private val dellEqPath = byteArrayOf(1, 0, 0, 0, 2, 0xe4.toByte())
    private val dellEqSubset = byteArrayOf(2, 0, 1, 0, 0, 0, 0x10, 0xe4.toByte(), 1, 0, 0, 0, 0x2c, 0xe4.toByte())

    private fun nv(data: ByteArray): ByteArray =
        RacePacket(JblRace.NV_READ, byteArrayOf(data.size.toByte(), (data.size shr 8).toByte()) + data, JblRace.TYPE_RESPONSE).bytes()

    private fun reply(id: Int, vararg data: Int, type: Int = JblRace.TYPE_RESPONSE): ByteArray =
        RacePacket(id, ByteArray(data.size) { data[it].toByte() }, type).bytes()
}
