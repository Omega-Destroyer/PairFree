package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Command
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

    private fun modelReply(talk: TechnicsTalk, id: Int) {
        talk.feed(reply(0, id and 255, id shr 8, 1, 0xfc, 0xc2, 1).bytes())
    }

    private fun parse(bytes: ByteArray): RacePacket = RaceParser().feed(bytes).single()
    private fun takePacket(packets: List<RacePacket>?): RacePacket = packets!!.single()
    private fun int32(value: Int): ByteArray = techBytes(value, value shr 8, value shr 16, value shr 24)

    private fun reply(id: Int, vararg data: Int, type: Int = JblRace.TYPE_RESPONSE): RacePacket =
        RacePacket(id, techBytes(0, *data), type)
}
