package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** A single fit measurement from the vendor's multi-step ear-tip wizard. */
internal class TechnicsFit(private val model: TechnicsProduct) {
    private data class Profile(val golden: Int, val open: Int, val crc: Int, val threshold: Int)
    private val profile = PROFILES[model.name]
    private var pending: RacePacket? = null
    private var sent = false
    private var measuring = false
    var result: FitResult? = null
        private set
    val supported: Boolean get() = profile != null
    val active: Boolean get() = pending != null

    fun start(): RacePacket? {
        val fit = profile ?: return null
        if (active) return null
        result = null
        measuring = false
        val words = if (model.generation == 4) {
            listOf(5, 5_000_000, fit.golden, fit.open, 8_500_000, 150_000, 0, 0)
        } else {
            listOf(8, 1, fit.golden, fit.open, 3, 150, 7, 15)
        }
        val parameters = words.flatMap { word -> List(4) { (word ushr (it * 8)).toByte() } }.toByteArray()
        return enqueue(RacePacket(START, parameters + techBytes(fit.crc, fit.crc ushr 8)))
    }

    fun allows(packet: RacePacket): Boolean = pending == packet

    fun sending(packet: RacePacket) {
        if (allows(packet)) sent = true
    }

    fun receive(packet: RacePacket): RacePacket? {
        val step = pending ?: return null
        if (!sent || !answers(step, packet)) return null
        if (step.id == MEASURE && packet.status == 0 && !measuring) {
            measuring = true
            return null
        }
        return when (step.id) {
            START -> enqueue(RacePacket.of(if (packet.status == 0) MEASURE else STOP))
            MEASURE -> {
                if (packet.status == 0 && packet.data.size == 2) {
                    result = FitResult(score(packet.data.u8(1)), score(packet.data.u8(0)))
                }
                enqueue(RacePacket.of(STOP))
            }
            else -> enqueue(null)
        }
    }

    fun timeout(packet: RacePacket): RacePacket? {
        if (!sent || !allows(packet)) return null
        return enqueue(if (packet.id == STOP) null else RacePacket.of(STOP))
    }

    private fun enqueue(packet: RacePacket?): RacePacket? {
        pending = packet
        sent = false
        return packet
    }

    private fun score(value: Int): FitResult.Fit = when {
        value !in 0..100 -> FitResult.Fit.UNKNOWN
        value >= (profile?.threshold ?: 100) -> FitResult.Fit.GOOD
        else -> FitResult.Fit.NOT_FIT
    }

    fun completes(sent: RacePacket, reply: RacePacket): Boolean =
        answers(sent, reply) && (sent.id != MEASURE || reply.status > 0 || pending?.id == STOP)

    companion object {
        const val START = 79
        const val STOP = 80
        const val MEASURE = 81
        private val PROFILES = mapOf(
            "EAH-AZ80" to Profile(146_800_640, 104_857_600, 32687, 85),
            "EAH-AZ60M2" to Profile(138_412_032, 104_857_600, 51636, 85),
            "EAH-AZ100" to Profile(40_000, 13_000, 15730, 70),
        )

        fun answers(sent: RacePacket, reply: RacePacket): Boolean =
            sent.id == reply.id && (reply.status > 0 || when (sent.id) {
                START -> reply.type == JblRace.TYPE_RESPONSE
                MEASURE -> reply.type == JblRace.TYPE_INDICATION && reply.data.size == 2
                else -> reply.type == JblRace.TYPE_INDICATION
            })
    }
}

/** The ANC wizard commits the chosen offset while ANC is at full strength, then restores outside sound. */
internal class TechnicsAdjustment {
    private enum class Step { SETUP, APPLY, RESTORE }
    private var step: Step? = null
    private var restore: RacePacket? = null
    private var level = 0
    private var sent = false
    var pending: RacePacket? = null
        private set
    val active: Boolean get() = pending != null

    fun start(outside: ByteArray, value: Int): RacePacket? {
        if (active || outside.size != 3 || value !in 20..40) return null
        level = value
        restore = RacePacket(11, outside.copyOf())
        return queue(Step.SETUP, RacePacket.of(11, 1, 100, outside.u8(2)))
    }

    fun sending(packet: RacePacket) {
        if (packet == pending) sent = true
    }

    fun receive(reply: RacePacket): List<RacePacket>? {
        if (!sent || reply.id != pending?.id || reply.type != JblRace.TYPE_RESPONSE) return null
        return advance(reply.status == 0)
    }

    fun timeout(packet: RacePacket): List<RacePacket>? =
        if (sent && packet == pending) advance(false) else null

    private fun advance(success: Boolean): List<RacePacket> = when {
        step == Step.SETUP && success -> listOf(queue(Step.APPLY, RacePacket.of(57, level, 1)))
        step != Step.RESTORE -> listOf(queue(Step.RESTORE, checkNotNull(restore)))
        else -> {
            pending = null
            step = null
            restore = null
            sent = false
            listOf(RacePacket.of(TechId.OUTSIDE), RacePacket.of(TechId.ANC_ADJUST))
        }
    }

    private fun queue(next: Step, packet: RacePacket): RacePacket {
        step = next
        pending = packet
        sent = false
        return packet
    }
}
