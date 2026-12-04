package io.github.omegadestroyer.pairfree.protocol.moondrop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
private fun String.bytes() = replace(" ", "").let { s -> ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }

/**
 * Moondrop's GAIA frames (docs/moondrop/PROTOCOL.md sections 3, 5 and 17). The vectors are the hand-worked ones in that document, built from the app's writer
 * and reader; none is a capture from earbuds.
 */
class MoondropPacketTest {
    @Test
    fun theBatteryReadIsTheDocumentedBytes() {
        val read = MoondropPacket.request(0x0D, 1, byteArrayOf(1, 2))
        // The word: feature 13 << 9 is 1A00, command 1 makes 1A01.
        assertEquals(0x1A01, read.word)
        assertEquals("001d1a010102", read.raw().hex())
        // The serial envelope at transport version 4 (PROTOCOL.md section 17), and at the version-3 example of section 5.
        assertEquals("ff04000200 1d1a010102".replace(" ", ""), read.classic(4).hex())
        assertEquals("ff030001001d1a0101", MoondropPacket.request(0x0D, 1, byteArrayOf(1)).classic(3).hex())
        // Before the earbuds agree to 4 the app writes version 1.
        assertEquals("ff010002001d1a010102", read.classic().hex())
    }

    @Test
    fun aReplyAndANotificationCarryTheirTypeInTheWord() {
        val reply = MoondropReader(classic = false).feed("001d1b01015002 4b".bytes()).single()
        assertEquals(0x0D, reply.feature)
        assertTrue(reply.isReply)
        assertEquals(1, reply.command)
        assertEquals("01500 24b".replace(" ", ""), reply.payload.hex())
        val note = MoondropReader(false).feed("001d1a8100".bytes()).single()
        assertTrue(note.isNotification)
        assertEquals(0x0D, note.feature)
        assertEquals(MoondropPacket.TYPE_ERROR, MoondropPacket(0x001D, MoondropPacket.word(1, 1, MoondropPacket.TYPE_ERROR)).type)
    }

    @Test
    fun theNegotiationWordGetsTheAcknowledgementBit() {
        // Vendor 000A, word 0300, no payload; the answer is 8300 with a status, the protocol version and the API's major and minor.
        val ask = MoondropPacket(MoondropPacket.VENDOR_NEGOTIATION, 0x0300)
        assertEquals("000a0300", ask.raw().hex())
        val answer = MoondropReader(false).feed("000a830000030201".bytes()).single()
        assertEquals(0x8300, answer.word)
        assertEquals("00030201", answer.payload.hex())
    }

    @Test
    fun theSerialReaderJoinsSplitsAndSkipsGarbage() {
        val reader = MoondropReader(classic = true)
        val one = MoondropPacket.request(0x0D, 1, byteArrayOf(1, 2)).classic(4)
        val two = MoondropPacket(0x001D, MoondropPacket.word(0x0D, 1, MoondropPacket.TYPE_RESPONSE), "0150024b".bytes()).classic(4)
        // Two frames in one read, after a stray byte; then one cut in the middle.
        val joined = reader.feed(byteArrayOf(0x00) + one + two)
        assertEquals(2, joined.size)
        assertEquals("0150024b", joined[1].payload.hex())
        assertTrue(reader.feed(two.copyOfRange(0, 6)).isEmpty())
        assertEquals(1, reader.feed(two.copyOfRange(6, two.size)).size)
    }

    @Test
    fun aLongPayloadNeedsVersion4AndTheTwoByteLength() {
        val payload = ByteArray(300) { it.toByte() }
        val frame = MoondropPacket(0x001D, 0x3A00, payload).classic(4)
        assertEquals("ff040201 2c".replace(" ", ""), frame.copyOfRange(0, 5).hex())
        val back = MoondropReader(true).feed(frame).single()
        assertEquals(300, back.payload.size)
        var refused = false
        try {
            MoondropPacket(0x001D, 0x3A00, payload).classic(1)
        } catch (e: IllegalArgumentException) {
            refused = true
        }
        assertTrue(refused)
    }

    @Test
    fun aChecksumByteIsSkippedNotChecked() {
        // Flag bit 0: one more byte follows the payload, which the app's reader consumes without reading.
        val frame = "ff04010100 1d1a0101".replace(" ", "").bytes() + byteArrayOf(0x55)
        val reader = MoondropReader(true)
        assertEquals(2, reader.feed(frame + MoondropPacket.request(0x0D, 0).classic(4)).size)
    }
}
