package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The AH models' custom curve (docs/denon/PROTOCOL.md, Audio and storage): Denon Headphones' five bands, four peaks and a high shelf, on its -6 to +6 dB slider.
 * [bands] is what the earbuds hold, null when it could not be read; a write is a conversation of its own, so the "frames" here only say that one is staged.
 */
public class DenonAhEq internal constructor(
    private val bands: () -> List<JblEqBand>?,
    private val stage: (List<JblEqBand>) -> Boolean,
) : BandEq {
    override val eqBandsHz: List<Int> = base.map { it.hz.toInt() }
    override val eqRangeDb: Int = DenonWire.PRO_EQ_LIMIT
    override val eqGainStepDb: Double get() = 0.1
    override val eqPresetNames: List<String> = emptyList()
    override fun eqPresetFrames(name: String): List<ByteArray>? = null
    override val eqBaseBands: List<EqBand> = base.map { EqBand(it.hz.toInt(), it.q.toString().toDouble(), 0.0) }
    override val eqTuning: EqTuning = EqTuning(qStep = 0.001)
    override val eqWritesBands: Boolean get() = true

    /** The earbuds keep the curve themselves, so it is not sent again on connecting. */
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = false

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = write(gains.map { it.toDouble() }, null)
    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = write(gains, null)
    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? = write(gains, tune)

    private fun write(gains: List<Double>, tune: List<EqBandTune>?): List<ByteArray>? {
        if (gains.size != base.size || tune != null && tune.size != base.size) return null
        val limit = eqRangeDb.toDouble()
        val curve = base.mapIndexed { i, b ->
            val t = tune?.get(i)
            JblEqBand(b.type, t?.hz?.toFloat() ?: b.hz, ((gains[i].coerceIn(-limit, limit) * 10).roundToInt() / 10f), t?.q?.toFloat() ?: b.q)
        }
        return if (stage(curve)) listOf(RacePacket(JblRace.PEQ_SYNC_UI).bytes()) else null
    }

    override val eqReport: BandEqReport?
        get() {
            val held = bands()?.takeIf { it.size == base.size } ?: return null
            // The earbuds hold hundredths cut from floats, so a figure can read back a hundredth short (a Q of 1.8 as 1.79).
            val gains = held.map { (it.gainDb * 10).roundToInt() / 10.0 }
            val tune = held.mapIndexed { i, b ->
                val q = base[i].q.toString().toDouble()
                EqBandTune(b.hz.roundToInt(), if (abs(b.q - base[i].q) <= 0.011f) q else (b.q * 100).roundToInt() / 100.0)
            }
            return BandEqReport(null, gains.map { it.roundToInt() }, gains, tune)
        }

    internal companion object {
        val base: List<JblEqBand> = run {
            val hz = DenonWire.RACE_EQ_HZ.split(',')
            val q = DenonWire.RACE_EQ_Q.split(',')
            val types = DenonWire.RACE_EQ_TYPES.split(',')
            hz.indices.map { JblEqBand(types[it].toInt(), hz[it].toFloat(), 0f, q[it].toFloat()) }
        }
    }
}
