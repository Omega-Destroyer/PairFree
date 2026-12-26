package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.sennheiser.Gaia3Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DenonPerlSessionTest {
    @Test
    fun handshakeAnswersTheChallengeAtOnce() {
        val s = DenonPerlSession(ByteArray(16) { 1 }, pro = true)
        s.feed(gaia(0x8001, byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8)))
        val fed = s.feed(gaia(0x8002, byteArrayOf(0) + ByteArray(16) { 9 }))
        assertTrue(fed.now.isNotEmpty())
        assertEquals(0, s.takeOutbox().size)
    }

    @Test
    fun theSendListIsClosedBeforeTheHandshake() {
        val s = DenonPerlSession(ByteArray(16) { 1 }, pro = true)
        for (word in listOf(0x0049, 0x007F, 0x0101)) assertFalse(s.allowed(Gaia3Packet(0x6872, word)))
        assertTrue(s.allowed(s.start().single()))
    }

    private fun gaia(word: Int, payload: ByteArray): ByteArray {
        val head = byteArrayOf(0xFF.toByte(), 3, 0, payload.size.toByte())
        return head + byteArrayOf(0x68.toByte(), 0x72.toByte(), (word shr 8).toByte(), word.toByte()) + payload
    }
}
