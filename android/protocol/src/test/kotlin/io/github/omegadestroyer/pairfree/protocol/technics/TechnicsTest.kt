package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.MessageDigest

class TechnicsTest {
    @Test fun everyCatalogueIdUsesTheModelProbeAndMatchesThePairedName() {
        assertEquals(9, TechnicsModels.all.size)
        assertEquals(32, TechnicsModels.all.flatMap { it.ids }.toSet().size)
        for (model in TechnicsModels.all) {
            for (alias in model.model.names) assertEquals(Maker.TECHNICS, Identify.maker(alias, emptyList()))
            for (id in model.ids) {
                val talk = TechnicsTalk(model)
                assertEquals(RacePacket.of(0), talk.start().single())
                assertFalse(talk.allowed(RacePacket.of(10)))
                modelReply(talk, id)
                assertEquals(model, talk.product)
                assertEquals(id, talk.modelId)
                val reads = talk.takeOutbox()
                assertTrue(reads.all(talk::allowed))
                assertTrue(RacePacket.of(10) in reads)
            }
        }
        assertNull(Identify.maker("Unknown headphones", listOf(TechnicsModels.SPP, JblRace.GATT_SERVICE)))
        val mismatched = TechnicsTalk(TechnicsModels.byId(0xa1)!!)
        for (id in listOf(0x70, 0xffff)) {
            modelReply(mismatched, id)
            assertNull(mismatched.product)
            assertTrue(mismatched.takeOutbox().isEmpty())
            assertFalse(mismatched.allowed(RacePacket.of(11, 1, 75, 50)))
        }
    }

    @Test fun rolesAndSplitRepliesAreMappedToPhysicalBuds() {
        val talk = connect(0xa1)
        val request = RacePacket.of(JblRace.BATTERY, 0)
        assertFalse(talk.answers(request, reply(JblRace.BATTERY)))
        assertFalse(talk.answers(request, reply(JblRace.BATTERY, 1, 65, type = JblRace.TYPE_INDICATION)))
        val agent = reply(JblRace.BATTERY, 0, 82, type = JblRace.TYPE_INDICATION)
        assertTrue(talk.answers(request, agent))
        val bytes = agent.bytes()
        assertFalse(talk.feed(bytes.copyOfRange(0, 3)).changed)
        talk.feed(bytes.copyOfRange(3, bytes.size))
        talk.feed(reply(JblRace.AGENT_CHANNEL, 1).bytes())
        talk.feed(reply(JblRace.BATTERY, 1, 65, type = JblRace.TYPE_INDICATION).bytes())
        talk.feed(reply(64, 55).bytes())
        assertEquals(65, talk.state.number(Command.BATTERY_LEFT))
        assertEquals(82, talk.state.number(Command.BATTERY_RIGHT))
        assertEquals(55, talk.state.number(Command.BATTERY_CASE))
    }

    @Test fun controlsPreserveCompositeFieldsAndRejectProtectedWrites() {
        val talk = connect(0xa1)
        talk.feed(reply(10, 2, 75, 50).bytes())
        talk.feed(reply(46, 0).bytes())
        val anc = Command.ANC_MODE.labels.entries.first { it.value == "anc" }.key
        assertEquals(listOf(RacePacket.of(11, 1, 75, 50)), talk.set(Command.ANC_MODE, anc))
        val level = talk.change(SettingChange.Level("tech_ambient_level", 80))!!.single()
        assertEquals(RacePacket.of(11, 1, 75, 80), level)
        assertTrue(talk.allowed(level))
        assertFalse(talk.allowed(level))
        assertEquals(listOf(RacePacket.of(45, 1)), talk.change(SettingChange.Toggle("tech_voice_focus", true)))
        for (id in listOf(17, 27, 65, 66, 90, 101, 107, 0xa01)) assertFalse(talk.allowed(RacePacket.of(id, 1)))

        val az40 = connect(0x60)
        az40.feed(reply(10, 2, 0, 50).bytes())
        assertNull(az40.set(Command.ANC_MODE, anc))
        assertFalse(az40.groups.flatMap { it.settings }.any { it.key == "tech_anc_level" })
    }

    @Test fun remappingOneGestureKeepsTheOtherElevenAssignments() {
        val talk = connect(0xa1)
        val keys = listOf(0, 16, 17, 18, 35, 48, 0, 0, 49, 0, 65, 0, 64)
        val data = intArrayOf(1, *keys.toIntArray())
        talk.feed(reply(25, *data, type = JblRace.TYPE_INDICATION).bytes())
        assertTrue(talk.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().any { it.key == "tech_key_right_1" })
        val write = takePacket(talk.change(SettingChange.Choice("tech_key_right_1", "tech_volume_up")))
        val expected = data.copyOf().apply { this[3] = 20 }
        assertEquals(RacePacket.of(26, *expected), write)
        assertTrue(talk.allowed(write))
        assertFalse(talk.answers(write, reply(26)))
        assertTrue(talk.answers(write, reply(26, 1, type = JblRace.TYPE_INDICATION)))
        assertNull(talk.change(SettingChange.Choice("tech_key_right_1", "tech_power_action")))
    }

    @Test fun presetsUseTheAirohaBankAndEditsNeedAReadCurve() {
        val talk = connect(0x70)
        talk.feed(RacePacket(JblRace.MMI_GET, techBytes(0, 0, 0, 0), JblRace.TYPE_RESPONSE).bytes())
        assertEquals("Direct", talk.eqReport?.preset)
        assertEquals(RacePacket.of(JblRace.MMI_SET, 0, 0, 9), parse(talk.eqPresetFrames("SUPER BASS+")!!.first()))
        assertNull(talk.eqCustomFrames(listOf(1, 2, 3, 4, 5)))
        talk.feed(RacePacket(JblRace.MMI_GET, techBytes(0, 0, 0, 3), JblRace.TYPE_RESPONSE).bytes())
        assertEquals(RacePacket.nvRead(0xef00, 1000), talk.takeOutbox().single())
        val record = ByteArray(5) + listOf(100, 315, 1000, 3150, 10000).mapIndexed { index, hz ->
            techBytes(1, 2) + int32(hz * 100) + int32(index * 100) + int32(hz * 50) + int32(200)
        }.reduce(ByteArray::plus)
        val packet = RacePacket(JblRace.NV_READ, techBytes(record.size, 0) + record, JblRace.TYPE_RESPONSE)
        talk.feed(packet.bytes())
        assertEquals(listOf(0, 1, 2, 3, 4), talk.eqReport?.gains)
        assertEquals(5, talk.eqBandsHz.size)
        val preview = parse(talk.eqCustomFrames(listOf(-1, 2, 3, 4, 5))!!.single())
        assertEquals(JblRace.PEQ_REALTIME, preview.id)
        assertEquals(4, preview.payload.u8(1))
        assertTrue(talk.allowed(preview))
        talk.bytes(preview)
        talk.feed(reply(JblRace.PEQ_REALTIME).bytes())
        assertEquals(listOf(-1, 2, 3, 4, 5), talk.eqReport?.gains)
    }

    @Test fun eightBandFilterMatchesActualTechnicsNativeCoefficients() {
        val talk = connect(0xa1)
        talk.feed(RacePacket(JblRace.MMI_GET, techBytes(0, 0, 0, 10), JblRace.TYPE_RESPONSE).bytes())
        assertEquals(RacePacket.nvRead(0xef01, 1000), talk.takeOutbox().single())
        val record = ByteArray(5) + listOf(20, 110, 250, 500, 1000, 2500, 4000, 8000, 12000).mapIndexed { index, hz ->
            techBytes(1, if (index == 1) 3 else 2) + int32(hz * 100) + int32(0) + int32(hz * 100) + int32(100)
        }.reduce(ByteArray::plus)
        talk.feed(RacePacket(JblRace.NV_READ, techBytes(record.size, 0) + record, JblRace.TYPE_RESPONSE).bytes())
        val frame = talk.eqCustomFrames(listOf(10, -10, 2, 3, -4, 0, 2, -3))!!.single()
        val chunks = RacePacket.gattWrites(frame, 517)
        assertEquals(listOf(512, 259), chunks.map { it.size })
        val assembler = RaceParser()
        assertTrue(assembler.feed(chunks.first()).isEmpty())
        assertEquals(parse(frame), assembler.feed(chunks.last()).single())
        val payload = parse(frame).payload
        val blockSize = 4 + 93 * 2
        assertEquals(5 + 4 * blockSize, payload.size)
        val expected = mapOf(
            2 to "4e716501eec7ebaf4a70c9126635589162a3acd1e06182e5118405ec854eb3e8",
            3 to "d9095f484c61aff711e9bb45e1ee6db8140d9acc4538a92f5e2daf45aa0b1e1c",
        )
        for ((block, hash) in expected) {
            val start = 5 + blockSize * block + 4
            val digest = MessageDigest.getInstance("SHA-256").digest(payload.copyOfRange(start, start + blockSize - 4))
            assertEquals(hash, digest.joinToString("") { "%02x".format(it) })
        }
    }

    private fun connect(id: Int): TechnicsTalk = TechnicsTalk(TechnicsModels.byId(id)!!).apply {
        modelReply(this, id)
        takeOutbox()
    }

    @Test fun fitUsesFinalIndicationAndAlwaysQueuesStop() {
        val talk = TechnicsTalk(TechnicsModels.byId(0xa1)!!)
        talk.feed(reply(0, 0xa1, 0, 1, 0xfc, 0x0c, 1).bytes())
        talk.takeOutbox()
        assertTrue(talk.state.hasFitTest)
        val start = talk.startWearingTest()!!.single()
        assertEquals(79, start.id)
        assertEquals(34, start.payload.size)
        assertEquals(15730, start.payload.le16(32))
        assertTrue(talk.allowed(start))
        talk.bytes(start)
        talk.feed(reply(79).bytes())
        val measure = talk.takeOutbox().single()
        assertEquals(RacePacket.of(81), measure)
        talk.bytes(measure)
        val interim = reply(81, 100, 100, type = JblRace.TYPE_INDICATION)
        talk.feed(interim.bytes())
        assertFalse(talk.answers(measure, interim))
        assertNull(talk.state.fit)
        val final = reply(81, 69, 70, type = JblRace.TYPE_INDICATION)
        talk.feed(final.bytes())
        assertTrue(talk.answers(measure, final))
        assertEquals(FitResult(FitResult.Fit.GOOD, FitResult.Fit.NOT_FIT), talk.state.fit)
        val stop = talk.takeOutbox().single()
        assertEquals(RacePacket.of(80), stop)
        talk.bytes(stop)
        talk.feed(reply(80, type = JblRace.TYPE_INDICATION).bytes())
        val retry = talk.startWearingTest()!!.single()
        talk.bytes(retry)
        talk.unanswered(retry)
        assertEquals(listOf(RacePacket.of(80)), talk.takeOutbox())
    }

    @Test fun calibrationRestoresTheOriginalModeEvenIfTheApplyTimesOut() {
        val talk = TechnicsTalk(TechnicsModels.byId(0x70)!!)
        talk.feed(reply(0, 0x70, 0, 1, 0xfc, 0x04, 1).bytes())
        talk.takeOutbox()
        talk.feed(reply(10, 2, 75, 50).bytes())
        talk.feed(reply(56, 32).bytes())
        val start = talk.change(SettingChange.Choice("tech_anc_calibration", "db_-1.5"))!!.single()
        assertEquals(RacePacket.of(11, 1, 100, 50), start)
        talk.bytes(start)
        talk.feed(reply(11).bytes())
        val apply = talk.takeOutbox().single()
        assertEquals(RacePacket.of(57, 29, 1), apply)
        assertFalse(talk.allowed(RacePacket.of(57, 29, 2)))
        talk.bytes(apply)
        talk.unanswered(apply)
        val restore = talk.takeOutbox().single()
        assertEquals(RacePacket.of(11, 2, 75, 50), restore)
        talk.bytes(restore)
        talk.feed(reply(11).bytes())
        assertEquals(listOf(RacePacket.of(10), RacePacket.of(56)), talk.takeOutbox())
    }

    @Test fun persistedOptionsFollowAcknowledgedWritesAndUseSelectiveAggregateRead() {
        val talk = connect(0xc0)
        val notification = reply(240, 1, 105, 0, 5, 0, 1, 0, 0, 0)
        assertTrue(talk.feed(notification.bytes()).changed)
        val toggle = talk.change(SettingChange.Toggle("tech_battery_prompt", false))!!.single()
        assertEquals(RacePacket.of(106, 0), toggle)
        assertTrue(talk.takeReadBacks().isEmpty())
        assertFalse(talk.allowed(RacePacket.of(72)))
        talk.bytes(toggle)
        talk.feed(reply(106).bytes())
        val commit = talk.takeOutbox().single()
        assertEquals(RacePacket.of(72), commit)
        assertTrue(talk.allowed(commit))
        talk.bytes(commit)
        talk.feed(reply(72).bytes())
        assertEquals(listOf(RacePacket.of(240, 1, 105, 0)), talk.takeOutbox())
        for (protected in listOf(65, 66, 90)) assertFalse(talk.allowed(RacePacket.of(protected, 0)))
    }

    @Test fun leAudioWritesRequireTheReportedModeAndBothEarbuds() {
        val talk = connect(0xa1)
        val change = SettingChange.Choice("tech_le_audio", "tech_on")
        val off = RacePacket.of(90, 0)
        val on = RacePacket.of(90, 1)
        assertNull(talk.change(change))
        assertFalse(talk.allowed(on))
        talk.feed(reply(89, 0).bytes())
        talk.feed(reply(JblRace.BATTERY, 0, 80).bytes())
        assertEquals(Setting.Information(change.key, "tech_off"), talk.groups.flatMap { it.settings }.single { it.key == change.key })
        assertNull(talk.change(change))
        talk.feed(reply(JblRace.BATTERY, 1, 75).bytes())
        assertEquals(Setting.Choice(change.key, "tech_off", listOf("tech_off", "tech_on")),
            talk.groups.flatMap { it.settings }.single { it.key == change.key })
        assertNull(talk.change(change.copy(option = "tech_off")))
        assertNull(talk.change(change.copy(key = "tech_le_audio_repair")))
        assertEquals(listOf(on), talk.change(change))
        assertEquals(listOf(RacePacket.of(89)), talk.takeReadBacks())
        assertFalse(talk.allowed(off))
        assertTrue(talk.allowed(on))
        assertFalse(talk.allowed(on))
        talk.feed(reply(90).bytes())
        assertNull(talk.change(change.copy(option = "tech_off")))
        talk.feed(reply(89, 1).bytes())
        assertEquals(listOf(off), talk.change(change.copy(option = "tech_off")))
    }

    @Test fun leAudioHeadphoneUsesTheRepairConfirmationAndChecksTheCapability() {
        val talk = connect(0xc1)
        val change = SettingChange.Choice("tech_le_audio_repair", "tech_off")
        talk.feed(reply(89, 2).bytes())
        assertNull(talk.change(change))
        talk.feed(reply(89, 1).bytes())
        assertEquals(listOf(RacePacket.of(90, 0)), talk.change(change))
        assertNull(talk.change(change.copy(key = "tech_le_audio")))
        val unsupported = TechnicsTalk(TechnicsModels.byId(0xc1)!!)
        unsupported.feed(reply(0, 0xc1, 0, 1, 0xfc, 0x42, 1).bytes())
        unsupported.feed(reply(89, 1).bytes())
        assertFalse(unsupported.allowed(RacePacket.of(89)))
        assertNull(unsupported.change(change))
    }

    @Test fun registeredPeerControlsUseAnAddressOnlyFromTheCurrentRecord() {
        val talk = connect(0xc0)
        val address = techBytes(1, 2, 3, 4, 5, 6)
        val record = address + "Desktop".encodeToByteArray().copyOf(32) + techBytes(1, 0)
        val payload = techBytes(0, 1) + record
        talk.feed(RacePacket(108, payload, JblRace.TYPE_INDICATION).bytes())
        assertEquals(Setting.Information("tech_registered_0", "Desktop"),
            talk.groups.flatMap { it.settings }.single { it.key == "tech_registered_0" })
        val disconnect = talk.change(SettingChange.Press("tech_peer_link_0"))!!.single()
        assertEquals(RacePacket.of(109, 0, 1, 2, 3, 4, 5, 6), disconnect)
        assertNull(talk.change(SettingChange.Press("tech_peer_link_7")))
    }

    @Test fun findStopsOnExplicitRequestAndAfterAnInterruptedSession() {
        val talk = connect(0xa1)
        assertFalse(talk.allowed(RacePacket.of(0x2c01, 1, 1, 2)))
        val start = talk.change(SettingChange.Press("tech_find"))!!.single()
        assertEquals(RacePacket.of(0x2c01, 1, 1, 2), start)
        talk.bytes(start)
        talk.feed(reply(0x2c01).bytes())
        assertTrue(talk.findMayBeRinging)
        val reopened = TechnicsTalk(TechnicsModels.byId(0xa1)!!, stopFindingOnConnect = talk.findMayBeRinging)
        modelReply(reopened, 0xa1)
        val stop = reopened.takeOutbox().first()
        assertEquals(RacePacket.of(0x2c01, 0, 0, 2), stop)
        reopened.bytes(stop)
        reopened.feed(reply(0x2c01).bytes())
        assertFalse(reopened.findMayBeRinging)
        assertEquals(stop, talk.stopFinding()!!.single())
    }

    @Test fun earbudSaveDoesNotWriteBeforeVerifyingItsRelayPeer() {
        val bytes = techBytes(0, 2, 0, 0)
        val model = TechnicsModels.byId(0xa1)!!
        val job = TechnicsEqSave(model, 3, 0, bytes, bytes, bytes)
        fun advance(packet: RacePacket) {
            job.sent(checkNotNull(job.pending))
            assertTrue(job.receive(packet))
        }
        advance(RacePacket(JblRace.MMI_GET, techBytes(0, 0, 0, 3), JblRace.TYPE_RESPONSE))
        advance(RacePacket(JblRace.NV_READ, techBytes(bytes.size, 0) + bytes, JblRace.TYPE_RESPONSE))
        assertEquals(RacePacket.of(JblRace.RELAY_DST), job.pending)
        advance(RacePacket(JblRace.RELAY_DST, techBytes(4, 1), JblRace.TYPE_RESPONSE))
        assertTrue(job.failed)
        assertNull(job.pending)
    }

    @Test fun savingUsesTheSelectedSlotAndReportsSuccessOnlyAfterReadback() {
        val talk = connect(0xc0)
        fun bank() = RacePacket(JblRace.MMI_GET, techBytes(0, 0, 0, 10), JblRace.TYPE_RESPONSE)
        talk.feed(bank().bytes())
        talk.takeOutbox()
        val record = ByteArray(5) + listOf(20, 110, 250, 500, 1000, 2500, 4000, 8000, 12000).mapIndexed { i, hz ->
            techBytes(1, if (i == 1) 3 else 2) + int32(hz * 100) + int32(0) + int32(hz * 100) + int32(100)
        }.reduce(ByteArray::plus)
        fun nv(data: ByteArray) =
            RacePacket(JblRace.NV_READ, techBytes(data.size, data.size shr 8) + data, JblRace.TYPE_RESPONSE)
        talk.feed(nv(record).bytes())
        assertNull(talk.change(SettingChange.Press("tech_eq_save")))
        val preview = parse(talk.eqCustomFrames(listOf(2, 0, 0, 0, 0, 0, 0, 0))!!.single())
        talk.bytes(preview)
        talk.feed(reply(JblRace.PEQ_REALTIME).bytes())
        val stored = mutableMapOf(0xef01 to record)
        val writes = mutableListOf<Int>()
        var next: RacePacket? = talk.change(SettingChange.Press("tech_eq_save"))!!.single()
        repeat(12) {
            val step = next ?: return@repeat
            assertTrue(talk.allowed(step))
            talk.bytes(step)
            val response = when (step.id) {
                JblRace.MMI_GET -> bank()
                JblRace.NV_READ -> nv(stored.getValue(step.payload.le16(0)))
                JblRace.NV_WRITE -> {
                    val key = step.payload.le16(0)
                    writes += key
                    stored[key] = step.payload.copyOfRange(2, step.payload.size)
                    reply(step.id)
                }
                0x0a03 -> RacePacket(step.id, techBytes(1), JblRace.TYPE_RESPONSE)
                else -> reply(step.id)
            }
            talk.feed(response.bytes())
            next = talk.takeOutbox().singleOrNull()
        }
        assertNull(next)
        assertEquals(listOf(58413, 0xef01), writes)
        assertEquals(preview.payload.copyOfRange(1, preview.payload.size).toList(), stored.getValue(58413).toList())
        assertEquals(200, stored.getValue(0xef01).le16(29))
        assertTrue(talk.groups.flatMap { it.settings }.contains(Setting.Information("tech_eq_status", "tech_eq_saved")))
    }

    private fun modelReply(talk: TechnicsTalk, id: Int) {
        talk.feed(reply(0, id and 255, id shr 8, 1, 0xfc, 0xc2, 1).bytes())
    }

    private fun parse(bytes: ByteArray): RacePacket = RaceParser().feed(bytes).single()
    private fun takePacket(packets: List<RacePacket>?): RacePacket = packets!!.single()
    private fun int32(value: Int): ByteArray = techBytes(value, value shr 8, value shr 16, value shr 24)

    private fun reply(id: Int, vararg data: Int, type: Int = JblRace.TYPE_RESPONSE): RacePacket =
        RacePacket(id, techBytes(0, *data), type)
}
