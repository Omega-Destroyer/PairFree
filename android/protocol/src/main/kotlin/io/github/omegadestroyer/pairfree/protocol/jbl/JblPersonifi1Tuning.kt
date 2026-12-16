package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.jbl.JblPersonifi.Band

/**
 * What PersoniFi 1 can add to or put in place of the hearing test on the Club One (docs/jbl/PROTOCOL.md section 4.14), with the values of
 * JBL Headphones 5.37.10: the audio preference page's tunings (`mu.c` through `mu.i` and `mu.g`) and the user profile's one band by age
 * and gender (`dt.b`, `dt.c`, `dt.d`, `dt.e`), for ages 20 to 80.
 */
public object JblPersonifi1Tuning {
    public enum class Preference {
        /** No tuning: the correction alone. */
        NONE,
        MARTIN_GARRIX,
        VINTAGE_CULTURE,
        TIGERLILY,

        /** The six sliders of the custom equalizer. */
        OWN,
    }

    /** The custom equalizer's six frequencies (`nu.c.d`). */
    public val OWN_FREQS: List<Int> = listOf(64, 200, 600, 1800, 5600, 12000)

    public const val MIN_AGE: Int = 20
    public const val MAX_AGE: Int = 80

    /** The tuning's own bands; [own] holds the six sliders' gains for [Preference.OWN]. */
    public fun bands(preference: Preference, own: List<Float> = emptyList()): List<Band> = when (preference) {
        Preference.NONE -> emptyList()
        Preference.MARTIN_GARRIX -> listOf(
            Band(1, -1.8, 124.5, 2.267),
            Band(1, 3.0, 379.0, 1.133),
            Band(1, 0.7, 553.0, 1.025),
            Band(1, -3.4, 2843.0, 3.044),
            Band(1, 5.2, 4181.0, 4.308),
            Band(1, -9.9, 11817.0, 3.403),
        )
        Preference.VINTAGE_CULTURE -> listOf(
            Band(1, -3.1, 27.3, 2.001),
            Band(1, 3.5, 105.5, 2.0),
            Band(1, 2.7, 307.0, 1.002),
            Band(1, -7.9, 3427.0, 1.0),
            Band(1, 9.4, 4051.0, 2.422),
            Band(1, -10.8, 11827.0, 2.778),
        )
        Preference.TIGERLILY -> listOf(
            Band(0, -4.3, 105.0, 0.3),
            Band(2, 0.0, 2500.0, 0.6),
            Band(1, 2.0, 130.0, 1.4),
            Band(1, -5.0, 2700.0, 4.5),
            Band(1, 0.0, 4200.0, 4.5),
        )
        // All sliders flat is no tuning; otherwise six peaks, the first one wider (`nu.c.a`, `nu.c.b`).
        Preference.OWN -> if (own.all { it == 0f }) {
            emptyList()
        } else {
            own.take(OWN_FREQS.size).mapIndexed { i, gain -> Band(1, gain.toDouble(), OWN_FREQS[i].toDouble(), if (i == 0) 0.45 else 0.5) }
        }
    }

    /** The user profile's band: a peak looked up by [age] and gender, its gain held to 8 dB (`dt.e`, `xu.p`). */
    public fun profileBand(age: Int, female: Boolean): Band {
        val i = age.coerceIn(MIN_AGE, MAX_AGE) - MIN_AGE
        val gain = if (female) FEMALE_GAIN[i] else MALE_GAIN[i]
        return Band(1, minOf(gain, 8.0), if (female) FEMALE_FREQ[i] else MALE_FREQ[i], if (female) FEMALE_Q[i] else MALE_Q[i])
    }

    private val MALE_GAIN = listOf(
        0.038947, 0.08763, 0.155787, 0.243417, 0.35052, 0.477097, 0.623147, 0.78867, 0.973667, 1.178137,
        1.40208, 1.645497, 1.908387, 2.19075, 2.492587, 2.813897, 3.15468, 3.514937, 3.894667, 4.29387,
        4.712547, 5.150697, 5.60832, 6.085417, 6.581987, 7.09803, 7.633547, 8.188537, 8.763, 9.356937,
        9.970347, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0,
        10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0,
        10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0,
        10.0,
    )
    private val FEMALE_GAIN = listOf(
        0.039147, 0.08808, 0.156587, 0.244667, 0.35232, 0.479547, 0.626347, 0.79272, 0.978667, 1.184187,
        1.40928, 1.653947, 1.918187, 2.202, 2.505387, 2.828347, 3.17088, 3.532987, 3.914667, 4.31592,
        4.736747, 5.177147, 5.63712, 6.116667, 6.615787, 7.13448, 7.672747, 8.230587, 8.808, 9.404987,
        10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0,
        10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0,
        10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0,
        10.0,
    )
    private val MALE_FREQ = listOf(
        12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0,
        12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0,
        12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0,
        12000.0, 10000.0, 10000.0, 8000.0, 8000.0, 8000.0, 8000.0, 8000.0, 8000.0, 6000.0,
        6000.0, 6000.0, 6000.0, 6000.0, 6000.0, 6000.0, 6000.0, 4000.0, 4000.0, 4000.0,
        4000.0, 2000.0, 2000.0, 2000.0, 2000.0, 2000.0, 2000.0, 2000.0, 2000.0, 2000.0,
        2000.0,
    )
    private val FEMALE_FREQ = listOf(
        12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0,
        12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0,
        12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0, 12000.0,
        10000.0, 10000.0, 10000.0, 10000.0, 8000.0, 8000.0, 8000.0, 8000.0, 8000.0, 8000.0,
        8000.0, 8000.0, 6000.0, 6000.0, 6000.0, 6000.0, 6000.0, 6000.0, 4000.0, 4000.0,
        4000.0, 4000.0, 4000.0, 4000.0, 4000.0, 4000.0, 2000.0, 2000.0, 2000.0, 2000.0,
        2000.0,
    )
    private val MALE_Q = listOf(
        1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        1.0, 1.25, 1.25, 1.0, 1.0, 0.666667, 0.666667, 0.666667, 0.666667, 0.75,
        0.75, 0.75, 0.75, 0.75, 0.75, 0.75, 0.75, 1.0, 1.0, 0.666667,
        0.666667, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        1.0,
    )
    private val FEMALE_Q = listOf(
        1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        1.25, 1.25, 1.25, 1.25, 1.0, 1.0, 1.0, 1.0, 1.0, 0.666667,
        0.666667, 0.666667, 0.75, 0.75, 0.75, 0.75, 0.75, 0.75, 0.666667, 0.666667,
        0.666667, 0.666667, 0.666667, 0.666667, 0.666667, 0.666667, 1.0, 1.0, 1.0, 1.0,
        1.0,
    )
}
