package io.github.omegadestroyer.pairfree.protocol.airoha

import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** Runs an acknowledged NV transaction on the agent and, when requested, its relay peer. */
internal open class AirohaNvJob(private val paired: Boolean) {
    private class Step(val command: () -> RacePacket, val peer: Boolean, val verify: (RacePacket) -> Boolean)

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
            if (!step.peer) return step.command()
            val dst = destination ?: return null
            return RacePacket(JblRace.RELAY, dst + step.command().bytes())
        }

    /** Called once the steps are listed. */
    protected fun begin() {
        working = steps.removeFirst()
    }

    fun sent(packet: RacePacket) {
        if (pending == packet) inFlight = true
    }

    fun receive(reply: RacePacket): Boolean {
        val current = working ?: return false
        if (!inFlight) return false
        val answer = if (current.peer) unwrap(reply, destination ?: return false) ?: return false else reply
        if (!matches(current.command(), answer)) return false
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

    protected fun add(command: RacePacket, peer: Boolean = false, verify: (RacePacket) -> Boolean) {
        steps += Step({ command }, peer, verify)
    }

    /** Asks which address the peer's messages are relayed to. */
    protected fun findPeer() {
        add(RacePacket.of(JblRace.RELAY_DST)) { reply ->
            val bytes = reply.payload
            destination = bytes.asList().chunked(2).singleOrNull {
                it.size == 2 && it[0].toInt() == JblRace.PEQ_PARTNER_DST
            }?.toByteArray()?.takeIf { bytes.size % 2 == 0 }
            destination != null
        }
    }

    protected fun readNv(key: Int, peer: Boolean = false, expects: (ByteArray) -> Boolean) {
        add(RacePacket.nvRead(key, JblRace.PEQ_READ_LENGTH), peer) {
            it.payload.u16(0) == it.payload.size - 2 && expects(it.data)
        }
    }

    protected fun verifyNv(key: Int, data: ByteArray, peer: Boolean = false) = readNv(key, peer) { it.contentEquals(data) }

    protected fun reserve(length: Int, peer: Boolean = false) {
        add(RacePacket.of(NV_RESERVE, length and 255, length shr 8), peer) { it.status > 0 }
    }

    protected fun writeNv(key: Int, data: ByteArray, peer: Boolean = false) {
        reserve(data.size, peer)
        val header = byteArrayOf(key.toByte(), (key shr 8).toByte())
        add(RacePacket(JblRace.NV_WRITE, header + data), peer) { it.status == 0 }
    }

    /** Reserves room and writes [size] bytes of [data] to [key], on the peer first as the SDK does; [data] may depend on an earlier step's reply. */
    protected fun saveNv(key: Int, size: Int, peerReserveSize: Int = size, data: () -> ByteArray) {
        val command = { RacePacket(JblRace.NV_WRITE, byteArrayOf(key.toByte(), (key shr 8).toByte()) + data()) }
        if (paired) {
            reserve(peerReserveSize, peer = true)
            steps += Step(command, true) { it.status == 0 }
        }
        reserve(size)
        steps += Step(command, false) { it.status == 0 }
    }

    companion object {
        const val NV_RESERVE = 0x0a03
        private val MMI = setOf(JblRace.MMI_GET, JblRace.MMI_SET)
        private fun ByteArray.u8(offset: Int): Int = getOrNull(offset)?.toInt()?.and(255) ?: -1
        private fun ByteArray.u16(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)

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
