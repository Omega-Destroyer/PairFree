package io.github.omegadestroyer.pairfree.protocol.honor

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.PickedFiles
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HonorTest {
    private fun talk(name: String): HonorTalk = HonorTalk(requireNotNull(HonorModels.fromName(name)) { name })

    private fun HonorTalk.receive(message: HonorMessage) = feed(message.bytes())

    private fun message(op: Int, vararg fields: Pair<Int, ByteArray>): HonorMessage =
        HonorMessage(op, fields.fold(byteArrayOf()) { bytes, (tag, value) -> bytes + tlv(tag, value) })

    private fun b(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    private fun rows(talk: HonorTalk): Map<String, Setting> = talk.groups.flatMap { it.settings }.associateBy { it.key }

    private fun choice(talk: HonorTalk, key: String) = rows(talk).getValue(key) as Setting.Choice

    @Test fun everyProductIsFoundByItsNames() {
        for (product in HonorModels.all) {
            assertEquals(product.id, HonorModels.fromName(product.name)?.id, product.name)
            for (name in product.names) assertNotNull(HonorModels.fromName(name), name)
        }
        assertEquals(Maker.HONOR, Identify.maker("HONOR FlyPods 3", emptyList()))
        assertEquals(Maker.HONOR, Identify.maker("Earbuds X3i", emptyList()))
        assertNull(Identify.maker("HONOR Watch 4", emptyList()))
        assertNull(Identify.maker("HONOR CHOICE Speaker Pro", emptyList()))
        // A newer HONOR earbud is listed for its report alone.
        val unknown = HonorModels.unknown("HONOR Earbuds 99")!!
        assertTrue(unknown.model.reportOnly)
        assertNull(HonorModels.unknown("HONOR Watch 9"))
    }

    /** The app's frame: 5A, length, 0, service, command, TLVs, CRC-16/XMODEM (MbbProtocolMultiChannelApi.handleSendData). */
    @Test fun framesAreTheAppsFrames() {
        val battery = HonorMessage(HonorCommand.BATTERY, tlv(1) + tlv(2) + tlv(3))
        assertArrayEquals(b(0x5a, 0, 9, 0, 1, 8, 1, 0, 2, 0, 3, 0, 0xc1, 0x02).copyOf(12), battery.bytes().copyOf(12))
        assertEquals(14, battery.bytes().size)
    }

    @Test fun theEarbuds3ProWritesTheModeWithTheLevelInUse() {
        val buds = talk("HONOR Earbuds 3 Pro")
        assertNull(buds.set(Command.ANC_MODE, 1))
        buds.receive(message(HonorCommand.NOISE_READ, 1 to b(3, 1)))
        assertEquals(1, buds.state.number(Command.ANC_MODE))
        val strength = choice(buds, "noise_strength")
        assertEquals(listOf("hn_cozy", "hn_moderate", "hn_ultra", "hn_intelligent"), strength.options)
        assertEquals("hn_intelligent", strength.value)
        val off = buds.set(Command.ANC_MODE, 0)!!.single()
        assertArrayEquals(tlv(1, b(0, 3)), off.payload)
        assertTrue(buds.allowed(off))
        val moderate = buds.change(SettingChange.Choice("noise_strength", "hn_moderate"))!!.single()
        assertArrayEquals(tlv(1, b(1, 1)), moderate.payload)
        assertTrue(buds.allowed(moderate))
        assertFalse(buds.allowed(message(HonorCommand.NOISE_SET, 1 to b(1, 9))))
        assertFalse(buds.allowed(message(0x010d, 1 to b(1))), "factory reset is never sent")
        assertFalse(buds.allowed(message(0x0901, 1 to b(1))), "the update service is never sent")
        assertFalse(buds.allowed(message(0xc001, 1 to b(1))), "the temperature service is never sent")
    }

    /** Issue #513: turning noise control off and back on used to forget the strength, since the off reply's own strength byte (always 0) overwrote it. */
    @Test fun theEarbuds3ProKeepsItsStrengthWhileNoiseControlIsOff() {
        val buds = talk("HONOR Earbuds 3 Pro")
        buds.receive(message(HonorCommand.NOISE_READ, 1 to b(2, 1)))
        assertEquals("hn_ultra", choice(buds, "noise_strength").value)
        buds.receive(message(HonorCommand.NOISE_READ, 1 to b(0, 0)))
        assertEquals(0, buds.state.number(Command.ANC_MODE))
        val on = buds.set(Command.ANC_MODE, 1)!!.single()
        assertArrayEquals(tlv(1, b(1, 2)), on.payload)
    }

    @Test fun tapsAndHoldsComeFromTheValuesTheEarbudsList() {
        val buds = talk("HONOR Earbuds 3 Pro")
        buds.receive(message(HonorCommand.DOUBLE_TAP_READ, 1 to b(1), 2 to b(2), 3 to b(1, 2, 7, 0, 0xff)))
        assertEquals("hn_opt_play_pause", choice(buds, "hn_tap2_left").value)
        val write = buds.change(SettingChange.Choice("hn_tap2_right", "hn_opt_previous"))!!.single()
        assertArrayEquals(tlv(2, 7), write.payload)
        assertTrue(buds.allowed(write))
        buds.receive(message(HonorCommand.HOLD_READ, 1 to b(10), 2 to b(10)))
        val none = buds.change(SettingChange.Choice("hn_hold", "hn_opt_none"))!!.single()
        assertArrayEquals(tlv(1, 255) + tlv(2, 255), none.payload)
        assertTrue(buds.allowed(none))
        buds.receive(message(HonorCommand.HOLD_CYCLE_READ, 1 to b(1), 2 to b(1)))
        val cycle = buds.change(SettingChange.Choice("hn_noise_cycle", "hn_cycle_all"))!!.single()
        assertArrayEquals(tlv(1, 2) + tlv(2, 2), cycle.payload)
        assertTrue(buds.allowed(cycle))
    }

    @Test fun pairedDevicesAreListedAndConnectedByTheirIdentifier() {
        val buds = talk("HONOR Earbuds 3 Pro")
        fun host(name: String, seed: Int, connected: Boolean): ByteArray {
            val id = ByteArray(32) { (seed + it).toByte() } + name.encodeToByteArray()
            return tlv(2, tlv(3, name.encodeToByteArray()) + tlv(4, b(0x0c, 2, 0x5a)) + tlv(5, id) + tlv(6, if (connected) 1 else 0) + tlv(7, 1) + tlv(8, 0))
        }
        // Three devices make the list longer than 127 bytes, so its length takes two bytes.
        buds.receive(message(HonorCommand.PEER_LIST, 1 to host("Phone", 1, true) + host("Laptop", 50, false) + host("Tablet", 90, false)))
        assertEquals(listOf("Laptop", "Tablet"), choice(buds, "hn_peer_connect").options)
        assertEquals(listOf("Phone"), choice(buds, "hn_peer_disconnect").options)
        val connect = buds.change(SettingChange.Choice("hn_peer_connect", "Laptop"))!!.single()
        assertEquals(HonorCommand.PEER_EXECUTE, connect.op)
        assertTrue(buds.allowed(connect))
        assertFalse(buds.allowed(message(HonorCommand.PEER_EXECUTE, 1 to ByteArray(38), 2 to b(1))))
        assertFalse(buds.allowed(message(HonorCommand.PEER_EXECUTE, 1 to connect.fields()!!.value(1)!!, 2 to b(2))), "unpairing is never sent")
        assertTrue(buds.reportLines.none { "50686f6e65" in it }, "no device names in the report")
    }

    /** Issue #513: the Earbuds 3 Pro answer neither. */
    @Test fun theReadsWithNoAnswerComeLast() {
        val opening = talk("HONOR Earbuds 3 Pro").start().map { it.op }
        assertEquals(listOf(HonorCommand.VOICE_WAKE_READ, HonorCommand.EAR_HEALTH_READ), opening.takeLast(2))
        assertEquals(opening.distinct(), opening)
    }

    @Test fun theLinkAloneLogsASentMessage() {
        val buds = talk("HONOR Earbuds 3 Pro")
        assertEquals(null, buds.describe(buds.start().first()))
    }

    @Test fun propertiesAreReadAndWrittenByServiceAndIndex() {
        val buds = talk("HONOR Earbuds X10 Lite")
        val read = buds.start().first { it.op == HonorCommand.PROPERTY_READ }
        // 01 3A: tag 1 holding tag 2 {3: service, 4: property, 5: empty} for each.
        val outer = honorFields(read.payload)!!.single().value
        val first = honorFields(honorFields(outer)!!.first().value)!!
        assertEquals(listOf(3, 4, 5), first.map { it.tag })
        assertEquals(6, first.value(3)!!.number())
        assertEquals(0, first.value(4)!!.number())
        fun entry(service: Int, property: Int, value: Int) = tlv(2, tlv(3, int32(service)) + tlv(4, int32(property)) + tlv(5, int32(value)))
        buds.receive(message(HonorCommand.PROPERTY_READ, 1 to entry(6, 0, 1) + entry(4, 2, 1) + entry(4, 3, 4)))
        assertTrue((rows(buds).getValue("hn_spatial") as Setting.Toggle).on)
        assertEquals("hn_opt_next", choice(buds, "hn_tap2_left").value)
        assertEquals("hn_opt_none", choice(buds, "hn_tap2_right").value)
        val off = buds.change(SettingChange.Toggle("hn_spatial", false))!!.single()
        assertArrayEquals(tlv(1, int32(6)) + tlv(2, int32(0)) + tlv(3, int32(0)), off.payload)
        assertTrue(buds.allowed(off))
        // The read-back asks the request that holds the property.
        assertEquals(HonorCommand.PROPERTY_READ, buds.takeReadBacks().first().op)
        // A notice updates the row.
        buds.receive(message(HonorCommand.PROPERTY_NOTIFY, 1 to int32(6), 2 to int32(0), 3 to int32(0)))
        assertFalse((rows(buds).getValue("hn_spatial") as Setting.Toggle).on)
        assertFalse(buds.allowed(message(HonorCommand.PROPERTY_SET, 1 to int32(99), 2 to int32(0), 3 to int32(1))))
    }

    @Test fun theEqualizerIsTheAppsSoundsByNumber() {
        val buds = talk("HONOR Earbuds X10 Lite")
        assertTrue(buds.eqPresetNames.isEmpty())
        buds.receive(message(HonorCommand.EQ_READ, 1 to b(1)))
        assertEquals("Rich bass", buds.eqReport?.preset)
        val frame = buds.eqPresetFrames("Treble booster")!!.single()
        val write = buds.eqWrite(frame)!!
        assertEquals(HonorCommand.EQ_SET, write.op)
        assertArrayEquals(tlv(1, 3), write.payload)
        assertTrue(buds.allowed(write))
        // The older audio plugin's earbuds list the numbers they take.
        val x3 = talk("HONOR Earbuds X3")
        x3.receive(message(HonorCommand.EQ_READ, 1 to b(0), 2 to b(0, 5, 6)))
        assertEquals(listOf("Standard", "Bass boost", "Treble boost"), x3.eqPresetNames)
        assertFalse(x3.allowed(message(HonorCommand.EQ_SET, 1 to b(3))))
    }

    @Test fun theMilanPinchesUseTheirOwnService() {
        val x3 = talk("HONOR Earbuds X3")
        x3.receive(message(0xc201, 7 to b(1)))
        x3.receive(message(0xc201, 8 to b(16)))
        assertEquals("hn_opt_assistant", choice(x3, "hn_pinch3").value)
        val write = x3.change(SettingChange.Choice("hn_pinch_cycle", "hn_cycle_anc_off"))!!.single()
        assertEquals(0xc202, write.op)
        assertArrayEquals(b(8, 1, 17), write.payload)
        assertTrue(x3.allowed(write))
    }

    /** Issue #513: the Earbuds 3 Pro end the test as too noisy when the phone plays a sound, and the app leaves noise control on. */
    @Test fun theFitTestPlaysNothingOnThePhoneAndKeepsNoiseControl() {
        val buds = talk("HONOR Earbuds 3 Pro")
        assertTrue(buds.state.hasFitTest)
        assertFalse(buds.state.fitSound)
        assertTrue(HonorModels.fromName("HONOR Earbuds 3 Pro")!!.model.fitKeepsAnc)
    }

    /** Issue #513: the Earbuds 3 Pro answer `01 26` with 09 and FF, and the app shows no triple tap for them. */
    @Test fun aTapWithNothingToChooseIsNotShown() {
        val buds = talk("HONOR Earbuds 3 Pro")
        buds.receive(message(HonorCommand.TRIPLE_TAP_READ, 1 to b(0xff), 2 to b(0xff), 3 to b(9, 0xff)))
        assertFalse("hn_tap3" in rows(buds))
        buds.receive(message(HonorCommand.TRIPLE_TAP_READ, 1 to b(0xff), 2 to b(0xff), 3 to b(2, 0xff)))
        assertEquals(listOf("hn_opt_next", "hn_opt_none"), choice(buds, "hn_tap3").options)
    }

    @Test fun findAndFitFollowTheApp() {
        val buds = talk("HONOR Earbuds 3 Pro")
        buds.receive(message(HonorCommand.FIND_EVENT, 1 to b(0), 2 to b(0)))
        val ring = buds.change(SettingChange.Press("hn_ring_right"))!!.single()
        assertArrayEquals(tlv(1, 2) + tlv(2, 1), ring.payload)
        assertTrue(buds.allowed(ring))
        assertNotNull(buds.beginFitTest())
        assertTrue(buds.allowed(buds.beginFitTest()!!.single()))
        buds.receive(message(HonorCommand.FIT_RESULT, 1 to b(0)))
        buds.receive(message(HonorCommand.FIT_RESULT, 1 to b(3)))
        assertNotNull(buds.state.fit)
        assertTrue(buds.takeOutbox().isNotEmpty(), "the check is ended once both earbuds answered")
    }

    /** `28 02` to `28 07`: announce, consult, blocks, SHA-256, confirm (FileTranferMbbLayer and UploadFlow). */
    @Test fun aSongIsCopiedToTheCaseInTheBlocksItAsksFor() {
        val buds = talk("HONOR CHOICE CuBuds")
        buds.receive(message(HonorCommand.MUSIC_STORAGE, 1 to b(0, 0), 2 to b(0, 100), 3 to b(1), 4 to b(0, 10)))
        val pick = rows(buds).getValue("hn_case_music") as Setting.Pick
        assertEquals("mp3", pick.extension)
        val song = ByteArray(2500) { it.toByte() }
        val info = buds.change(SettingChange.Choice("hn_case_music", PickedFiles.hold("a.mp3", song)))!!.single()
        assertEquals(HonorCommand.FILE_INFO, info.op)
        assertArrayEquals(tlv(1, "a.mp3".encodeToByteArray()) + tlv(2, int32(2500)) + tlv(3, 2), info.payload)
        assertTrue(buds.allowed(info))
        buds.receive(message(HonorCommand.FILE_INFO, 4 to b(7), 127 to int32(100000)))
        val consult = buds.receive(message(HonorCommand.FILE_CONSULT, 1 to b(7), 2 to "1".encodeToByteArray(), 3 to b(0, 10), 5 to b(4, 0)))
        assertEquals(1, consult.now.size)
        val data = buds.receive(message(HonorCommand.FILE_DATA_REQUEST, 1 to b(7), 2 to int32(0), 3 to int32(2500)))
        assertEquals(3, data.now.size)
        val first = HonorMessage(HonorCommand.FILE_DATA, byteArrayOf(7, 0) + int32(0) + song.copyOfRange(0, 1024)).bytes()
        assertArrayEquals(first, data.now.first())
        val verify = buds.receive(message(HonorCommand.FILE_VERIFY, 1 to b(7), 2 to b(3)))
        assertEquals(1, verify.now.size)
        val confirm = buds.receive(message(HonorCommand.FILE_CONFIRM, 1 to b(7), 2 to b(1)))
        assertTrue(confirm.now.isNotEmpty())
        assertEquals("hn_up_done", (rows(buds).getValue("hn_case_status") as Setting.Information).value)
    }

    @Test fun aWalrusHoldWritesTheRightSlot() {
        val buds = talk("HONOR Magic Earbuds")
        buds.receive(message(HonorCommand.HOLD_READ, 1 to b(3), 2 to b(3), 3 to b(3, 5, 0xff)))
        val write = buds.change(SettingChange.Choice("hn_hold", "hn_cycle_all"))!!.single()
        assertArrayEquals(tlv(2, 5), write.payload)
        assertTrue(buds.allowed(write))
    }

    @Test fun anUnknownProductIsOnlyRead() {
        val buds = HonorTalk(HonorModels.unknown("HONOR Earbuds 99")!!)
        buds.receive(message(HonorCommand.NOISE_READ, 1 to b(0, 1)))
        assertTrue(buds.groups.isEmpty())
        assertNull(buds.set(Command.ANC_MODE, 0))
    }
}
