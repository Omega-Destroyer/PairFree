package io.github.omegadestroyer.pairfree.protocol.nothing

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One band of Nothing's advanced equalizer: its filter [type] (1 peak), [gainDb], centre frequency [hz] and [q]. */
public data class NothingEqBand(val type: Int, val gainDb: Float, val hz: Float, val q: Float)

/**
 * The curve of Nothing's advanced equalizer (docs/nothing/PROTOCOL.md section 5.1), as Nothing X's `EQEntity` reads and writes it:
 * the profile index, the count, the total gain (a little-endian float), then per band the type byte and floats for gain,
 * frequency and Q. Written with `F050`, read with `C04D`.
 */
public data class NothingAdvancedEq(val profile: Int, val bands: List<NothingEqBand>) {
    /** A curve with band [index] changed, each value held to what Nothing X lets the user set. */
    public fun with(index: Int, gainDb: Float? = null, hz: Float? = null, q: Float? = null): NothingAdvancedEq {
        val old = bands[index]
        val range = RANGES[index]
        val next = old.copy(
            gainDb = (gainDb ?: old.gainDb).coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB),
            hz = (hz ?: old.hz).coerceIn(range.first.toFloat(), range.last.toFloat()),
            q = (q ?: old.q).coerceIn(MIN_Q, MAX_Q),
        )
        return copy(bands = bands.toMutableList().also { it[index] = next })
    }

    /**
     * The total gain Nothing X sends with the curve, so it does not clip: 0 for a flat curve (as its first write is), else minus
     * one more than the whole dB of the highest point of the curve's response.
     */
    public val totalGainDb: Float get() = if (bands.all { it.gainDb == 0f }) 0f else -(peakDb().toInt() + 1).toFloat()

    /**
     * The highest point of the response, at least 0, as Nothing X's `EQAlgorithm` works it out: peaking filters at 441000 Hz with
     * the gain and the frequency cut to whole numbers, multiplied together on the band frequencies and a log scale from 20 Hz to
     * 20 kHz, each point held as a float (which is why a band at exactly 6 dB counts as 6 and not just under it).
     */
    private fun peakDb(): Float {
        val step = 10.0.pow((log10(20000.0) - log10(20.0)) / POINTS)
        val points = bands.map { it.hz.toInt().toDouble() } + (bands.size until POINTS).map { 20.0 * step.pow(it) }
        val filters = bands.map(::peaking)
        var peak = 0f
        for (f in points) {
            val w = 2.0 * PI * f / SAMPLE_RATE
            val z = Complex(cos(w), -sin(w))
            val z2 = z * z
            var h = Complex(1.0, 0.0)
            filters.forEachIndexed { i, c ->
                val section = (z2 * c.b2 + z * c.b1 + c.b0) / (z2 * c.a2 + z * c.b1 + c.a0)
                h = if (i == 0) section else h * section
            }
            val db = (20.0 * log10(sqrt(h.re * h.re + h.im * h.im))).toFloat()
            if (db > peak) peak = db
        }
        return peak
    }

    /** A peaking filter's coefficients; its a1 is its b1. */
    private class Coefficients(val b0: Double, val b1: Double, val b2: Double, val a0: Double, val a2: Double)

    private fun peaking(band: NothingEqBand): Coefficients {
        val w = 2.0 * PI * band.hz.toInt() / SAMPLE_RATE
        val a = 10.0.pow(band.gainDb.toInt() / 40.0)
        val alpha = sin(w) / (2.0 * band.q.toDouble())
        return Coefficients(1.0 + alpha * a, -2.0 * cos(w), 1.0 - alpha * a, 1.0 + alpha / a, 1.0 - alpha / a)
    }

    private class Complex(val re: Double, val im: Double) {
        operator fun times(o: Complex) = Complex(re * o.re - im * o.im, im * o.re + re * o.im)
        operator fun times(x: Double) = Complex(re * x, im * x)
        operator fun plus(o: Complex) = Complex(re + o.re, im + o.im)
        operator fun plus(x: Double) = Complex(re + x, im)
        operator fun div(o: Complex): Complex {
            val d = o.re * o.re + o.im * o.im
            return Complex((re * o.re + im * o.im) / d, (im * o.re - re * o.im) / d)
        }
    }

    /** The payload of `F050`. */
    public fun payload(): ByteArray {
        val out = ArrayList<Byte>(HEAD + bands.size * BAND)
        out += profile.toByte()
        out += bands.size.toByte()
        out.addFloat(totalGainDb)
        for (band in bands) {
            out += band.type.toByte()
            out.addFloat(band.gainDb)
            out.addFloat(band.hz)
            out.addFloat(band.q)
        }
        return out.toByteArray()
    }

    public companion object {
        /** Nothing X's eight bands: the frequency each starts at and the range it may be moved in. */
        public val DEFAULT_HZ: List<Int> = listOf(55, 110, 220, 440, 1320, 3300, 6600, 13200)
        public val RANGES: List<IntRange> = listOf(20..99, 100..199, 200..399, 400..999, 1000..2999, 3000..5999, 6000..11999, 12000..20000)

        public const val MAX_GAIN_DB: Float = 6f
        public const val MIN_Q: Float = 0.1f
        public const val MAX_Q: Float = 10f

        private const val PEAK = 1
        private const val HEAD = 6
        private const val BAND = 13
        private const val POINTS = 300
        private const val SAMPLE_RATE = 441000.0

        /** The flat curve Nothing X starts from. */
        public fun flat(profile: Int = 0): NothingAdvancedEq = NothingAdvancedEq(profile, DEFAULT_HZ.map { NothingEqBand(PEAK, 0f, it.toFloat(), 1f) })

        /**
         * The curve of a `C04D` reply, or null where it is not one of eight bands. A count of 0 is a curve never set (Nothing X shows
         * its flat one); as Nothing X does, a type of 0 is read as a peak, a Q of 0 as 1 and a frequency outside its band's range as the default.
         */
        public fun parse(p: ByteArray): NothingAdvancedEq? {
            if (p.size < HEAD) return null
            val profile = p[0].toInt() and 0xFF
            val count = p[1].toInt() and 0xFF
            if (count == 0) return flat(profile)
            if (count != DEFAULT_HZ.size || p.size < HEAD + count * BAND) return null
            val bands = (0 until count).map { i ->
                val at = HEAD + i * BAND
                val range = RANGES[i]
                val hz = p.float(at + 5)
                NothingEqBand(
                    type = (p[at].toInt() and 0xFF).takeIf { it != 0 } ?: PEAK,
                    gainDb = p.float(at + 1).takeUnless { it.isNaN() } ?: 0f,
                    hz = if (hz >= range.first && hz <= range.last) hz else DEFAULT_HZ[i].toFloat(),
                    q = p.float(at + 9).takeIf { it > 0f } ?: 1f,
                )
            }
            return NothingAdvancedEq(profile, bands)
        }

        private fun ByteArray.float(at: Int): Float =
            Float.fromBits((0 until 4).fold(0) { v, i -> v or ((this[at + i].toInt() and 0xFF) shl (8 * i)) })

        private fun MutableList<Byte>.addFloat(f: Float) {
            val bits = f.toRawBits()
            for (i in 0 until 4) add((bits shr (8 * i)).toByte())
        }
    }
}
