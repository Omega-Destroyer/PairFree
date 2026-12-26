package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import io.github.omegadestroyer.pairfree.protocol.repoFile
import io.github.omegadestroyer.pairfree.protocol.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal val vectors = Json.parseToJsonElement(repoFile("data/denon/test_vectors.json").readText()).jsonObject

class DenonTest {
    private val pro = vectors.getValue("perl_pro").jsonArray.map { it.jsonObject }
    private fun reply(index: Int) = pro[index].str("rx").hexBytes()

    @Test
    fun hardwareReadsAndPoll() {
        val s = DenonSession()
        val queue = ArrayDeque(s.start())
        for (v in pro) {
            val id = queue.removeFirst()
            assertEquals(v.str("id"), id)
            assertTrue(s.allowed(id))
            assertArrayEquals(v.str("tx").hexBytes(), s.bytes(id))
            val answers = v.str("rx").hexBytes().flatMap { s.feed(byteArrayOf(it)).answers }
            assertTrue(s.answers(id, answers.single()))
            queue.addAll(s.takeOutbox())
        }
        assertTrue(queue.isEmpty())
        assertEquals("Denon PerL Pro", s.state.modelName)
        assertEquals("Denon PerL Pro", s.state.firmware?.code)
        assertEquals("450215", s.state.firmware?.version)
        assertEquals(75, s.state.batteryLeft)
        assertEquals(70, s.state.batteryRight)
        assertNull(s.state.batteryCase)
        assertEquals(listOf("right", "connected", "-76"), s.groups.single { it.key == "denon_connection" }.settings.map { (it as Setting.Information).value })
        assertEquals(listOf("extended_info", "battery_levels"), s.poll())
        assertNull(s.set(Command.ANC_MODE, 1))
        assertFalse(s.allowed("headset_indication"))
        assertFalse(s.allowed("factory_reset"))
    }

    @Test
    fun onlyMatchingInformationUnlocksFeatureReads() {
        val s = DenonSession()
        val oldNura = reply(0).apply { fill(0, 13, 17) }
        val otherVendor = reply(0).apply { this[5]++ }
        val noAck = reply(0).apply { this[6] = 0 }
        val err = "ff0300016872800101".hexBytes()
        assertFalse(s.feed(otherVendor + noAck + err + oldNura + reply(2) + reply(3) + reply(4)).changed)
        assertTrue(s.takeOutbox().isEmpty())
        assertTrue(s.poll().isEmpty())
        assertFalse(s.allowed("features"))
        assertFalse(s.allowed("battery_levels"))
        // NuraTrue at the lower serial and Denon firmware boundaries. Short GAIA 4 length.
        assertTrue(s.feed("ff010009687280010001c9c3800003d090".hexBytes()).changed)
        assertEquals("Denon PerL", s.state.modelName)
        assertArrayEquals("ff040000001d0001".hexBytes(), s.bytes("features"))
        s.takeOutbox()
        s.feed("ff030003001d0101000004".hexBytes())
        assertTrue(s.takeOutbox().isEmpty())
    }

    @Test
    fun featurePagesAndBatteryNotificationsStaySeparateFromAcknowledgements() {
        val s = DenonSession()
        s.feed(reply(0))
        s.takeOutbox()
        s.feed("ff030003001d0101010004".hexBytes())
        val next = s.takeOutbox().single()
        assertArrayEquals("ff04020000001d0002".hexBytes(), s.bytes(next))
        s.feed("ff030003001d0102000d01".hexBytes())
        assertEquals(listOf("battery_components"), s.takeOutbox())
        assertFalse(s.allowed(next))
        s.feed("ff030005001d1b000301070103".hexBytes())
        assertArrayEquals("ff04020002001d1a010301".hexBytes(), s.bytes(s.takeOutbox().single()))
        val levels = s.feed("ff030006001d1a81032101410233".hexBytes())
        assertTrue(levels.answers.isEmpty())
        assertEquals(33, s.state.batteryCase)
        assertEquals(65, s.state.batteryLeft)
        assertNull(s.state.batteryRight)
        assertFalse(s.feed("ff030003001d1b01013300".hexBytes()).changed)
        val error = s.feed("ff030001001d1b8101".hexBytes())
        assertTrue(s.answers("battery_levels", error.answers.single()))
        assertFalse(error.changed)
        s.feed("ff030002001d1b0103ff".hexBytes())
        assertNull(s.state.batteryCase)
        assertEquals(65, s.state.batteryLeft)
    }

    @Test
    fun peerChangesRefreshTheRoleWithoutExposingIdentity() {
        val s = DenonSession()
        val leftAlone = reply(1).apply {
            this[12]++
            this[lastIndex - 1] = 0x80.toByte()
            this[lastIndex] = 0
        }
        s.feed(byteArrayOf(0, 1, 2) + reply(0) + leftAlone)
        assertEquals(listOf("left", "disconnected"), s.groups.single { it.key == "denon_connection" }.settings.map { (it as Setting.Information).value })
        s.takeOutbox()
        val event = s.feed("ff0300036872000e000a03".hexBytes())
        assertTrue(event.answers.isEmpty())
        assertEquals(listOf("extended_info"), s.takeOutbox())
    }
}
