package io.github.omegadestroyer.pairfree.protocol

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReportDetailTest {
    private val frame = "  +120 send 0110 (2 bytes, mtu 512)"
    private val received = "+130 recv JblP4Packet(feature=1)"
    private val milestone = "+140 gatt: link up"

    @Test
    fun conciseKeepsNoConnectionLines() {
        assertFalse(ReportDetail.CONCISE.keepsConnectionLine(frame))
        assertFalse(ReportDetail.CONCISE.keepsConnectionLine(milestone))
    }

    @Test
    fun mediumKeepsMilestonesAndDropsFrames() {
        assertFalse(ReportDetail.MEDIUM.keepsConnectionLine(frame))
        assertFalse(ReportDetail.MEDIUM.keepsConnectionLine(received))
        assertTrue(ReportDetail.MEDIUM.keepsConnectionLine(milestone))
    }

    @Test
    fun fullKeepsEveryConnectionLine() {
        assertTrue(ReportDetail.FULL.keepsConnectionLine(frame))
        assertTrue(ReportDetail.FULL.keepsConnectionLine(received))
        assertTrue(ReportDetail.FULL.keepsConnectionLine(milestone))
    }
}
