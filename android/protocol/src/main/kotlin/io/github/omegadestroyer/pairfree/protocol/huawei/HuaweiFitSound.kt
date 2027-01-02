package io.github.omegadestroyer.pairfree.protocol.huawei

import io.github.omegadestroyer.pairfree.protocol.FitNoise

/**
 * The sound the phone plays while Huawei's earbuds measure the fit of their ear tips (docs/huawei/PROTOCOL.md, the ear tip fit test). Huawei's app plays a clip of its
 * own (`detect_music.ogg`, about 8 seconds at 44.1 kHz), which it downloads with each model's picture package from Huawei's public content server; the clip is Huawei's
 * and is not shipped. PairFree makes noise shaped to the clip's spectrum, read 2027-01-01 from the FreeBuds 5i's package with an Ogg decoder outside the repo: about
 * 8 % of the power below 50 Hz, 27 % from 50 to 100 Hz, 29 % from 100 to 200 Hz, 19 % from 200 Hz to 1.2 kHz, 12 % from 1.2 to 4 kHz and the rest above, at the
 * clip's level (0.124 RMS as a mono mix; its peak is 0.96, capped here at 0.9).
 */
public object HuaweiFitSound {
    private val BANDS = listOf(
        Triple(0.0, 50.0, 7.9), Triple(50.0, 100.0, 27.2), Triple(100.0, 200.0, 28.5), Triple(200.0, 300.0, 10.2), Triple(300.0, 500.0, 5.8),
        Triple(500.0, 800.0, 2.7), Triple(800.0, 1200.0, 2.9), Triple(1200.0, 2000.0, 5.5), Triple(2000.0, 4000.0, 6.4), Triple(4000.0, 8000.0, 2.8),
    )

    /** The level of the clip: its RMS in full scale. */
    public const val RMS: Double = 0.124

    /** The highest sample, so that nothing clips. */
    public const val PEAK: Double = 0.9

    /** The clip's length. */
    public const val SECONDS: Int = 8

    public fun make(rate: Int, seconds: Int): FloatArray = FitNoise.make(rate, seconds, BANDS, RMS, PEAK)
}
