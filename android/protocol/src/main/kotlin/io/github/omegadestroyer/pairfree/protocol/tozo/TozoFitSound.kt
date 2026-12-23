package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.FitNoise

/**
 * The sound the phone plays while TOZO's earbuds measure the fit of their ear tips (docs/tozo/PROTOCOL.md, the fit test). The app plays a clip of its own
 * (`res/raw/fit_test.mp3`, 10 seconds at 44.1 kHz) while the earbuds measure how much of a low-frequency sound leaks out of the ear; the clip is TOZO's and is not shipped.
 * PairFree makes noise shaped to the clip's spectrum, read 2026-12-23 with an MP3 decoder outside the repo: about 13 % of the power below 50 Hz, 38 % from 50 to 100 Hz,
 * 32 % from 100 to 200 Hz, 11 % from 200 Hz to 1.2 kHz, 4 % from 1.2 to 2 kHz and the rest above, at the clip's level (0.048 RMS as a mono mix, peak 0.23).
 */
public object TozoFitSound {
    private val BANDS = listOf(
        Triple(0.0, 50.0, 13.4), Triple(50.0, 100.0, 37.5), Triple(100.0, 200.0, 31.7), Triple(200.0, 300.0, 3.8), Triple(300.0, 500.0, 3.6),
        Triple(500.0, 800.0, 2.8), Triple(800.0, 1200.0, 3.1), Triple(1200.0, 2000.0, 3.7), Triple(2000.0, 4000.0, 0.3), Triple(4000.0, 8000.0, 0.1),
    )

    /** The level of the clip: its RMS in full scale. */
    public const val RMS: Double = 0.048

    /** The highest sample. */
    public const val PEAK: Double = 0.25

    /** The length of the test: the clip's, which the app tells the earbuds. */
    public const val SECONDS: Int = 10

    public fun make(rate: Int, seconds: Int): FloatArray = FitNoise.make(rate, seconds, BANDS, RMS, PEAK)
}
