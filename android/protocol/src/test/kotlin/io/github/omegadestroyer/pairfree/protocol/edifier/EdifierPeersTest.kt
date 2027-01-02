package io.github.omegadestroyer.pairfree.protocol.edifier

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EdifierPeersTest {
    private fun reply(index: Int, payload: ByteArray): ByteArray {
        val body = byteArrayOf(0xBB.toByte(), 0xEC.toByte(), index.toByte(), 0, payload.size.toByte()) + payload
        return body + (body.fold(0) { a, b -> a + (b.toInt() and 0xFF) } and 0xFF).toByte()
    }

    private fun entry(name: String, last: Int): ByteArray =
        byteArrayOf((name.length + 6).toByte()) + name.encodeToByteArray() + byteArrayOf(1, 2, 3, 4, 5, last.toByte())

    private fun rows(s: EdifierSession) = s.groups.flatMap { it.settings }.filterIsInstance<Setting.Choice>().associateBy { it.key }

    @Test
    fun thePairingRecordIsAskedForWhereTheModelKeepsOneAndItsDevicesCanBeConnectedAndForgotten() {
        val s = EdifierSession(isTws = true)
        val function = ByteArray(32).also { it[22] = 0x40 }
        s.feed(reply(216, function))
        val query = byteArrayOf(0xEC.toByte(), 173.toByte())
        assertTrue(s.takeOutbox().any { it.contentEquals(query) })
        assertTrue(s.allowed(query))
        // two devices, the first of them connected
        s.feed(reply(173, byteArrayOf(2, 1) + entry("Phone", 1) + entry("Laptop", 2)))
        assertEquals(listOf("Laptop"), rows(s).getValue("edifier_peer_connect").options)
        assertEquals(listOf("Phone"), rows(s).getValue("edifier_peer_disconnect").options)
        assertEquals(listOf("Phone", "Laptop"), rows(s).getValue("edifier_peer_delete").options)
        val forget = s.change(SettingChange.Choice("edifier_peer_delete", "Laptop"))!!.single()
        assertArrayEquals(byteArrayOf(0xEC.toByte(), 176.toByte(), 1, 2, 3, 4, 5, 2), forget)
        assertTrue(s.allowed(forget))
    }
}
