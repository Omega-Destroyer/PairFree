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
    /** The scores of the last measurement, left and right, for comparing ear tips (the app's wizard compares them to recommend a size). */
    var scores: Pair<Int, Int>? = null
        private set
    val supported: Boolean get() = profile != null
    val active: Boolean get() = pending != null

    fun start(): RacePacket? {
        val fit = profile ?: return null
        if (active) return null
        result = null
        scores = null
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
                    val left = packet.data.u8(1)
                    val right = packet.data.u8(0)
                    if (left in 0..100 && right in 0..100) scores = left to right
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
        const val START = TechnicsCommand.START_WEARING_TEST
        const val STOP = TechnicsCommand.STOP_WEARING_TEST
        const val MEASURE = TechnicsCommand.MEASURE_WEARING_TEST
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

/**
 * The ANC optimization screen: the offset is applied with noise cancelling at full strength, then the outside sound is put back. Where adaptive noise
 * cancelling is on, the app turns it off while it applies the offset and on again after.
 */
internal class TechnicsAdjustment {
    private class Step(val packet: RacePacket, val needed: Boolean)

    private val steps = ArrayDeque<Step>()
    private var cleanup = emptyList<Step>()
    private var sent = false
    var pending: RacePacket? = null
        private set
    val active: Boolean get() = pending != null

    fun start(outside: ByteArray, value: Int, adaptive: Boolean = false): RacePacket? {
        if (active || outside.size != 3 || value !in 20..40) return null
        steps.clear()
        if (adaptive) steps += Step(RacePacket.of(TechnicsCommand.SET_ADAPTIVE_ANC, 0), needed = true)
        steps += Step(RacePacket.of(TechnicsCommand.SET_OUTSIDE_CTRL, 1, 100, outside.u8(2)), needed = true)
        steps += Step(RacePacket.of(TechnicsCommand.SET_NOISE_CANCELING_ADJUST, value, 1), needed = true)
        cleanup = listOfNotNull(
            Step(RacePacket(TechnicsCommand.SET_OUTSIDE_CTRL, outside.copyOf()), needed = false),
            Step(RacePacket.of(TechnicsCommand.SET_ADAPTIVE_ANC, 1), needed = false).takeIf { adaptive },
        )
        steps += cleanup
        return next()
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

    /** A failed step skips the rest of the change and goes on to putting things back. */
    private fun advance(success: Boolean): List<RacePacket> {
        val current = steps.removeFirstOrNull()
        if (!success && current?.needed == true) steps.removeAll { it.needed }
        val following = next()
        if (following != null) return listOf(following)
        return listOfNotNull(RacePacket.of(TechnicsCommand.GET_OUTSIDE_CTRL), RacePacket.of(TechnicsCommand.GET_NOISE_CANCELING_ADJUST), RacePacket.of(TechnicsCommand.GET_ADAPTIVE_ANC).takeIf { cleanup.size > 1 })
    }

    private fun next(): RacePacket? {
        sent = false
        pending = steps.firstOrNull()?.packet
        return pending
    }
}
