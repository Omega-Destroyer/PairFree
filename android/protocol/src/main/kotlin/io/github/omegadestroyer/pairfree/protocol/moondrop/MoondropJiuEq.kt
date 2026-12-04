package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import kotlin.math.roundToInt

/** The five-band equalizer of a Moondrop USB product on the Jiu protocol ([MoondropJiuSession]): gains only, the frequencies and Qs stay as the product reports them. */
public class MoondropJiuEq internal constructor(private val session: MoondropJiuSession) : BandEq {
    override val eqBandsHz: List<Int> get() = session.bandFrequencies

    override val eqRangeDb: Int get() = RANGE_DB

    override val eqPresetNames: List<String> get() = emptyList()

    override fun eqPresetFrames(name: String): List<ByteArray>? = null

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = session.write(gains.map(Int::toDouble))

    override val eqReport: BandEqReport?
        get() = if (!session.complete) null else session.bandGains.let { g -> BandEqReport(null, g.map { it.roundToInt() }, g) }

    override val eqConfirmed: Boolean get() = false

    override val eqRestoresOnConnect: Boolean get() = false

    /** True once the product has answered all ten registers. */
    public val available: Boolean get() = session.complete

    private companion object {
        const val RANGE_DB = 12
    }
}
