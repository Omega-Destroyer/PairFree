package io.github.omegadestroyer.pairfree.protocol.jbl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class JblLive775Test {
    private fun live() = JblPersonifiMode(p4 = false, statusOnly = true)
    private fun List<JblFrame>.wire() = single().bytes().joinToString("") { "%02x".format(it) }

    @Test fun statusPerTone() {
        val mode = live()
        assertEquals("aaa103000201", mode.begin().wire())
        mode.reply(byteArrayOf(2, 2, 1))
        for ((left, hz) in listOf(true to 1000, true to 500, false to 1000)) {
            assertEquals("aaa10101", mode.tone(left, hz).wire())
            assertNull(mode.confirmedHz)
            mode.reply(byteArrayOf(2, 3, 0))
            assertNull(mode.confirmedHz)
            mode.reply(byteArrayOf(2, 1, 1, 2, 1))
            assertEquals(hz, mode.confirmedHz)
        }
        assertEquals("aaa103000200", mode.end().wire())
        mode.reply(byteArrayOf(2, 2, 1))
        assertNull(mode.confirmedHz)
    }

    @Test fun rejectInterruptionsAndStaleFrequency() {
        for (status in listOf(0, 3, 4)) {
            val mode = live()
            mode.begin()
            mode.tone(true, 1000)
            mode.reply(byteArrayOf(2, 6, -24, 3, 0, 0))
            mode.reply(byteArrayOf(2, 2, status.toByte()))
            assertEquals(status, mode.testStatus)
            mode.reply(byteArrayOf(2, 2, 1))
            assertNull(mode.confirmedHz)
        }
    }

    @Test fun existingA1StillNeedsFrequency() {
        val mode = JblPersonifiMode(false)
        assertEquals("aaa1050002010301", mode.begin().wire())
        assertEquals("aaa10800050106e8030000", mode.tone(true, 1000).wire())
        mode.reply(byteArrayOf(2, 2, 1))
        assertNull(mode.confirmedHz)
        mode.reply(byteArrayOf(2, 6, -24, 3, 0, 0))
        assertEquals(1000, mode.confirmedHz)
    }
}
