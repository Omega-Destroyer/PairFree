package io.github.omegadestroyer.pairfree.protocol.oneplus

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** HeyMelody's hearing enhancement test (docs/oneplus/PROTOCOL.md section 12) against the bytes the app builds. */
class OneplusHearingTestTest {
    private fun packets(frames: List<ByteArray>) = frames.flatMap { OneplusParser().feed(it) }

    private fun test(): OneplusHearingTest {
        val session = OneplusSession(OneplusModels.ALL.first { OneplusHearingTest.ENHANCEMENT_FEATURE in it.switches })
        return session.hearingTest("T")!!
    }

    @Test
    fun onlyModelsWithTheEnhancementSwitchOfferIt() {
        assertNotNull(OneplusSession(OneplusModels.ALL.first { 11 in it.switches }).hearingTest("T"))
        assertNull(OneplusSession(OneplusModels.ALL.first { 11 !in it.switches }).hearingTest("T"))
    }

    @Test
    fun theToneIsThreeOneAndThePointsThreeBytes() {
        val t = test()
        val open = packets(t.start()).single()
        assertEquals(OneplusCommand.SET_HEARING_STATUS, open.command)
        assertEquals(listOf(2, 1), open.payload.map { it.toInt() })
        // The first point: left earbud, type 1, slider at position 5 = -19 dB (0xED).
        val tone = packets(t.tone()).single()
        assertEquals(OneplusCommand.SET_HEARING_DETECT, tone.command)
        assertEquals(listOf(3, 1, 1, 1, 0xED), tone.payload.map { it.toInt() and 0xFF })
        // Moving the slider to the loudest position sends -55 dB.
        assertEquals(-55 and 0xFF, packets(t.setLevel(0)).single().payload.last().toInt() and 0xFF)
        // Next pauses and plays the following point.
        val next = packets(t.next())
        assertEquals(listOf(4), next[0].payload.map { it.toInt() })
        assertEquals(listOf(3, 1, 1, 2, 0xED), next[1].payload.map { it.toInt() and 0xFF })
    }

    @Test
    fun saveSendsTheTwelvePointsTheIdAndTheNameThenTurnsTheEnhancementOn() {
        val t = test()
        repeat(12) { t.next() }
        assertTrue(t.finished)
        assertEquals(listOf(listOf(4), listOf(2, 0)), bytes(t.finish()))
        val frames = packets(t.save())
        assertEquals(listOf(OneplusCommand.SET_HEARING_DETECT, OneplusCommand.SET_SWITCH), frames.map { it.command })
        val save = frames[0].payload
        assertEquals(3, save[0].toInt())
        assertEquals(12, save[1].toInt())
        assertEquals(2 + 36 + 4 + 1, save.size)
        // The right earbud's points are device 2, types 1 to 6.
        assertEquals(listOf(2, 1), listOf(save[2 + 18].toInt(), save[2 + 19].toInt()))
        assertEquals('T'.code, save.last().toInt())
        assertEquals(listOf(11, 1), frames[1].payload.map { it.toInt() })
        assertTrue(frames.all { it.command in OneplusSession.ALLOWED })
    }

    private fun bytes(frames: List<ByteArray>) = packets(frames).map { p -> p.payload.map { it.toInt() and 0xFF } }

    private fun direct(kind: OneplusHearingTest.Kind, scan: () -> ByteArray? = { null }) =
        OneplusHearingTest({ command, payload -> OneplusPacket(command, 1, ByteArray(payload.size) { payload[it].toByte() }).bytes() }, 0x01020304, "T", kind, true, scan)

    @Test
    fun theEarScanIsStartedWithTheIdAndSentBackUntouched() {
        var data: ByteArray? = null
        val t = direct(OneplusHearingTest.Kind.SLIDER) { data }
        assertEquals(listOf(listOf(14), listOf(1, 14), listOf(4, 1, 1, 2, 3, 4)), bytes(t.startScan()))
        assertEquals(listOf(listOf(4, 0, 1, 2, 3, 4)), bytes(t.stopScan()))
        data = byteArrayOf(9, 8, 7)
        repeat(12) { t.next() }
        val on = packets(t.audition(true))
        assertEquals(listOf(OneplusCommand.SET_HEARING_DETECT, OneplusCommand.SET_EAR_SCAN), on.map { it.command })
        // The audition carries an id of 0 and no name; the scan goes with mode 1, its length low byte first.
        assertEquals(2 + 36 + 4, on[0].payload.size)
        assertEquals(1, on[0].payload[0].toInt())
        assertEquals(listOf(0, 0, 0, 0), on[0].payload.takeLast(4).map { it.toInt() })
        assertEquals(listOf(1, 3, 0, 9, 8, 7, 0, 0, 0, 0), bytes(t.audition(true))[1])
        assertEquals(listOf(listOf(2), listOf(2)), bytes(t.audition(false)))
        assertEquals(listOf(3, 3, 0, 9, 8, 7, 1, 2, 3, 4), bytes(t.save()).last())
        assertTrue(packets(t.startScan() + t.save()).all { it.command in OneplusSession.ALLOWED })
    }

    @Test
    fun theSessionKeepsTheScanOfItsEvent() {
        val session = OneplusSession(OneplusModels.ALL.first { it.earScan })
        val t = session.hearingTest("T")!!
        val id = packets(t.startScan()).last().payload.takeLast(4)
        assertNull(t.scanned)
        val event = byteArrayOf(14, 0, 2, 0, 5, 6) + id.toByteArray()
        session.receive(OneplusPacket(OneplusCommand.EVENT, 1, event).bytes())
        assertEquals(listOf<Byte>(5, 6), t.scanned?.toList())
    }

    @Test
    fun realmesFinerSliderPlaysItsOwnLevelsAndSavesTheNearestOfTwelve() {
        val t = direct(OneplusHearingTest.Kind.FINE_SLIDER)
        assertEquals(listOf(3, 1, 1, 1, -25 and 0xFF), bytes(t.tone()).single())
        assertEquals(listOf(3, 1, 1, 1, -120 and 0xFF), bytes(t.setLevel(0)).single())
        assertEquals(-55, t.dbs.first())
        t.setLevel(13)
        assertEquals(-19, t.dbs.first())
        // -22 lies as near -25 as -19: the lower is kept.
        t.setLevel(11)
        assertEquals(-25, t.dbs.first())
    }

    @Test
    fun hearIdHalvesTheRangeUntilTheThresholdIsFound() {
        val t = direct(OneplusHearingTest.Kind.ASK)
        assertEquals(listOf(3, 1, 1, 1, 0), bytes(t.tone()).single())
        // Heard at 0: half of the 60 dB below.
        assertEquals(listOf(listOf(4), listOf(3, 1, 1, 1, -30 and 0xFF)), bytes(t.answer(true)))
        // Not heard at -30: half of the last step back up.
        assertEquals(listOf(listOf(4), listOf(3, 1, 1, 1, -15 and 0xFF)), bytes(t.answer(false)))
        assertEquals(-22, run { t.answer(true); t.db })
        // -19 is within 4 dB of the -15 already heard, so the point ends there and the next one starts at 0 dB.
        t.answer(false)
        assertEquals(1, t.points.indexOf(t.current))
        assertEquals(-19, t.dbs.first())
        assertEquals(0, t.db)
        // Any mix of answers ends inside the range, never looping.
        var taps = 0
        while (!t.finished && taps < 200) { t.answer(taps % 100 < 50); taps++ }
        assertTrue(t.finished)
        assertTrue(t.dbs.all { it in OneplusHearingTest.ASK_LOW..OneplusHearingTest.ASK_HIGH })
    }
}
