package io.github.omegadestroyer.pairfree.protocol.bose

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import kotlin.math.roundToInt

/**
 * The custom curve for the Sound tab. The bands are those the earbuds' custom slot holds and only their gains change, as
 * in Bose's app, within its -6 to +6 dB. The presets stay in their own row. A write is a conversation of its own
 * ([BoseQceEq.takeWrite]), so the "frames" here only say that one is staged.
 */
public class BoseQceBandEq(private val eq: BoseQceEq) : BandEq {
    override val eqBandsHz: List<Int> = eq.bandsHz
    override val eqRangeDb: Int = BoseQceWire.EQ_GAIN_RANGE
    override val eqPresetNames: List<String> = emptyList()
    override fun eqPresetFrames(name: String): List<ByteArray>? = null

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = stage(gains.map { it.toDouble() })

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = stage(gains)

    private fun stage(gains: List<Double>): List<ByteArray>? =
        if (eq.stageCustom(gains)) listOf(RacePacket(JblRace.PEQ_SYNC_UI).bytes()) else null

    /** The earbuds keep the curve themselves, so it is not sent again on connecting. */
    override val eqRestoresOnConnect: Boolean = false

    override val eqReport: BandEqReport?
        get() = eq.gainsDb.takeIf { it.isNotEmpty() && it.size == eqBandsHz.size }?.let { g -> BandEqReport(null, g.map { it.roundToInt() }, g) }
}
