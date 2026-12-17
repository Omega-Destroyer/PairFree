package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiProto
import io.github.omegadestroyer.pairfree.protocol.skullcandy.fields
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BeyerTalkTest {
    private fun hex(value: String) = value.split(' ').map { it.toInt(16).toByte() }.toByteArray()

    private fun modernReply(version: Int, command: Int, vararg values: Int) =
        BeyerPacket(version, 0x2E50, 0x2300 or command, octets(*values)).bytes()

    private fun bhpReply(version: Int, command: Int, payload: ByteArray) =
        if (version == 1) BeyerPacket(1, 0x2E50, 0x8000 or command, byteArrayOf(0) + payload).bytes()
        else BeyerPacket(version, 0x001D, 0x8100 or command, payload).bytes()

    @Test
    fun allNamedModelsAndTheirRoutes() {
        assertEquals(22, BeyerModels.all.size)
        for (model in BeyerModels.all) {
            assertEquals(Maker.BEYERDYNAMIC, Identify.maker(model.name, emptyList()), model.name)
            if (model.current) {
                val talk = BeyerModernTalk(model.route)
                val version = if (model.route == BeyerRoute.SPP) 4 else 3
                assertTrue(talk.feed(modernReply(version, 0, model.id)).changed, model.name)
                assertEquals(model.name, talk.state.modelName)
                assertTrue(talk.takeOutbox().any { BeyerStream().feed(it).single().command == 6 })
            }
        }
        assertNull(BeyerModels.byType(10))
        assertNull(BeyerModels.byType(11))
        assertNull(BeyerModels.byType(14))
        assertNull(Identify.maker("Unrelated headphones", listOf(BeyerUuid.SPP, BeyerUuid.LEGACY_GAIA)))
    }

    @Test
    fun modernSppEqAndKeys() {
        val talk = BeyerModernTalk(BeyerRoute.SPP)
        assertArrayEquals(hex("FF 04 00 00 2E 50 22 00"), talk.start().single())
        val type = hex("FF 04 00 01 2E 50 23 00 07")
        assertFalse(talk.feed(type.take(5).toByteArray()).changed)
        assertTrue(talk.feed(type.drop(5).toByteArray() + modernReply(4, 6, 90, 80, 50)).changed)
        assertEquals("AMIRON ZERO", talk.state.modelName)
        assertEquals(80, talk.state.batteryRight)
        talk.feed(modernReply(4, 0x44, 5) + modernReply(4, 0x46, 0, 90, 255, 166, 0, 0, 0, 0, 0, 0))
        assertEquals(listOf(1.5, -1.5, 0.0, 0.0, 0.0), talk.eqReport?.gainsDb)
        val eq = talk.eqCustomFramesDb(listOf(1.5, -1.5, 0.0, 0.0, 0.0), 0)!!
        assertArrayEquals(hex("FF 04 00 0A 2E 50 22 47 00 5A FF A6 00 00 00 00 00 00"), eq.first())
        assertTrue(eq.all(talk::allowed))
        talk.feed(modernReply(4, 0x59, 0x01, 1, 0x22, 3))
        val keys = talk.change(SettingChange.Choice("by_key_right_2", "by_next"))!!
        assertArrayEquals(hex("FF 04 00 04 2E 50 22 5A 01 01 22 02"), keys.single())
        val nextEdit = talk.change(SettingChange.Choice("by_key_left_1", "by_none"))!!
        assertArrayEquals(hex("FF 04 00 04 2E 50 22 5A 01 00 22 02"), nextEdit.single())
        val reset = hex("FF 04 00 00 2E 50 22 5D")
        assertFalse(talk.allowed(reset))
    }

    @Test
    fun aventho300UsesTheMusicPlugin() {
        val talk = BeyerModernTalk(BeyerRoute.SDK)
        talk.feed(modernReply(3, 0, 3))
        assertTrue(talk.takeOutbox().any { it.contentEquals(hex("FF 03 00 02 00 1D 0A 05 00 04")) })
        talk.feed(modernReply(3, 3, 3) + modernReply(3, 0x44, 0))
        val beforeCurve = talk.eq
        assertEquals(listOf(4.5, -2.0, 0.0, 0.0, 0.0), talk.product?.presetsV3?.first { it.id == 6 }?.gains)
        val response = BeyerPacket(3, 0x001D, 0x0B05, octets(0, 4) + ByteArray(35)).bytes()
        talk.feed(response)
        assertTrue(talk.eq != beforeCurve)
        val eq = talk.eqCustomFramesDb(listOf(0.0, 0.0, -1.5, 0.0, 0.0), 0)!!
        assertArrayEquals(hex("FF 03 00 04 00 1D 0A 06 02 02 FF A6"), eq[2])
        assertTrue(eq.all(talk::allowed))
        talk.feed(modernReply(3, BeyerCmd.DOLBY, 2, 5))
        val trackingOff = talk.change(SettingChange.Toggle("by_head_tracking", false))!!.single()
        assertArrayEquals(octets(2, 4), BeyerStream().feed(trackingOff).single().payload)
        val dolbyOff = talk.change(SettingChange.Toggle("by_dolby", false))!!.single()
        assertArrayEquals(octets(0, 4), BeyerStream().feed(dolbyOff).single().payload)
    }

    @Test
    fun miyBhpNegotiationAndPresenceGatedWrites() {
        for (version in listOf(1, 3, 4)) {
            val talk = BeyerBhpTalk(BeyerModels.byVariant(4))
            assertArrayEquals(hex("FF 01 00 00 00 0A 03 00"), talk.start().first())
            talk.feed(BeyerPacket(1, 10, 0x8300, octets(0, version, 1, 0)).bytes())
            assertEquals(version, talk.gaiaVersion)
            val handshake = talk.takeOutbox()
            assertTrue(handshake.isNotEmpty() && handshake.all(talk::allowed))
            assertEquals(version, BeyerStream().feed(handshake.last()).single().version)
            val mask = listOf(1, 2, 3, 21).fold(0) { set, command -> set or (1 shl command) }
            val info = protoMessage(1, protoInt(1, mask)) + protoMessage(3, protoInt(1, 4))
            talk.feed(bhpReply(version, 0, protoMessage(5, info)))
            assertEquals("Free BYRD", talk.state.modelName)
            assertTrue(talk.takeOutbox().all(talk::allowed))
            assertNull(talk.set(Command.ANC_MODE, 1))
            talk.feed(bhpReply(version, 2, protoMessage(6, protoInt(13, 0) + protoInt(10, 0))))
            val command = talk.set(Command.ANC_MODE, 1)!!.single()
            val decoded = BeyerStream().feed(command).single()
            assertEquals(version, decoded.version)
            assertArrayEquals(hex("32 02 68 02"), decoded.payload)
            assertNotNull(talk.eqPresetFrames("Bass boost"))
            assertFalse(talk.allowed(BeyerPacket.command(version, if (version == 1) 0x2E50 else 0x001D, if (version == 1) 0 else 0x40, 6)))
        }
    }

    @Test
    fun miyGestureEditPreservesTheOtherChunkAndCommitsOnce() {
        val keys = BeyerBhpKeys()
        keys.readMeta(BragiProto.parse(protoInt(1, 0) + protoInt(1, 1) + protoInt(1, 1) +
            protoInt(2, 7) + protoInt(3, 7) + protoInt(4, 2) + protoInt(5, 1))!!)
        val right = protoInt(1, 1) + protoInt(2, 1) + protoInt(3, 1) + protoInt(4, 1)
        val left = protoInt(1, 1) + protoInt(2, 2) + protoInt(3, 1) + protoInt(4, 1)
        keys.read(BragiProto.parse(protoMessage(1, protoMessage(1, right)))!!, false)
        assertNull(keys.group)
        keys.read(BragiProto.parse(protoMessage(1, protoMessage(1, left)))!!, true)
        val packets = keys.write(SettingChange.Choice("by_bhp_key_right_1_1_0", "by_bhp_next"), 40)!!
        val chunks = packets.map { BragiProto.parse(it)!!.message(16)!!.message(1)!! }
        assertEquals(listOf(0, 1), chunks.map { it.number(2) })
        assertEquals(listOf(0, 1), chunks.map { it.number(3) })
        assertEquals(listOf(2), chunks[0].message(1)!!.fields(4).map { it.int() })
        assertArrayEquals(left, chunks[1].fields(1).single().data)
    }

    @Test
    fun miyLegacySppDiscoveryAndCompatibilityGatt() {
        val model = BeyerModels.fromName("Amiron")!!
        val spp = BeyerLegacyTalk(model)
        assertArrayEquals(hex("55 00 06 00 00 AA"), spp.start().single())
        val terminated = hex("55 00 07 00 00 FF AA")
        spp.feed(hex("55 00 09 00 80 18 2A 19 AA") + terminated)
        assertArrayEquals(hex("55 00 06 18 00 AA"), spp.takeOutbox().single())
        spp.feed(hex("55 00 06 18 63 AA"))
        assertEquals(99, spp.state.batteryLeft)
        spp.feed(hex("55 00 05 18 48"))
        assertEquals(72, spp.state.batteryLeft)

        val gatt = BeyerLegacyTalk(model, setOf(BeyerProperties.VERSION, BeyerProperties.READ), setOf(BeyerProperties.WRITE))
        gatt.feed(GattEnvelope.received(BeyerProperties.VERSION, "1.3.15".encodeToByteArray()))
        assertTrue(gatt.takeOutbox().any { it.contentEquals(hex("00 00 02 00 00 00 0D")) })
        gatt.feed(GattEnvelope.received(BeyerProperties.READ, hex("00 0D 00")))
        assertArrayEquals(hex("00 00 02 00 0D 09"), gatt.eqPresetFrames("Bass boost")!!.first())
        assertFalse(gatt.allowed(hex("00 00 02 00 05 01")))
    }
}
