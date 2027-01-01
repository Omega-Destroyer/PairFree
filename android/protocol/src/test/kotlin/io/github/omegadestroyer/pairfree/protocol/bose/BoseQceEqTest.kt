package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoseQceEqTest {
    private val path = byteArrayOf(1, 0, 0, 0, 2, 0xe4.toByte())
    private val subset = listOf(0x10, 0x11, 0x12, 0x13, 0x14, 0x2c).fold(byteArrayOf(6, 0)) { acc, key ->
        acc + byteArrayOf(1, 0, 0, 0, key.toByte(), 0xe4.toByte())
    }
    private val options = listOf("flat", "bass_boost", "bass_reducer", "treble_boost", "treble_reducer")

    private fun response(id: Int, payload: ByteArray) = RacePacket(id, payload, JblRace.TYPE_RESPONSE).bytes()
    private fun nv(data: ByteArray) = response(JblRace.NV_READ, byteArrayOf(data.size.toByte(), (data.size shr 8).toByte()) + data)
    private fun read(key: Int) = RacePacket.nvRead(key, JblRace.PEQ_READ_LENGTH)
    private fun select(group: Int) = RacePacket.of(JblRace.MMI_SET, 0, 0, group)
    private fun choice(option: String) = SettingChange.Choice(BoseQceEq.PRESET, option)
    private fun BoseQceEq.row() = groups.first().settings.single() as Setting.Choice
    private fun config(value: Int, status: Int = 0) = response(JblRace.CONFIG_GET, byteArrayOf(status.toByte(), 0x10, 0, value.toByte()))
    private fun le(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    /** Ten bands' worth of UI data with six in use, and the extra data with a -2 dB master gain. */
    private val uiData = listOf(100, 250, 630, 1600, 4000, 10000).fold(byteArrayOf(0, 0, 0, 0, 0)) { acc, hz ->
        acc + byteArrayOf(1, 2) + le(hz * 100) + le(100) + le(hz * 100) + le(100)
    } + ByteArray(4 * 18)
    private val uiExt = le(101) + le(106) + le(44100) + byteArrayOf(6, 0) + le(-200)

    private fun BoseQceEq.extras(multipoint: Int = 1, data: ByteArray = uiData) {
        step(takeOutbox().single(), RacePacket.configGet(16), config(multipoint))
        step(takeOutbox().single(), read(JblRace.PEQ_UI_DATA), nv(data))
        step(takeOutbox().single(), read(JblRace.PEQ_UI_EXT), nv(uiExt))
        assertTrue(takeOutbox().isEmpty())
    }

    private fun BoseQceEq.step(frame: RacePacket, expected: RacePacket, reply: ByteArray) {
        assertEquals(expected, frame)
        assertTrue(allowed(frame))
        assertArrayEquals(expected.bytes(), bytes(frame))
        assertFalse(allowed(frame))
        assertTrue(feed(reply.copyOfRange(0, 3)).answers.isEmpty())
        val result = feed(reply.copyOfRange(3, reply.size))
        assertTrue(answers(frame, result.answers.single()))
    }

    private fun BoseQceEq.confirm(group: Int) {
        step(takeOutbox().single(), RacePacket.mmiGet(0), response(JblRace.MMI_GET, byteArrayOf(0, 0, 0, group.toByte())))
    }

    private fun open(group: Int, writes: Boolean = true): BoseQceEq = BoseQceEq(writes).apply {
        step(start().single(), read(0xe401), nv(path))
        step(takeOutbox().single(), read(0xe402), nv(subset))
        confirm(group)
        if (group in 1..6) extras()
    }

    @Test
    fun untrustedPathsAndLateRepliesCannotGenerateFurtherReads() {
        val t = BoseQceEq(true)
        val first = t.start().single()
        assertFalse(t.allowed(read(0xe402)))
        assertFalse(t.allowed(RacePacket(JblRace.NV_WRITE)))
        t.bytes(first)
        assertTrue(t.feed(response(JblRace.MMI_GET, byteArrayOf(0, 0, 0, 1))).answers.isEmpty())
        assertTrue(t.takeOutbox().isEmpty())
        t.feed(nv(path.copyOf().also { it[5] = 1 }))
        assertTrue(t.takeOutbox().isEmpty())
        assertTrue(t.feed(nv(path)).answers.isEmpty())
        assertFalse(t.canWrite)
        val silent = BoseQceEq(true)
        val request = silent.start().single()
        silent.bytes(request)
        assertTrue(silent.unanswered(request))
        assertTrue(silent.feed(nv(path)).answers.isEmpty())
        assertTrue(silent.takeOutbox().isEmpty())
    }

    @Test
    fun missingExtraOrTruncatedGroupsAreRejected() {
        for (table in listOf(
            subset.copyOf().also { it[0] = 5 },
            subset.copyOf().also { it[0] = 7 },
            subset.copyOf().also { it[6] = 0x2c },
            subset.copyOf().also { it[it.size - 6] = 2 },
        )) {
            val t = BoseQceEq(true)
            t.step(t.start().single(), read(0xe401), nv(path))
            t.step(t.takeOutbox().single(), read(0xe402), nv(table))
            assertTrue(t.takeOutbox().isEmpty())
            assertFalse(t.canWrite)
        }
    }

    @Test
    fun unknownGroupsAndReadOnlySessionsNeverSendASelection() {
        for (t in listOf(open(0), open(7), open(1, writes = false))) {
            assertTrue(t.groups.isEmpty())
            assertFalse(t.canWrite)
            assertNull(t.change(choice("bass_boost")))
            assertFalse(t.allowed(select(2)))
            assertTrue(t.takeOutbox().isEmpty())
        }
    }

    @Test
    fun eachFactoryPresetIsConfirmedByReadbackAndFlatCanBeRestored() {
        val t = open(1)
        assertEquals(SettingTab.SOUND, t.groups.first().tab)
        assertEquals(Setting.Choice(BoseQceEq.PRESET, "flat", options + "custom"), t.row())
        for (target in listOf(2, 3, 4, 5, 1)) {
            val before = t.row()
            val frame = t.change(choice(options[target - 1]))!!.single()
            assertFalse(t.allowed(select(6)))
            assertFalse(t.allowed(RacePacket(JblRace.NV_WRITE, frame.payload)))
            assertFalse(t.allowed(RacePacket(JblRace.PEQ_REALTIME, frame.payload)))
            t.step(frame, select(target), response(JblRace.MMI_SET, byteArrayOf(0, 0, 0)))
            assertEquals(before, t.row())
            assertNull(t.change(choice("bass_boost")))
            t.confirm(target)
            assertEquals(options[target - 1], t.row().value)
            assertFalse(t.allowed(frame))
        }
    }

    @Test
    fun wrongModuleUnknownChoiceAndRejectedCommandsCannotAlterDisplayedValue() {
        val t = open(1)
        assertNull(t.change(choice("flat")))
        assertNull(t.change(SettingChange.Choice("other", "bass_boost")))
        val frame = t.change(choice("bass_boost"))!!.single()
        frame.payload[2] = 6
        assertFalse(t.allowed(frame))
        frame.payload[2] = 2
        t.bytes(frame)
        assertTrue(t.feed(response(JblRace.MMI_SET, byteArrayOf(1, 0, 0))).answers.isEmpty())
        assertTrue(t.takeOutbox().isEmpty())
        t.feed(response(JblRace.MMI_SET, byteArrayOf(0, 0, 1)))
        t.confirm(1)
        assertEquals("flat", t.row().value)
    }

    @Test
    fun multipointIsSetThroughTheCommonConfigAndReadBack() {
        val t = open(1)
        val toggle = Setting.Toggle(BoseQceEq.MULTIPOINT, true)
        assertEquals(toggle, t.groups[1].settings.single())
        assertNull(t.change(SettingChange.Toggle(BoseQceEq.MULTIPOINT, true)))
        val write = t.change(SettingChange.Toggle(BoseQceEq.MULTIPOINT, false))!!.single()
        t.step(write, RacePacket.configSet(16, 0), response(JblRace.CONFIG_SET, byteArrayOf(0, 0x10, 0)))
        assertEquals(toggle, t.groups[1].settings.single())
        t.step(t.takeOutbox().single(), RacePacket.configGet(16), config(0))
        assertEquals(Setting.Toggle(BoseQceEq.MULTIPOINT, false), t.groups[1].settings.single())
        assertTrue(t.takeOutbox().isEmpty())
    }

    @Test
    fun aRefusedMultipointReadOrAnUnusableCurveHidesOnlyItself() {
        val t = BoseQceEq(true)
        t.step(t.start().single(), read(0xe401), nv(path))
        t.step(t.takeOutbox().single(), read(0xe402), nv(subset))
        t.confirm(1)
        t.step(t.takeOutbox().single(), RacePacket.configGet(16), config(1, status = 1))
        // A shelf band (type 0) is one PairFree cannot compute, so the whole curve is left alone.
        t.step(t.takeOutbox().single(), read(JblRace.PEQ_UI_DATA), nv(uiData.copyOf().also { it[6] = 0 }))
        t.step(t.takeOutbox().single(), read(JblRace.PEQ_UI_EXT), nv(uiExt))
        assertEquals(1, t.groups.size)
        assertEquals(options, t.row().options)
        assertTrue(t.bandsHz.isEmpty())
        assertFalse(t.stageCustom(List(6) { 0.0 }))
    }

    /** Answers one message of a curve write as the earbuds would. */
    private fun answer(p: RacePacket): ByteArray = when (p.id) {
        JblRace.NV_READ -> nv(if (p.payload[0] == 1.toByte()) path else subset)
        JblRace.RELAY_DST -> response(JblRace.RELAY_DST, byteArrayOf(JblRace.PEQ_PARTNER_DST.toByte(), 3))
        JblRace.RELAY -> {
            val inner = response((p.payload[6].toInt() and 255) or ((p.payload[7].toInt() and 255) shl 8), byteArrayOf(0))
            RacePacket(JblRace.RELAY, p.payload.copyOfRange(0, 2) + inner, JblRace.TYPE_INDICATION).bytes()
        }
        JblRace.MMI_SET -> response(JblRace.MMI_SET, byteArrayOf(0, 0, 0))
        JblRace.MMI_GET -> response(JblRace.MMI_GET, byteArrayOf(0, 0, 0, 6))
        else -> response(p.id, byteArrayOf(0))
    }

    @Test
    fun aCustomCurveWritesOnlyTheEqualizersKeysAndKeepsTheBands() {
        val t = open(1)
        assertEquals(listOf(100, 250, 630, 1600, 4000, 10000), t.bandsHz)
        assertEquals(List(6) { 1.0 }, t.gainsDb)
        assertFalse(t.stageCustom(listOf(0.0)))
        assertTrue(t.stageCustom(listOf(9.0, 2.0, 0.0, -2.0, -9.0, 3.0)))
        val queue = ArrayDeque(t.takeWrite())
        val sent = mutableListOf<RacePacket>()
        while (queue.isNotEmpty()) {
            val p = queue.removeFirst()
            // The session's own reads after the write are answered below.
            if (t.diagnostic.startsWith("step=write")) sent += p else break
            assertTrue(t.allowed(p), p.toString())
            t.bytes(p)
            if (p.id != JblRace.PEQ_SYNC_UI) t.feed(answer(p))
            queue.addAll(t.takeOutbox())
        }
        val written = sent.mapNotNull { p ->
            val inner = when (p.id) {
                JblRace.NV_WRITE -> p.payload
                JblRace.RELAY -> p.payload.copyOfRange(8, p.payload.size).takeIf { (p.payload[6].toInt() and 255) == 1 && p.payload[7].toInt() == 0x0a }
                else -> null
            } ?: return@mapNotNull null
            (inner[0].toInt() and 255) or ((inner[1].toInt() and 255) shl 8)
        }.toSet()
        assertEquals(setOf(JblRace.PEQ_UI_DATA, JblRace.PEQ_UI_EXT, JblRace.PEQ_UI_PEAK, 0xe42c, 0xe402), written)
        // The extra data carries the custom category, Bose's payload id, the 44100 Hz field and the master gain as read.
        val ext = sent.first { it.id == JblRace.NV_WRITE && it.payload[0] == 0x10.toByte() }.payload
        assertArrayEquals(byteArrayOf(0x10, 0xef.toByte()) + uiExt, ext)
        assertEquals(listOf(6.0, 2.0, 0.0, -2.0, -6.0, 3.0), t.gainsDb)
        assertEquals(RacePacket.mmiGet(0), sent.last { it.id == JblRace.MMI_GET })
    }

    @Test
    fun theSecondModelReadsAuracastAndKeepsTheChannelForOneThingAtATime() {
        val t = BoseQceEq(true, BoseQceModel.STROMAE)
        t.step(t.start().single(), read(0xe401), nv(path))
        t.step(t.takeOutbox().single(), read(0xe402), nv(subset))
        t.confirm(1)
        t.step(t.takeOutbox().single(), RacePacket.configGet(16), config(1))
        t.step(t.takeOutbox().single(), RacePacket(0x2208), response(0x2208, byteArrayOf(0, 0)))
        t.step(t.takeOutbox().single(), read(JblRace.PEQ_UI_DATA), nv(uiData))
        t.step(t.takeOutbox().single(), read(JblRace.PEQ_UI_EXT), nv(uiExt))
        assertEquals("bose_qce_broadcast_group", t.groups.last().key)
        val scan = t.change(SettingChange.Press("bose_qce_bc_scan"))!!.single()
        // Nothing else goes out until the scan is answered, and the curve follows it.
        assertNull(t.change(choice("bass_boost")))
        assertTrue(t.stageCustom(List(6) { 0.0 }))
        assertTrue(t.takeWrite().isEmpty())
        assertTrue(t.allowed(scan))
        t.bytes(scan)
        assertFalse(t.allowed(scan))
        t.feed(response(scan.id, byteArrayOf(0)))
        assertTrue(t.diagnostic.startsWith("step=write"))
        assertTrue(t.takeOutbox().isNotEmpty())
    }

    @Test
    fun theFirstModelNeverAsksForAuracast() {
        val t = open(1)
        assertNull(t.change(SettingChange.Press("bose_qce_bc_scan")))
        assertFalse(t.allowed(RacePacket(0x2208)))
    }

    @Test
    fun lostAckOnlyReadsBackAndMissingConfirmationDisablesFurtherChanges() {
        val t = open(1)
        val frame = t.change(choice("bass_boost"))!!.single()
        t.bytes(frame)
        assertTrue(t.unanswered(frame))
        val readback = t.takeOutbox().single()
        assertEquals(RacePacket.mmiGet(0), readback)
        assertFalse(t.allowed(frame))
        t.bytes(readback)
        assertTrue(t.unanswered(readback))
        assertFalse(t.canWrite)
        assertTrue(t.groups.isEmpty())
        assertTrue(t.takeOutbox().isEmpty())
    }
}
