package io.github.omegadestroyer.pairfree.protocol.denon

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DenonPerlCryptoTest {
    @org.junit.jupiter.api.Test
    fun aStoredKeyStartsTheHandshakeAndForgettingItClearsIt() {
        var kept: String? = null
        val session = DenonPerlSession(true, true) { ByteArray(12) }
        session.keep = { kept = it }
        session.restore("not a key")
        org.junit.jupiter.api.Assertions.assertTrue(session.takeOutbox().isEmpty())
        session.restore("00112233445566778899aabbccddeeff")
        org.junit.jupiter.api.Assertions.assertEquals(listOf(DenonCommands.CHALLENGE), session.takeOutbox())
        session.change(io.github.omegadestroyer.pairfree.protocol.SettingChange.Press("denon_key_remove"))
        org.junit.jupiter.api.Assertions.assertEquals("", kept)
    }

    @Test
    fun aesMatchesTheFipsVector() {
        val key = ByteArray(16) { it.toByte() }
        val out = DenonPerlAes.encryptBlock(key, hex("00112233445566778899aabbccddeeff"))
        assertArrayEquals(hex("69c4e0d86a7b0430d8cdb78070b4c55a"), out)
    }

    @Test
    fun gcmSealMatchesTheKnownAnswer() {
        val key = ByteArray(16) { it.toByte() }
        val j0 = ByteArray(12) { it.toByte() } + byteArrayOf(0,0,0,2)
        val (ct, tag) = DenonPerlGcm.seal(key, j0, ByteArray(0), "hello perl".encodeToByteArray())
        assertArrayEquals(hex("db43768a3ccd8d93944d"), ct)
        assertArrayEquals(hex("28a2950f0b87b4bcfbedacd29d953616"), tag)
        val pt = DenonPerlGcm.open(key, j0, ByteArray(0), ct, tag)
        assertArrayEquals("hello perl".encodeToByteArray(), pt)
    }

    @Test
    fun gcmHonoursTheAadAndRejectsBadTags() {
        val key = ByteArray(16) { it.toByte() }
        val j0 = ByteArray(12) { it.toByte() } + byteArrayOf(0,0,0,2)
        val plain = byteArrayOf(0x00,0x48,0x00,0x01,0x01)
        val (ct, tag) = DenonPerlGcm.seal(key, j0, "AADD".encodeToByteArray(), plain)
        assertArrayEquals(hex("b36e1ae752"), ct)
        assertArrayEquals(hex("cbbed31f42f52e844455037ca2b34dff"), tag)
        assertArrayEquals(plain, DenonPerlGcm.open(key, j0, "AADD".encodeToByteArray(), ct, tag))
        assertNull(DenonPerlGcm.open(key, j0, "AADD".encodeToByteArray(), ct, tag.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }))
        assertNull(DenonPerlGcm.open(key, j0, ByteArray(0), ct, tag))
    }

    private fun hex(text: String): ByteArray = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
