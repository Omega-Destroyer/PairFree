package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.jbl.JblPersonifi.Band
import io.github.omegadestroyer.pairfree.protocol.jbl.JblPersonifi.Curve
import kotlin.math.pow

/**
 * PersoniFi 1, the hearing test of the JBL Club One (docs/jbl/PROTOCOL.md section 4.14), as JBL Headphones 5.37.10 runs it in `jblcontroller.hcs.personiFi`: the earbuds' own
 * output level is set for each tone (`PersoniFiVolumeRequest`), the user turns it down until the warble can barely be heard and goes on, and the levels make at most four
 * bands. A port of `formaltest/HearingTestActivity` (the steps), `mt/b.java` (the starting volumes), `nt/a.java` (the bands), `xu/p.java` (the 8 dB limit of each half) and
 * `gn/i0.u` (the write).
 */
public object JblPersonifi1 {
    /** The tones in the order the app plays them for each ear (`mt.a`). */
    public val TEST_FREQS: List<Int> = listOf(1000, 500, 250, 2000, 4000, 6000, 8000, 10000, 12000)

    /** The earbuds' volume each tone starts at, the Club One's table with the volume sent to the headphones (`mt.b.h` and `o`, the same for both ears). */
    public val START_VOLUME: Map<Int, Double> = mapOf(
        250 to 0.0158489319246111, 500 to 0.0691830970918936, 1000 to 0.105925372517729, 2000 to 0.0451855944374924, 4000 to 0.0375837404288443,
        6000 to 0.0668343917568615, 8000 to 0.025409727055493, 10000 to 0.0136458313658892, 12000 to 0.00676082975391981,
    )

    /** The level shown for a tone when it starts, and the lowest the buttons reach. */
    public const val START_DB: Float = 40f
    public const val MIN_DB: Float = -20f

    /** The earbuds' range for gains (the product list's `eqGainRange` of the Club One). */
    private const val GAIN_LIMIT = 6.0
    private const val SLOPE = 0.34f

    /** One tone: the ear, the frequency and, once answered, its level in dB. */
    public class Tone(public val left: Boolean, public val hz: Int) {
        public var level: Float? = null
            internal set
    }

    /** One run of the test: nine tones for the left ear, then nine for the right. */
    public class Run {
        public val tones: List<Tone> = listOf(true, false).flatMap { l -> TEST_FREQS.map { Tone(l, it) } }
        private var at = 0
        private var lowered = false

        /** The level of the tone now playing, and the earbuds' volume (0 to 1) that makes it. */
        public var db: Float = START_DB
            private set
        public var volume: Double = 0.0
            private set

        /** True once a button was pressed for this tone, which is when the app lets the user go on. */
        public var answered: Boolean = false
            private set

        init { load() }

        public val current: Tone? get() = tones.getOrNull(at)
        public val finished: Boolean get() = at >= tones.size

        /** Softer: 10 dB until the tone was first turned up, then 5 dB (`w2`). False when it cannot go lower. */
        public fun softer(): Boolean {
            val step = if (lowered) 5f else 10f
            answered = true
            return move(-step)
        }

        /** Louder, by 5 dB (`x2`). False when the earbuds are at their top. */
        public fun louder(): Boolean {
            answered = true
            lowered = true
            return move(5f)
        }

        private fun move(step: Float): Boolean {
            if (finished) return false
            val level = db + step
            val vol = volume * 10.0.pow(step / 20.0)
            if (vol > 1.0 || level < MIN_DB) return false
            db = level
            volume = vol
            return true
        }

        /** The tone can barely be heard at this level: it is recorded and the next tone starts. */
        public fun next() {
            val t = current ?: return
            t.level = db
            at++
            load()
        }

        /** Back to the tone before, at the level it was answered with. */
        public fun back() {
            if (at == 0) return
            at--
            load()
        }

        private fun load() {
            val t = current ?: return
            val before = t.level
            db = before ?: START_DB
            volume = (START_VOLUME[t.hz] ?: 0.0) * 10.0.pow((db - START_DB) / 20.0)
            lowered = false
            answered = before != null
        }

        /** The curve of the answers; null while the test is not over. */
        public fun curve(): Curve? {
            if (!finished) return null
            fun levels(left: Boolean) = tones.filter { it.left == left && it.level != null }.associate { it.hz to it.level!! }
            return JblPersonifi1.curve(levels(true), levels(false))
        }
    }

    /**
     * The bands for each ear's levels: the lower of the two ears for each frequency; none from 250 and 500 Hz; a gain of 0.34 per dB up to 30 dB (none above);
     * the four largest (the higher frequency first on a tie); then each half, up to 4 kHz and above it, scaled down when its gains add to more than 8 dB, and every
     * gain kept within the earbuds' range. The band list is both ears' (the same curve for both), with no master gain.
     */
    public fun curve(left: Map<Int, Float>, right: Map<Int, Float>): Curve {
        val picked = ArrayList<Pair<Int, Float>>()
        for ((hz, v) in left) {
            val other = right[hz] ?: continue
            if (hz == 250 || hz == 500) continue
            val loss = minOf(maxOf(v, 0f), maxOf(other, 0f))
            val gain = if (loss <= 30f) maxOf(loss * SLOPE, 0f) else 0f
            if (gain != 0f) picked += hz to gain
        }
        picked.sortWith(compareByDescending<Pair<Int, Float>> { it.second }.thenByDescending { it.first })
        val four = picked.take(4)
        val halves = listOf(four.filter { it.first <= 4000 }, four.filter { it.first > 4000 })
        val bands = halves.flatMap { half ->
            var sum = 0f
            for (b in half) sum += b.second
            half.map { (hz, gain) ->
                val scaled = if (sum > 8f) gain * (8 / sum) else gain
                Band(1, minOf(scaled.toDouble(), GAIN_LIMIT), hz.toDouble(), 1.0)
            }
        }
        return Curve(0.0, bands, emptyList())
    }

    /**
     * What is written: the tuning's bands followed by the correction's (the test's, or the user profile's one band), every gain held to the
     * earbuds' range (`xu.t.a` and `c`, then `AppUtils.getLimitedGain` in `gn/i0.u`).
     */
    public fun tuned(correction: Curve, preference: JblPersonifi1Tuning.Preference, own: List<Float> = emptyList()): Curve {
        val all = (JblPersonifi1Tuning.bands(preference, own) + correction.left).map {
            Band(it.type, it.gain.coerceIn(-GAIN_LIMIT, GAIN_LIMIT), it.freq, it.q)
        }
        return Curve(0.0, all, emptyList())
    }

    /** The correction from the age and gender instead of a test. */
    public fun profile(age: Int, female: Boolean): Curve = Curve(0.0, listOf(JblPersonifi1Tuning.profileBand(age, female)), emptyList())
}
