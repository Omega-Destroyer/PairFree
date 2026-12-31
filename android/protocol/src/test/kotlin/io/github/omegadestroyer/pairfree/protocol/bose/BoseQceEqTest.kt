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
    private fun BoseQceEq.row() = groups.single().settings.single() as Setting.Choice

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
        assertTrue(takeOutbox().isEmpty())
    }

    private fun open(group: Int, writes: Boolean = true): BoseQceEq = BoseQceEq(writes).apply {
        step(start().single(), read(0xe401), nv(path))
        step(takeOutbox().single(), read(0xe402), nv(subset))
        confirm(group)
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
    fun customUnknownAndReadOnlySessionsNeverSendASelection() {
        for (t in listOf(open(6), open(0), open(7), open(1, writes = false))) {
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
        assertEquals(SettingTab.SOUND, t.groups.single().tab)
        assertEquals(Setting.Choice(BoseQceEq.PRESET, "flat", options), t.row())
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
        assertNull(t.change(choice("custom")))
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
