package io.github.omegadestroyer.pairfree.protocol.jbl

/**
 * The voice assistant on JBL's Airoha models, as Airoha's SDK in JBL's app keeps it (`AirohaMmiMgr.setVaIndex` and `getVaIndex`, the stages `MmiStageSetVaIndex`,
 * `MmiStageGetVaIndex` and their relays; docs/jbl/PROTOCOL.md section 4.20): one byte in an NV key (`F2EA`), 0 Amazon Alexa, 1 Google Assistant, 2 Xiaowei, FF the phone's own,
 * written to the other earbud first and then to the earbud PairFree talks to, each followed by the reload of the key (`MmiStageReloadNv`, `MmiStageReloadNvRelay`). The read asks both
 * earbuds and counts only when they agree (`AB155xDeviceControl.notifyGetVaIndex`). The AB1562's adapter in JBL's app does not implement it, so it is not built for that chip.
 * JBL's adapter turns the byte into Harman's number (`AirohaHmSDK.convertToHarmanAiIndex`) and back (`convertToAirohaAiIndex`); [toNumber] and [toByte] do the same.
 */
internal class JblAirohaAssistant private constructor(private val earbuds: Boolean, val reads: Boolean) {
    /** One step: the command, built when its turn comes, and what to do with the answer. */
    private class Step(val relay: Boolean, val build: () -> RacePacket, val answer: (RacePacket) -> Boolean)

    private val steps = ArrayDeque<Step>()
    private var waiting: Step? = null
    private var pendingId = 0
    private var partner: ByteArray? = null

    /** Every command this flow has sent, which [JblSession.allowed] lets through although NV writes and relays are never sent otherwise. */
    val sent: MutableSet<RacePacket> = mutableSetOf()

    /** True once every step has been answered. */
    var done: Boolean = false
        private set

    /** True when a step failed; nothing more is sent. */
    var failed: Boolean = false
        private set

    // What the read found, by earbud: the byte (-1 for a key with no data).
    private var own: Int? = null
    private var other: Int? = null

    /** Harman's number of the assistant a read found, once [done]: null when a read failed or the two earbuds disagree. */
    val number: Int?
        get() {
            val a = own ?: return null
            if (earbuds && other != a) return null
            return toNumber(a)
        }

    /** The first command, or null when there is none. */
    fun start(): RacePacket? = advance()?.also { sent += it }

    /** Takes [p] if it answers the current step: true when taken, with the next command (if any) in [next]. */
    fun receive(p: RacePacket, next: (RacePacket) -> Unit): Boolean {
        val step = waiting ?: return false
        val answer = if (step.relay) {
            relayAnswer(p) ?: return false
        } else {
            if (p.type == JblRace.TYPE_COMMAND || p.type == JblRace.TYPE_COMMAND_NO_RESPONSE || p.id != pendingId) return false
            p
        }
        waiting = null
        if (!step.answer(answer)) {
            failed = true
            return true
        }
        advance()?.let {
            sent += it
            next(it)
        }
        return true
    }

    private fun advance(): RacePacket? {
        val step = steps.removeFirstOrNull() ?: run {
            done = true
            return null
        }
        val cmd = step.build()
        waiting = step
        if (!step.relay) {
            pendingId = cmd.id
            return cmd
        }
        val dst = partner ?: run {
            failed = true
            return null
        }
        pendingId = JblRace.RELAY
        return RacePacket(JblRace.RELAY, dst + cmd.bytes())
    }

    /** A relayed answer: an indication of 0D01 whose payload is the destination, then the other earbud's own frame. */
    private fun relayAnswer(p: RacePacket): RacePacket? {
        if (p.type != JblRace.TYPE_INDICATION || p.id != JblRace.RELAY || p.payload.size < 8) return null
        val raw = p.payload.copyOfRange(2, p.payload.size)
        val n = u16(raw, 2)
        if (raw.size < 4 + n || n < 2) return null
        return RacePacket(u16(raw, 4), raw.copyOfRange(6, 4 + n), raw[1].toInt() and 0xFF)
    }

    private fun findPartner() {
        steps += Step(false, { RacePacket(JblRace.RELAY_DST) }) { p ->
            val d = p.payload
            partner = (0 until d.size - 1 step 2).map { d.copyOfRange(it, it + 2) }.firstOrNull { (it[0].toInt() and 0xFF) == JblRace.PEQ_PARTNER_DST }
            partner != null
        }
    }

    private fun key() = byteArrayOf(JblRace.NV_ASSISTANT.toByte(), (JblRace.NV_ASSISTANT shr 8).toByte())

    private fun ok(p: RacePacket): Boolean = p.status == 0

    private fun plan(byte: Int) {
        if (earbuds) findPartner()
        for (relay in if (earbuds) listOf(true, false) else listOf(false)) {
            steps += Step(relay, { RacePacket(JblRace.NV_WRITE, key() + byteArrayOf(byte.toByte())) }, ::ok)
        }
        for (relay in if (earbuds) listOf(true, false) else listOf(false)) {
            steps += Step(relay, { RacePacket(JblRace.NV_RELOAD, key()) }, ::ok)
        }
    }

    private fun planRead() {
        if (earbuds) findPartner()
        steps += Step(false, { RacePacket.nvRead(JblRace.NV_ASSISTANT, JblRace.PEQ_READ_LENGTH) }) { p ->
            own = byteOf(p)
            true
        }
        if (earbuds) steps += Step(true, { RacePacket.nvRead(JblRace.NV_ASSISTANT, JblRace.PEQ_READ_LENGTH) }) { p ->
            other = byteOf(p)
            true
        }
    }

    /** The byte a key read answers with; -1 for a key with no data (`MmiStageGetVaIndex`: a length of 0). */
    private fun byteOf(p: RacePacket): Int = p.data.firstOrNull()?.toInt()?.and(0xFF) ?: NONE

    private fun u16(d: ByteArray, at: Int): Int = (d[at].toInt() and 0xFF) or ((d[at + 1].toInt() and 0xFF) shl 8)

    companion object {
        private const val NONE = 0xFF
        private const val ALEXA_INDEX = 0
        private const val GOOGLE_INDEX = 1
        private const val XIAOWEI_INDEX = 2

        /** The byte JBL's adapter writes for Harman's number (`AirohaHmSDK.convertToAirohaAiIndex`): Google 1, Alexa 0, Xiaowei 2, anything else FF. */
        fun toByte(number: Int): Int = when (number) {
            JblAssistant.GOOGLE -> GOOGLE_INDEX
            JblAssistant.ALEXA -> ALEXA_INDEX
            JblAssistant.AIROHA_XIAOWEI -> XIAOWEI_INDEX
            else -> NONE
        }

        /** Harman's number of the byte (`convertToHarmanAiIndex`): 0 Alexa, 1 Google, 2 Xiaowei, anything else the phone's own. */
        fun toNumber(byte: Int): Int = when (byte) {
            ALEXA_INDEX -> JblAssistant.ALEXA
            GOOGLE_INDEX -> JblAssistant.GOOGLE
            XIAOWEI_INDEX -> JblAssistant.AIROHA_XIAOWEI
            else -> JblAssistant.PHONE
        }

        /** The write of the assistant [number]; [earbuds] writes to both earbuds. */
        fun write(earbuds: Boolean, number: Int): JblAirohaAssistant = JblAirohaAssistant(earbuds, false).apply { plan(toByte(number)) }

        /** The read of the assistant on both earbuds. */
        fun read(earbuds: Boolean): JblAirohaAssistant = JblAirohaAssistant(earbuds, true).apply { planRead() }
    }
}
