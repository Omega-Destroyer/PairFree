package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import kotlin.math.roundToInt

/**
 * The parametric equalizer of a Moondrop USB product on the SPV protocol ([MoondropSpvSession]): the bands as the product reports them, each with its frequency, Q and
 * filter kept, and only the gain changed. Each band goes out in the full native form (coefficients computed as the app's library does, [MoondropSpvIir]); the short
 * form belongs to the app's "ARIA3" product route, which no product of the catalogue has. Applied, then saved, as the app does.
 */
public class MoondropSpvEq internal constructor(private val session: MoondropSpvSession) : BandEq {
    override val eqBandsHz: List<Int> get() = session.eqBandList.map { it.hz }

    override val eqRangeDb: Int get() = RANGE_DB

    override val eqPresetNames: List<String> get() = emptyList()

    override fun eqPresetFrames(name: String): List<ByteArray>? = null

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = session.eqWrite(gains.map(Int::toDouble))

    override val eqReport: BandEqReport?
        get() = if (!session.eqComplete) null else session.eqBandList.map { it.gainDb }.let { g -> BandEqReport(null, g.map { it.roundToInt() }, g) }

    override val eqConfirmed: Boolean get() = false

    override val eqRestoresOnConnect: Boolean get() = false

    /** True once every band has been read. */
    public val available: Boolean get() = session.eqComplete

    private companion object {
        const val RANGE_DB = 12
    }
}
