package io.github.omegadestroyer.pairfree.protocol.qcy

import io.github.omegadestroyer.pairfree.protocol.FitNoise

/**
 * The sound the phone plays while QCY's earbuds measure the fit of their ear tips (item 11, docs/qcy/PROTOCOL.md section 8). QCY's app plays a clip of its own
 * (`res/raw/compactness.m4a`, a 20-second AAC file at 16 kHz that repeats a 5-second pattern); the clip is QCY's and is not shipped. What the earbuds measure is how much
 * of a low-frequency sound leaks out of the ear, so PairFree makes its own: noise shaped to the clip's measured spectrum (read 2026-11-24 with an AAC decoder outside
 * the repo): about 56 % of the power below 100 Hz, 11 % from 100 to 500 Hz, 8 % from 500 to 1200 Hz, 18 % from 1.2 to 4 kHz and 2 % above, at the clip's level (0.12 RMS, peak
 * under 0.9 of full scale).
 *
 * It is made from a fixed seed, so it is the same sound every time, and it loops without a seam: each band's filter runs over the noise twice and the second pass is kept.
 */
public object QcyFitSound {
    /** The power in each band of the clip, from its edges in Hz: low edge, high edge and its share of the total (percent). */
    private val BANDS = listOf(
        Triple(0.0, 50.0, 32.9), Triple(50.0, 100.0, 22.9), Triple(100.0, 200.0, 5.6), Triple(200.0, 300.0, 2.9), Triple(300.0, 500.0, 7.4),
        Triple(500.0, 800.0, 6.0), Triple(800.0, 1200.0, 2.4), Triple(1200.0, 2000.0, 6.0), Triple(2000.0, 4000.0, 11.8), Triple(4000.0, 8000.0, 1.9),
    )

    /** The level of the clip: its RMS in full scale. */
    public const val RMS: Double = 0.12

    /** The highest sample, so that nothing clips. */
    public const val PEAK: Double = 0.9

    /** [seconds] of the sound as mono samples at [rate] Hz. */
    public fun make(rate: Int, seconds: Int): FloatArray = FitNoise.make(rate, seconds, BANDS, RMS, PEAK)
}
