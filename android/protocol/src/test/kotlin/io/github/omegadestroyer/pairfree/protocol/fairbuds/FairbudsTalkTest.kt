package io.github.omegadestroyer.pairfree.protocol.fairbuds

import io.github.omegadestroyer.pairfree.protocol.Command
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

class FairbudsTalkTest {
    @Test
    fun originalReadsTwoBatteriesAndFiveBandsAndWritesWithCorrectLength() {
        val talk = FairbudsTwsTalk()
        assertArrayEquals(bytes("515857270100"), talk.start()[0])
        assertArrayEquals(bytes("51585727010104"), talk.start()[1])
        assertArrayEquals(bytes("51585727010115"), talk.start()[2])
        assertTrue(talk.feed(bytes("51585727020102D151040101")).changed)
        assertEquals(81, talk.state.batteryLeft)
        assertEquals(81, talk.state.batteryRight)
        assertTrue(talk.feed(bytes("5158572702150F00000701780702F007036407048C07")).changed)
        assertEquals(listOf(-12, 0, 12, -2, 2), talk.eqReport?.gains)
        val write = talk.eqCustomFrames(listOf(-20, 0, 20, -2, 2))!!
        assertArrayEquals(bytes("51585710010101"), write[0])
        assertArrayEquals(bytes("51585720010F00000701780702F007036407048C07"), write[1])
        assertTrue(write.all(talk::allowed))
        assertFalse(talk.feed(bytes("515857270201025050150F0000")).changed)
        assertEquals(81, talk.state.batteryLeft)
        assertFalse(talk.allowed(bytes("515857200106000007017807")))
        assertFalse(talk.allowed(FairbudsTwsTalk.versionRequest()))
    }

    @Test
    fun originalFirmwareBoundaries() {
        val talk = FairbudsTwsTalk()
        assertTrue(talk.feed(bytes("8F424553540000000605")).changed)
        assertEquals("FAIRBUDS", FairbudsModel.ORIGINAL.model(talk.state.firmware?.text).code)
        assertTrue(talk.feed(bytes("8F424553540000000606")).changed)
        assertEquals("FAIRBUDS_V1_1", FairbudsModel.ORIGINAL.model(talk.state.firmware?.text).code)
        assertFalse(talk.feed(bytes("8F4245535400000006")).changed)
        assertEquals("6.6", talk.state.firmware?.text)
    }

    @Test
    fun original65UsesTheEightRowWriterAndLeavesEqReadbackUnknown() {
        val talk = FairbudsTwsTalk(33)
        talk.feed(bytes("8F424553540000000605"))
        assertEquals(listOf(60, 100, 230, 500, 1100, 2400, 5400, 12000), talk.eqBandsHz)
        assertFalse(talk.eqReportsState)
        assertFalse(talk.eqRestoresOnConnect)
        assertNull(talk.eqReport)
        assertArrayEquals(bytes("515857270100"), talk.start().single())
        assertArrayEquals(bytes("51585710010101"), talk.eqPresetFrames("Main")!!.single())
        assertArrayEquals(bytes("51585710010104"), talk.eqPresetFrames("Studio")!!.single())
        val write = talk.eqCustomFrames(listOf(-12, 0, 12, -2, 2, -1, 1, 0))!!.single()
        assertArrayEquals(bytes("51585720031800000701780702F007036407048C07056E07068207077807"), write)
        assertTrue(talk.allowed(write))
        assertFalse(talk.allowed(write.copyOf().also { it[4] = 1 }))
        assertFalse(talk.allowed(bytes("51585720010F00000701780702F007036407048C07")))
        assertFalse(talk.allowed(bytes("51585727010115")))
        assertTrue(talk.feed(bytes("51585727020103515300020400000038030442756400")).changed)
        assertEquals(81, talk.state.batteryLeft)
        assertEquals(83, talk.state.batteryRight)
        assertNull(talk.eqReport)

        val smallMtu = FairbudsTwsTalk(32)
        smallMtu.feed(bytes("8F424553540000000605"))
        assertTrue(smallMtu.eqBandsHz.isEmpty())
        assertNull(smallMtu.eqCustomFrames(List(8) { 0 }))
        assertFalse(smallMtu.allowed(write))
        assertTrue(smallMtu.allowed(smallMtu.eqPresetFrames("Main")!!.single()))
    }

    @Test
    fun xlUsesFirmwareToResolvePresetNamesAndRejectsRefusedMessages() {
        val talk = FairbudsXlTalk()
        val version200 = bytes("FF010011000A830400") + ByteArray(15) + byteArrayOf(200.toByte())
        assertArrayEquals(bytes("FF010000000A0304"), talk.start().first())
        assertFalse(talk.feed(version200.copyOfRange(0, 3)).changed)
        assertTrue(talk.feed(version200.copyOfRange(3, version200.size) + bytes("FF010002000A82940003")).changed)
        assertEquals("FAIRBUDS_XL_V1", FairbudsModel.XL.model(talk.state.firmware?.text).code)
        assertEquals("Boston", talk.eqReport?.preset)
        assertArrayEquals(bytes("FF010001000A021402"), talk.eqPresetFrames("Tokyo")!![1])
        assertTrue(talk.feed(version200.copyOf().also { it[it.lastIndex] = 208.toByte() }).changed)
        assertEquals("FAIRBUDS_XL_V2", FairbudsModel.XL.model(talk.state.firmware?.text).code)
        assertEquals("Podcast", talk.eqReport?.preset)
        assertNull(talk.eqPresetFrames("Tokyo"))
        assertFalse(talk.feed(bytes("FF010002000A82940300")).changed)
        assertTrue(talk.feed(bytes("FF010003000A8302000E38")).changed)
        assertEquals(50, talk.state.batteryLeft)
        val write = talk.eqCustomFrames(listOf(-2, 0, 1, 2, 12))!!
        assertTrue(write.any { it.contentEquals(bytes("FF010005000A021A0112FF8801")) })
        assertTrue(write.any { it.contentEquals(bytes("FF010005000A021A01518CA001")) })
        assertTrue(write.all(talk::allowed))
        assertFalse(talk.allowed(bytes("FF010000000A0640")))
    }

    @Test
    fun secondMapsAgentToPhysicalSideAndCaseUsesStatuslessReply() {
        val talk = Fairbuds2Talk()
        val left = bytes("055D0500D60C00014B")
        assertFalse(talk.feed(left.copyOfRange(0, 5)).changed)
        assertFalse(talk.feed(left.copyOfRange(5, left.size)).changed)
        assertTrue(talk.feed(bytes("055B0400D40C0001")).changed)
        assertEquals(75, talk.state.batteryLeft)
        assertTrue(talk.feed(bytes("055D0500D60C000052055B0300150044")).changed)
        assertEquals(82, talk.state.batteryRight)
        assertEquals(68, talk.state.batteryCase)
        assertTrue(talk.feed(bytes("055B03001500FF")).changed)
        assertNull(talk.state.batteryCase)
        assertTrue(talk.start().all(talk::allowed))
    }

    @Test
    fun secondCapturesBothGestureTablesOnRequestAndRejectsOtherNvKeys() {
        val talk = Fairbuds2Talk()
        val read = SettingChange.Press("fairbuds_read_gestures")
        val own = bytes("055A0600000AD6F26400")
        assertNull(talk.change(read))
        assertFalse(talk.allowed(own))
        talk.feed(bytes("055B0400D40C0001"))
        talk.feed(nv("AB1577S_Earbuds".encodeToByteArray()))
        talk.takeOutbox()
        talk.feed(nv(bytes("0100000002E4")))
        talk.takeOutbox()
        talk.feed(nv(bytes("01000100000010E4")))
        talk.takeOutbox()
        talk.feed(bytes("055B0600010900000001"))

        assertArrayEquals(own, talk.change(read)!!.single())
        assertTrue(talk.allowed(own))
        assertFalse(talk.allowed(bytes("055A0600000AEFF26400")))
        assertFalse(talk.allowed(bytes("055A0600010AD6F20000")))
        assertNull(talk.eqCustomFrames(List(5) { 0 }))
        talk.feed(nv(bytes("05180B0001000000")))
        assertEquals("05180b0001000000", talk.gestureMapRight)
        val destination = talk.takeOutbox().single()
        assertArrayEquals(bytes("055A0200000D"), destination)
        assertTrue(talk.allowed(destination))
        val destinations = RacePacket(JblRace.RELAY_DST, bytes("04000509"), JblRace.TYPE_INDICATION)
        assertTrue(talk.answers(destination, destinations))
        talk.feed(destinations.bytes())
        val relay = talk.takeOutbox().single()
        assertArrayEquals(bytes("055A0E00010D0509") + own, relay)
        assertTrue(talk.allowed(relay))
        val left = nv(bytes("05180A0001000000"))
        val mismatch = RacePacket(JblRace.RELAY, bytes("0507") + left, JblRace.TYPE_INDICATION)
        assertFalse(talk.answers(relay, mismatch))
        talk.feed(mismatch.bytes())
        assertNull(talk.gestureMapLeft)
        val matching = RacePacket(JblRace.RELAY, bytes("0509") + left, JblRace.TYPE_INDICATION)
        assertTrue(talk.answers(relay, matching))
        talk.feed(matching.bytes())
        assertEquals("05180a0001000000", talk.gestureMapLeft)
        assertFalse(talk.allowed(relay))
        assertTrue(talk.takeOutbox().isEmpty())

        assertArrayEquals(own, talk.change(read)!!.single())
        talk.feed(response(JblRace.NV_READ, bytes("0800FFFF")))
        assertNull(talk.gestureMapRight)
        val next = talk.takeOutbox().single()
        assertTrue(talk.unanswered(next))
        assertFalse(talk.allowed(next))
        assertArrayEquals(own, talk.change(read)!!.single())
    }

    @Test
    fun secondPreservesGainAndSelectsTheAddressedFindSide() {
        val talk = Fairbuds2Talk()
        talk.feed(bytes("055B0400D40C0001"))
        talk.feed(bytes("055B090001090500000118FC00"))
        assertTrue(talk.groups.flatMap { it.settings }.contains(Setting.Level("anc_level", -10, -20, 0)))
        val writes = talk.change(SettingChange.Level("anc_level", -5))!!
        assertArrayEquals(bytes("055A0600060E000A0100"), writes[0])
        assertArrayEquals(bytes("055A0600060E000F0CFE"), writes[1])
        assertArrayEquals(bytes("055A0500012C010000"), talk.change(SettingChange.Press("sh_find_left"))!!.single())
        assertNull(talk.change(SettingChange.Press("sh_find_right")))
        talk.feed(bytes("055B0300012C00"))
        assertTrue(talk.groups.flatMap { it.settings }.contains(Setting.Action("sh_find_left", true)))
        assertArrayEquals(bytes("055A0500012C000002"), talk.change(SettingChange.Press("sh_find_left"))!!.single())
        assertFalse(talk.allowed(bytes("055A0400010A0000")))
    }

    @Test
    fun secondDetectionRowsRequireSupportedReplies() {
        val talk = Fairbuds2Talk()
        assertNull(talk.change(SettingChange.Toggle("wind_detection", true)))
        talk.feed(bytes("055B0500170E000000055B0500170E000301"))
        val controls = talk.groups.flatMap { it.settings }
        assertTrue(Setting.Toggle("wind_detection", false) in controls)
        assertTrue(Setting.Toggle("fairbuds_environment", true) in controls)
        assertArrayEquals(bytes("055A0300170E01"), talk.change(SettingChange.Toggle("wind_detection", true))!!.first())
        assertArrayEquals(bytes("055A0400170E0300"), talk.change(SettingChange.Toggle("fairbuds_environment", false))!!.first())
    }

    @Test
    fun secondReadsPresetGroupAndUsesNativeAirohaDspPacketOnClassic() {
        val talk = Fairbuds2Talk()
        val embedded = "AB1577S_Earbuds".encodeToByteArray()
        talk.feed(nv(embedded))
        val path = talk.takeOutbox().single()
        assertEquals(JblRace.NV_READ, RaceParser().feed(path).single().id)
        talk.feed(nv(bytes("0100000002E4")))
        assertTrue(talk.takeOutbox().single().let(talk::allowed))
        talk.feed(nv(bytes("01000100000010E4")))
        val running = talk.takeOutbox().single()
        assertEquals(JblRace.MMI_GET, RaceParser().feed(running).single().id)
        talk.feed(bytes("055B0600010900000001"))
        assertEquals("Default", talk.eqReport?.preset)
        val write = talk.eqCustomFrames(listOf(1, 2, 3, 4, 5))!!
        assertEquals(listOf(JblRace.PEQ_SYNC_UI, JblRace.PEQ_REALTIME), write.flatMap { RaceParser().feed(it) }.map { it.id })
        assertTrue(write.all(talk::allowed))
        talk.feed(bytes("055B0300030E01"))
        assertTrue(talk.takeOutbox().isEmpty())
        assertEquals("Default", talk.eqReport?.preset)
    }

    @Test
    fun secondFinishesBothBudPeqSaveAndVerifiesTheActiveCurve() {
        val talk = Fairbuds2Talk()
        val profile = listOf(-3, -2, 1, 5, 7)
        talk.feed(nv("AB1577S_Earbuds".encodeToByteArray()))
        talk.takeOutbox()
        talk.feed(nv(bytes("0100000002E4")))
        talk.takeOutbox()
        val subset = bytes("02000100000010E4010000002CE4")
        talk.feed(nv(subset))
        talk.takeOutbox()
        talk.feed(bytes("055B0600010900000001"))

        var queue = talk.eqCustomFrames(profile)!!
        val sent = mutableListOf<RacePacket>()
        var selected = 1
        var custom = ByteArray(0)
        var fragmented = false
        while (queue.isNotEmpty()) {
            for (raw in queue) {
                assertTrue(talk.allowed(raw))
                val chunks = Fairbuds2Talk.gattWrites(raw, 517)
                assertTrue(chunks.all { it.size <= 512 })
                assertArrayEquals(raw, chunks.fold(ByteArray(0)) { packet, chunk -> packet + chunk })
                fragmented = fragmented || chunks.size > 1
                val parser = RaceParser()
                val request = chunks.flatMap(parser::feed).single()
                sent += request
                assertTrue(sent.size < 35, "PEQ should complete without a loop")
                val payload = request.payload
                when (request.id) {
                    JblRace.PEQ_SYNC_UI -> custom = payload.copyOfRange(0, payload.size - 4)
                    JblRace.RELAY_DST -> talk.feed(response(request.id, bytes("0501")))
                    JblRace.RELAY -> {
                        val inner = RaceParser().feed(payload.copyOfRange(2, payload.size)).single()
                        talk.feed(RacePacket(request.id, payload.copyOfRange(0, 2) + response(inner.id, bytes("00")), JblRace.TYPE_INDICATION).bytes())
                    }
                    JblRace.NV_READ -> talk.feed(nv(when (payload.copyOfRange(0, 2).toList()) {
                        bytes("01E4").toList() -> bytes("0100000002E4")
                        bytes("02E4").toList() -> subset
                        bytes("00EF").toList() -> custom
                        else -> error("unexpected key ${payload.toList()}")
                    }))
                    JblRace.MMI_SET -> {
                        selected = payload[2].u8()
                        talk.feed(response(request.id, bytes("000000")))
                    }
                    JblRace.MMI_GET -> talk.feed(response(request.id, bytes("000000") + byteArrayOf(selected.toByte())))
                    else -> talk.feed(response(request.id, bytes("00")))
                }
            }
            queue = talk.takeOutbox()
        }
        assertTrue(fragmented)
        assertEquals(2, selected)
        assertTrue(sent.count { it.id == JblRace.RELAY } >= 5)
        assertEquals(0, custom.first().u8())
        assertTrue(sent.any { it.id == JblRace.NV_WRITE && it.payload.contentEquals(bytes("10EF6500000065000000660000000A0050FBFFFF")) })
        assertEquals(profile, talk.eqReport?.gains)
    }

    private fun response(id: Int, data: ByteArray): ByteArray = RacePacket(id, data, JblRace.TYPE_RESPONSE).bytes()

    private fun nv(data: ByteArray): ByteArray =
        RacePacket(JblRace.NV_READ, byteArrayOf(data.size.toByte(), (data.size shr 8).toByte()) + data, JblRace.TYPE_RESPONSE).bytes()

    private fun bytes(hex: String): ByteArray = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
