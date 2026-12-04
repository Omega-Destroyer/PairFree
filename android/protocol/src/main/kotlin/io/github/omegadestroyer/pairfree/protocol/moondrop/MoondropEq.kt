package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import kotlin.math.roundToInt

/**
 * The equalizer of a Moondrop product that lists GAIA feature 5 and answers that its EQ is present (docs/moondrop/PROTOCOL.md section 4). The bands are the ones
 * the earbuds report, with their frequencies, Qs and filter bytes kept exactly as reported; the custom curve changes only each band's gain, so no filter number
 * is guessed. The presets are the ids the earbuds list. What a model's own app does beyond this (the Airoha products' coefficient upload, the 9ECA points of the
 * source route) is separate; nothing here has been tried on earbuds, so the screen says so ([eqConfirmed]).
 */
public class MoondropEq internal constructor(private val session: MoondropSession) : BandEq {
    override val eqBandsHz: List<Int> get() = session.eqBands.map { it.freq }

    override val eqRangeDb: Int get() = RANGE_DB

    override val eqPresetNames: List<String> get() = session.eqPresetIds.map(::presetName)

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val id = session.eqPresetIds.firstOrNull { presetName(it) == name } ?: return null
        return session.eqSelect(id)
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = session.eqWrite(gains.map(Int::toDouble))

    override val eqReport: BandEqReport?
        get() {
            if (session.eqBands.isEmpty()) return null
            val gains = session.eqBands.map { it.gain / GAIN_SCALE }
            return BandEqReport(session.eqSelected?.let(::presetName), gains.map { it.roundToInt() }, gains)
        }

    override val eqConfirmed: Boolean get() = false

    override val eqRestoresOnConnect: Boolean get() = false

    /** True once the earbuds said their equalizer is there and gave at least one band. */
    public val available: Boolean get() = session.eqPresent == true && session.eqBands.isNotEmpty()

    private fun presetName(id: Int): String = "Preset $id"

    private companion object {
        const val RANGE_DB = 12
        const val GAIN_SCALE = 60.0
    }
}
