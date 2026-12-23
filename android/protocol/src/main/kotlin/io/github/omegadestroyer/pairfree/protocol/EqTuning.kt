package io.github.omegadestroyer.pairfree.protocol

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What a user may change of each band besides its gain, for earbuds whose equalizer write carries every band's frequency and Q (docs/DESIGN.md, Sound).
 * No vendor publishes what the earbuds' filters can take, so the limits are those of hearing for the frequency, and for Q those the brand's write can hold
 * and its own tables or Nothing X, which offers Q, use.
 */
public data class EqTuning(
    val minHz: Int = 20,
    val maxHz: Int = 20_000,
    val minQ: Double = 0.1,
    val maxQ: Double = 10.0,
    val qStep: Double = 0.1,
    /** True where the write carries a Q the earbuds report but the vendor app lets nobody change (TOZO's senior curve): the frequency is tuned, the Q is kept and not shown. */
    val qFixed: Boolean = false,
) {
    /** [q] on this equalizer's grid and within its limits. */
    public fun snapQ(q: Double): Double {
        val steps = floor(q / qStep + 0.5)
        // Divided by the steps in one, so 7 steps of 0.1 is 0.7 and not 0.7000000000000001.
        val snapped = if (qStep < 1) steps / floor(1 / qStep + 0.5) else steps * qStep
        return snapped.coerceIn(minQ, maxQ)
    }

    /*
     * A Q slider's positions are spaced by ratio, as Q's effect is: half the travel is not eaten by the high values where little changes.
     */

    /** The Q at [position] of a slider of [SLIDER_STEPS]. */
    public fun qAt(position: Int): Double = snapQ(minQ * (maxQ / minQ).pow(position.toDouble() / SLIDER_STEPS))

    /** Where [q] sits on that slider. */
    public fun sliderAt(q: Double): Int = floor(ln(q.coerceIn(minQ, maxQ) / minQ) / ln(maxQ / minQ) * SLIDER_STEPS + 0.5).toInt()

    public companion object {
        public const val SLIDER_STEPS: Int = 100
    }
}

/** A band's frequency and Q where the user may choose them. */
public data class EqBandTune(val hz: Int, val q: Double) {
    /** The lowest and highest frequency a peaking filter of this frequency and Q mostly acts on: its bandwidth, evenly spaced about it in octaves. */
    public fun edges(): Pair<Double, Double> {
        val half = 1 / (2 * q)
        val root = sqrt(1 + half * half)
        return hz * (root - half) to hz * (root + half)
    }
}

/** The layout with the bands where [tune] puts them (each keeps its base gain); as it is when [tune] is null or does not fit. */
public fun EqLayout.tuned(tune: List<EqBandTune>?): EqLayout =
    if (tune == null || tune.size != bands.size) this else copy(bands = bands.mapIndexed { i, b -> b.copy(hz = tune[i].hz, q = tune[i].q) })
