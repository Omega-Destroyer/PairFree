package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** Dell's acknowledged save of one existing PEQ slot on the agent and, for EB525, its peer. */
internal class DellEqSave(
    private val path: JblAirohaEq.Path,
    slot: Int,
    private val paired: Boolean,
    bandsHz: List<Int>,
    val gains: List<Double>,
    coefficients: ByteArray,
) {
    private class Step(val command: RacePacket, val peer: Boolean, val verify: (RacePacket) -> Boolean)

    private val steps = ArrayDeque<Step>()
    private var working: Step? = null
    private var destination: ByteArray? = null
    private var inFlight = false
    var complete = false
        private set
    var failed = false
        private set
    val pending: RacePacket?
        get() {
            val step = working ?: return null
            if (!step.peer) return step.command
            val dst = destination ?: return null
            return RacePacket(JblRace.RELAY, dst + step.command.bytes())
        }

    init {
        val uiKey = JblRace.PEQ_UI_DATA + slot
        val extKey = JblRace.PEQ_UI_EXT + slot
        val ui = byteArrayOf(1, 0, 0, 0, 0) + List(10) { i ->
            val hz = bandsHz.getOrElse(i) { 0 }
            val gain = gains.getOrElse(i) { 0.0 }
            byteArrayOf((if (hz != 0) 1 else 0), 2) + i32(hz * 100) +
                i32((gain.toFloat() * 100f).toInt()) + i32(hz * 100) + i32(if (hz != 0) 100 else 0)
        }.reduce(ByteArray::plus)
        val select = RacePacket.of(JblRace.MMI_SET, 0, 0, path.group)

        verifyGroup()
        verifyNv(path.key, path.bytes)
        verifyNv(path.subsetKey, path.subset)
        fun compatibleMetadata(ext: ByteArray): Boolean =
            ext.size == 18 && ext.copyOfRange(0, 4).contentEquals(i32(101 + slot)) &&
                ext.copyOfRange(8, 12).contentEquals(i32(6)) && ext.u16(12) == 5 &&
                ext.copyOfRange(14, 18).contentEquals(i32(0))

        readNv(extKey, expects = ::compatibleMetadata)
        if (paired) {
            add(RacePacket.of(JblRace.RELAY_DST)) { reply ->
                val bytes = reply.payload
                destination = bytes.asList().chunked(2).singleOrNull {
                    it.size == 2 && it[0].toInt() == JblRace.PEQ_PARTNER_DST
                }?.toByteArray()?.takeIf { bytes.size % 2 == 0 }
                destination != null
            }
            verifyNv(path.key, path.bytes, peer = true)
            verifyNv(path.subsetKey, path.subset, peer = true)
            readNv(extKey, peer = true, expects = ::compatibleMetadata)
        }
        saveNv(uiKey, ui)
        // The preview has the same band count and rate set as the already saved metadata.
        saveNv(path.coefficientKey, coefficients)
        saveNv(path.subsetKey, path.subset)
        if (paired) reserve(path.bytes.size, peer = true)
        reserve(path.bytes.size)
        val saveStatus = RacePacket.of(JblRace.PEQ_SAVE_STATUS, 0, path.coefficientKey and 255, path.coefficientKey shr 8)
        if (paired) add(saveStatus, peer = true) { it.status == 0 }
        add(saveStatus) { it.status == 0 }
        verifyNv(path.key, path.bytes)
        verifyNv(path.subsetKey, path.subset)
        verifyNv(uiKey, ui)
        verifyNv(path.coefficientKey, coefficients)
        if (paired) {
            verifyNv(path.key, path.bytes, peer = true)
            verifyNv(path.subsetKey, path.subset, peer = true)
            verifyNv(uiKey, ui, peer = true)
            verifyNv(path.coefficientKey, coefficients, peer = true)
        }
        add(select) { it.status == 0 }
        verifyGroup()
        working = steps.removeFirst()
    }

    fun sent(packet: RacePacket) {
        if (pending == packet) inFlight = true
    }

    fun receive(reply: RacePacket): Boolean {
        val current = working ?: return false
        if (!inFlight) return false
        val answer = if (current.peer) unwrap(reply, destination ?: return false) ?: return false else reply
        if (!matches(current.command, answer)) return false
        inFlight = false
        failed = !current.verify(answer)
        working = if (failed) null else steps.removeFirstOrNull()
        complete = !failed && working == null
        return true
    }

    fun timeout(packet: RacePacket): Boolean {
        if (!inFlight || packet != pending) return false
        failed = true
        working = null
        inFlight = false
        return true
    }

    private fun add(command: RacePacket, peer: Boolean = false, verify: (RacePacket) -> Boolean) {
        steps += Step(command, peer, verify)
    }

    private fun verifyGroup() {
        add(DellEq.GROUP_READ) { it.status == 0 && it.data.u8(0) == path.group }
    }

    private fun readNv(key: Int, peer: Boolean = false, expects: (ByteArray) -> Boolean) {
        add(RacePacket.nvRead(key, JblRace.PEQ_READ_LENGTH), peer) {
            it.payload.u16(0) == it.payload.size - 2 && expects(it.data)
        }
    }

    private fun verifyNv(key: Int, data: ByteArray, peer: Boolean = false) = readNv(key, peer) { it.contentEquals(data) }

    private fun reserve(length: Int, peer: Boolean = false) {
        add(RacePacket.of(NV_RESERVE, length and 255, length shr 8), peer) { it.status > 0 }
    }

    private fun saveNv(key: Int, data: ByteArray) {
        val command = RacePacket(JblRace.NV_WRITE, byteArrayOf(key.toByte(), (key shr 8).toByte()) + data)
        if (paired) {
            reserve(data.size, peer = true)
            add(command, peer = true) { it.status == 0 }
        }
        reserve(data.size)
        add(command) { it.status == 0 }
    }

    companion object {
        const val NV_RESERVE = 0x0a03
        private val MMI = setOf(JblRace.MMI_GET, JblRace.MMI_SET)
        private fun i32(value: Int) = ByteArray(4) { (value shr (it * 8)).toByte() }

        private fun matches(command: RacePacket, reply: RacePacket): Boolean =
            command.id == reply.id && reply.type == JblRace.TYPE_RESPONSE &&
                (command.id !in MMI || command.module == reply.module)

        private fun nested(payload: ByteArray): RacePacket? {
            if (payload.size < 8 || payload.u8(2) != JblRace.START || payload.u16(4) != payload.size - 6) return null
            return RacePacket(payload.u16(6), payload.copyOfRange(8, payload.size), payload.u8(3))
        }

        private fun unwrap(reply: RacePacket, destination: ByteArray): RacePacket? =
            if (reply.id == JblRace.RELAY && reply.type == JblRace.TYPE_INDICATION &&
                reply.payload.size >= 8 && reply.payload.copyOf(2).contentEquals(destination)) nested(reply.payload) else null

        fun matchesRelay(sent: RacePacket, reply: RacePacket): Boolean {
            val command = nested(sent.payload) ?: return false
            val answer = unwrap(reply, sent.payload.copyOf(2)) ?: return false
            return matches(command, answer)
        }
    }
}
