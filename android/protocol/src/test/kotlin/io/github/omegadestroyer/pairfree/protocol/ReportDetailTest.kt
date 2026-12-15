package io.github.omegadestroyer.pairfree.protocol

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What a device report's connection log may hold at each level: steps, and messages only as direction and time. */
class ReportDetailTest {
    private fun log(vararg lines: Pair<Long, String>) = lines.fold(ConnectionLog()) { log, (ms, line) -> log.add(ms, line) }

    private val sample = log(
        100L to "gatt: link up",
        120L to "send 0110aabbccddeeff00112233445566778899",
        130L to "recv JblP4Packet(feature=1, payload=Other phone's name)",
        140L to "reply [+CKPD: AB12CD34EF56GH] ok=true error=null",
        150L to "no acknowledgement for FirmwareUpdateStart",
        160L to "mtu 247 (status 0)",
    )

    @Test
    fun conciseCarriesNoConnectionLog() {
        assertEquals(emptyList<String>(), sample.lines(ReportDetail.CONCISE, 150))
    }

    @Test
    fun mediumCarriesTheStepsOnly() {
        assertEquals(listOf("+100 gatt: link up", "+160 mtu 247 (status 0)"), sample.lines(ReportDetail.MEDIUM, 150))
    }

    @Test
    fun fullShowsEachMessageAsDirectionAndTimeOnly() {
        val lines = sample.lines(ReportDetail.FULL, 150)
        assertEquals(
            listOf(
                "+100 gatt: link up",
                "+120 send (contents not recorded)",
                "+130 recv (contents not recorded)",
                "+140 reply (contents not recorded)",
                "+150 no acknowledgement (contents not recorded)",
                "+160 mtu 247 (status 0)",
            ),
            lines,
        )
    }

    @Test
    fun noLevelCarriesAMessageOrAFirmwareName() {
        for (detail in ReportDetail.entries) {
            val text = sample.lines(detail, 150).joinToString("\n")
            for (secret in listOf("0110aabb", "Other phone", "AB12CD34", "Firmware")) assertFalse(text.contains(secret), "$detail shows $secret")
        }
    }

    @Test
    fun stepsHaveAddressesMaskedAndLongHexWithheld() {
        val lines = log(
            5L to "could not open: connect to 12:34:56:78:9A:BC failed",
            6L to "services 00112233445566778899aabb found",
        ).lines(ReportDetail.MEDIUM, 150)
        assertEquals(listOf("+5 could not open: connect to 12:34:56:XX:XX:XX failed", "+6 services (hex withheld) found"), lines)
    }

    @Test
    fun aBusyChannelDoesNotPushTheStepsOut() {
        var log = log(1L to "gatt: link up")
        repeat(1000) { log = log.add(2L + it, "recv ${"%04x".format(it)}") }
        assertTrue(log.lines(ReportDetail.MEDIUM, 150).single().endsWith("gatt: link up"))
        assertEquals(100, log.lines(ReportDetail.FULL, 1000).count { it.contains("recv") })
    }

    @Test
    fun theReportShowsTheLastLinesInOrder() {
        var log = ConnectionLog()
        repeat(300) { log = log.add(it.toLong(), "step $it") }
        val lines = log.lines(ReportDetail.MEDIUM, 3)
        assertEquals(listOf("+297 step 297", "+298 step 298", "+299 step 299"), lines)
    }
}
