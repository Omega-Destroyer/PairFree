package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import kotlin.math.roundToInt

/** The five bands of one PerL Pro listening profile. Keep the device's filter definitions intact (docs/denon/PERL.md). */
internal class DenonProEq private constructor(
    private val original: ByteArray,
    override val eqBandsHz: List<Int>,
    val initial: Curve,
) : BandEq {
    /** Gains in tenths of a dB, as displayed by ProEqBandWidget. */
    data class Curve(val enabled: Boolean, val gains: List<Int>)

    var confirmed = initial
    override val eqReport: BandEqReport
        get() = BandEqReport(null, null, confirmed.gains.map { it / 10.0 })
    override val eqRangeDb: Int get() = DenonWire.PRO_EQ_LIMIT
    override val eqGainStepDb: Double get() = 0.1
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqPresetNames: List<String> get() = emptyList()
    override fun eqPresetFrames(name: String): List<ByteArray>? = null
    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqCustomFramesDb(gains.map(Int::toDouble), 0)

    // BandEq hands bytes to the driver. Accept only this editor's latest edit, once, never a caller-supplied packet.
    private var edit: ByteArray? = null

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? {
        if (preampDb != 0 || gains.size != eqBandsHz.size || gains.any { !it.isFinite() || it !in -limit..limit }) return null
        val tenths = ByteArray(gains.size) { (gains[it] * 10).roundToInt().toByte() }
        edit = tenths
        return listOf(tenths)
    }

    fun takeGains(frames: List<ByteArray>): List<Int>? {
        val bytes = frames.singleOrNull() ?: return null
        if (bytes !== edit) return null
        edit = null
        return bytes.map(Byte::toInt).takeIf { gains -> gains.all { it in -eqRangeDb * 10..eqRangeDb * 10 } }
    }

    /** Only the bypass word and band gains may differ from the authenticated read. */
    fun psKey(curve: Curve): ByteArray = original.copyOf().apply {
        putWord(0, if (curve.enabled) 0 else 1)
        for ((i, gain) in curve.gains.withIndex()) {
            if (gain != initial.gains[i]) putWord(6 + 4 * i, (gain * GAIN_SCALE / 10).roundToInt())
        }
    }

    companion object {
        private const val HEADER = 6
        private const val WORDS = 4 + 4 * DenonWire.PRO_EQ_BANDS
        const val SIZE = HEADER + WORDS * 4
        private const val GAIN_SCALE = 1048576.0 // signed Q12.20
        private val limit = DenonWire.PRO_EQ_LIMIT.toDouble()

        fun parse(data: ByteArray): DenonProEq? {
            if (data.size != SIZE || data.le16(0) != DenonWire.PRO_EQ_PSKEY ||
                data.le16(2) != 0 || data.le16(4) != WORDS) return null
            val bypass = data.word(0)
            if (bypass !in 0..1 || data.word(1) !in 0..2 || data.word(2) != DenonWire.PRO_EQ_BANDS) return null
            val hz = mutableListOf<Int>()
            val gains = mutableListOf<Int>()
            for (at in 4 until WORDS step 4) {
                val type = data.word(at)
                val frequency = (data.word(at + 1) / 4096.0).roundToInt() // Q20.12
                val gain = data.word(at + 2) / GAIN_SCALE
                if (type !in 0..13 || frequency !in 20..20000 || gain !in -limit..limit || data.word(at + 3) <= 0) return null
                // Denon labels its 8.5 kHz second-order high shelf as 10 kHz (ProEqBand.fcToDisplay).
                val label = if (type == 11 && frequency == 8500) 10000 else frequency
                if (label <= (hz.lastOrNull() ?: 0)) return null
                hz += label
                gains += (gain * 10).roundToInt()
            }
            return DenonProEq(data, hz, Curve(bypass == 0, gains))
        }

        // The PS key stores the high half first, each half little-endian.
        private fun ByteArray.le16(at: Int): Int = (this[at].toInt() and 255) or ((this[at + 1].toInt() and 255) shl 8)
        private fun ByteArray.word(index: Int): Int {
            val at = HEADER + 4 * index
            return (le16(at) shl 16) or le16(at + 2)
        }

        private fun ByteArray.putWord(index: Int, value: Int) {
            val at = HEADER + 4 * index
            this[at] = (value ushr 16).toByte()
            this[at + 1] = (value ushr 24).toByte()
            this[at + 2] = value.toByte()
            this[at + 3] = (value ushr 8).toByte()
        }
    }
}
