package io.github.omegadestroyer.pairfree.protocol.ugreen

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class UgreenSessionTest {
    @Test
    fun theStatusQueryIsTheAppsTlvQueryOfEverything() {
        val session = UgreenSession(null)
        val status = session.start()[1]
        assertArrayEquals(byteArrayOf(0x01, 1, 0x00, 0x01, 0x00), status)
        val frame = session.bytes(status)
        // SOF, control with the TLV flag, sequence, command, length 3, then type 0, one byte, 0.
        assertEquals(0x80.toByte(), frame[1])
        assertArrayEquals(byteArrayOf(0, 3, 0, 1, 0), frame.copyOfRange(4, 9))
        assertArrayEquals(byteArrayOf(0x01, 1, 0x00, 0x01, 0x00), session.poll().single())
    }
}
