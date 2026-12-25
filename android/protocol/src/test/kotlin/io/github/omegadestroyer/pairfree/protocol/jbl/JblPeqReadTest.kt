package io.github.omegadestroyer.pairfree.protocol.jbl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The PEQ the Airoha models hold, read back (docs/jbl/PROTOCOL.md section 11.2): the audio path, the PEQ subset, the group in use and, for a custom group, its UI data (EF00 plus the
 * slot) and extra data (EF10 plus the slot). Answers are synthetic, laid out as `AirohaPEQControl`, `PeqStageLoadUiData` and `PeqStageLoadUiExtData` read them.
 */
class JblPeqReadTest {
    private fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    private fun nv(data: ByteArray) = RacePacket(JblRace.NV_READ, le16(data.size) + data, JblRace.TYPE_RESPONSE)

    /** A PEQ subset of [keys]: the count, then one record of one entry per group. */
    private fun subset(keys: List<Int>) = le16(keys.size) + keys.flatMap { (le16(1) + le16(0) + le16(it)).toList() }.toByteArray()

    private fun session(chip: String): JblSession {
        val s = JblSession(JblModels.ALL.first { it.name == "JBL Tune 670NC" })
        s.start()
        val text = chip.encodeToByteArray()
        s.receive(RacePacket(JblRace.NV_READ, le16(text.size) + text, JblRace.TYPE_RESPONSE))
        // The assistant read the chip answer starts: the phone's own.
        s.receive(nv(byteArrayOf(0xFF.toByte())))
        s.takeOutbox()
        return s
    }

    /** The poll that starts the read, and what it asks: the batteries, then the PEQ's first read. */
    private fun startRead(s: JblSession, expectFirst: RacePacket) {
        val poll = s.batteryRequests()
        assertEquals(expectFirst.bytes().toList(), poll.last().bytes().toList())
        assertTrue(s.allowed(poll.last()))
    }

    private fun ui(bands: List<Pair<Int, Double>>) = byteArrayOf(1, 0, 0, 0, 0) + bands.flatMap { (hz, g) ->
        (byteArrayOf(1, 2) + le32(hz * 100) + le32((g * 100).toInt()) + le32((hz / 0.91 * 100).toInt()) + le32(91)).toList()
    }.toByteArray() + ByteArray((10 - bands.size) * 18)

    private fun ext(category: Int, masterHundredths: Int, payloadId: Int = 0) =
        le32(category) + le32(payloadId) + le32(48000) + le16(5) + le32(masterHundredths)

    private fun row(s: JblSession) = s.eq

    @Test
    fun aPresetKeptByItsGroupIsFoundByItsPosition() {
        val s = session("AB1552")
        startRead(s, RacePacket.nvRead(JblRace.PEQ_AUDIO_PATH, 1000))
        s.receive(nv(ByteArray(4)))
        // Eight groups; the eighth runs: Airoha's category 8 is JBL's 7, STUDIO.
        s.receive(nv(subset((0 until 8).map { 0xF300 + it })))
        s.receive(RacePacket(JblRace.MMI_GET, byteArrayOf(0, 0, 0, 8), JblRace.TYPE_RESPONSE))
        val eq = row(s)
        assertNotNull(eq)
        assertEquals(7, eq!!.category)
        assertEquals(10, eq.bands.size)
    }

    @Test
    fun aCustomCurveComesWithItsBandsAndMasterGain() {
        val s = session("AB1568")
        startRead(s, RacePacket.nvRead(JblRace.NV_NVDM_VERSION, 1000))
        s.receive(nv(byteArrayOf(1)))
        s.receive(nv(ByteArray(4)))
        val custom0 = JblRace.PEQ_COEF_BASE + JblRace.PEQ_CUSTOM_OFFSET
        s.receive(nv(subset(listOf(custom0))))
        s.receive(RacePacket(JblRace.MMI_GET, byteArrayOf(0, 0, 0, 1), JblRace.TYPE_RESPONSE))
        assertNull(row(s), "the bands are still to come")
        val bands = listOf(60 to 3.0, 250 to 0.0, 1000 to -2.0)
        s.receive(nv(ui(bands)))
        // The extra data: the category 103 (Harman's custom EQ), the payload id, 48000, three bands and a master gain of -1.5 dB.
        s.receive(nv(ext(103, -150)))
        val eq = row(s)!!
        assertEquals(JblEqWire.CUSTOM, eq.category)
        assertEquals(listOf(3.0f, 0.0f, -2.0f), eq.bands.map { it.gainDb })
        assertEquals(-1.5f, eq.leftGain)
    }

    /**
     * Issue #4: the Live Buds 3's control class writes a curve of the user's own through Airoha's EQSettings2 entry
     * (`gi.c.G1`), which keeps EQSettings2.CUSTOMIZED_EQ (230) in the extra data and no payload id (index -1), as JBL's
     * app does. The read-back (shared by every Airoha model) must take that curve as the user's own all the same.
     */
    @Test
    fun aCustomCurveWrittenByJblsAppNamesCategory230() {
        val s = session("AB1568")
        startRead(s, RacePacket.nvRead(JblRace.NV_NVDM_VERSION, 1000))
        s.receive(nv(byteArrayOf(1)))
        s.receive(nv(ByteArray(4)))
        val custom0 = JblRace.PEQ_COEF_BASE + JblRace.PEQ_CUSTOM_OFFSET
        s.receive(nv(subset(listOf(custom0))))
        s.receive(RacePacket(JblRace.MMI_GET, byteArrayOf(0, 0, 0, 1), JblRace.TYPE_RESPONSE))
        assertNull(row(s), "the bands are still to come")
        s.receive(nv(ui(listOf(60 to 3.0, 250 to 0.0, 1000 to -2.0))))
        s.receive(nv(ext(230, -150, payloadId = -1)))
        assertNotNull(row(s), "a curve under category 230 is the user's own")
        val eq = row(s)!!
        assertEquals(JblEqWire.CUSTOM, eq.category)
        assertEquals(listOf(3.0f, 0.0f, -2.0f), eq.bands.map { it.gainDb })
        assertEquals(-1.5f, eq.leftGain)
    }

    @Test
    fun theChipsThatKeepEveryCurveInSlotZeroNameThePresetInTheExtraData() {
        val s = session("AB1568")
        startRead(s, RacePacket.nvRead(JblRace.NV_NVDM_VERSION, 1000))
        s.receive(nv(byteArrayOf(1)))
        s.receive(nv(ByteArray(4)))
        s.receive(nv(subset(listOf(JblRace.PEQ_COEF_BASE + JblRace.PEQ_CUSTOM_OFFSET))))
        s.receive(RacePacket(JblRace.MMI_GET, byteArrayOf(0, 0, 0, 1), JblRace.TYPE_RESPONSE))
        s.receive(nv(ui(listOf(100 to 4.0))))
        // Category 8 is STUDIO.
        s.receive(nv(ext(8, 0)))
        assertEquals(7, row(s)!!.category)
    }

    @Test
    fun aWriteOfThePhonesTakesTheReadsPlace() {
        val s = session("AB1552")
        startRead(s, RacePacket.nvRead(JblRace.PEQ_AUDIO_PATH, 1000))
        // The user changes the EQ before the read is answered: the read is let go, and a late answer changes nothing.
        val bands = JblEq.custom(List(10) { 0f })
        assertNotNull(s.eqWrite(null, List(10) { 0f }))
        assertTrue(bands.isNotEmpty())
        s.receive(nv(ByteArray(4)))
        assertEquals(JblEqWire.CUSTOM, row(s)!!.category)
    }
}
