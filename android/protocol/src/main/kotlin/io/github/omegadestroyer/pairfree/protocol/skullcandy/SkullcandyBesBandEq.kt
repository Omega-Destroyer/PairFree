package io.github.omegadestroyer.pairfree.protocol.skullcandy

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import kotlin.math.roundToInt

/**
 * The BES models' equaliser for the Sound tab (docs/skullcandy/PROTOCOL.md section 12.3): the presets the earbuds hold by the app's numbers and a custom curve over the bands the earbuds report, in whole dB
 * within the wire's range of minus 5 to plus 5. Unlike the Airoha models the earbuds say what they hold, so the screen opens on that.
 */
public class SkullcandyBesBandEq(private val talk: SkullcandyBesTalk) : BandEq {
    override val eqBandsHz: List<Int> = if (talk.hasEq && talk.curveKnown) SkullcandyEq.APP_HZ.takeIf { it.size == talk.eqBandsHz.size } ?: talk.eqBandsHz else emptyList()
    override val eqRangeDb: Int = talk.eqRangeDb
    override val eqPresetNames: List<String> = talk.eqPresets.map { it.first }

    /** The app's own bands and Q, as the screen's defaults. */
    private val bands: List<EqBand>? = SkullcandyEq.APP_HZ.takeIf { it.size == eqBandsHz.size }?.map { EqBand(it, SkullcandyEq.DEFAULT_Q, 0.0) }
    override val eqBaseBands: List<EqBand> = bands.orEmpty()
    override val eqWritesBands: Boolean = bands != null

    /** The write carries each band's frequency and its Q in one byte, which reaches 5.4. */
    override val eqTuning: EqTuning? = bands?.let { EqTuning(maxQ = 5.4) }

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? = talk.eqCurve(gains, tune)

    override fun eqPresetFrames(name: String): List<ByteArray>? = talk.eqPreset(name)

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = talk.eqCurve(gains.map { it.toDouble() })

    override val eqReport: BandEqReport?
        get() = talk.eqPresetName?.let { BandEqReport(it, null) } ?: talk.eqGains?.let { g -> BandEqReport(null, g.map { it.roundToInt() }, g, talk.eqBands) }
}
