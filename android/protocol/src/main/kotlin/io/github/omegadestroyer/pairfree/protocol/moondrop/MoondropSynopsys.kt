package io.github.omegadestroyer.pairfree.protocol.moondrop

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * The coefficient designer of the Synopsys (Conexant) USB products' equalizer (docs/moondrop/PROTOCOL.md section 13), written from what the app's native library does:
 * a biquad designed in double precision, stored as 32-bit floats, then the fixed-point neighbour (one of 32 round-up or round-down choices) whose response is closest.
 * The 30 outputs the contributor ran from the library are in `data/moondrop/research/verification.json` and `MoondropSynopsysTest`: 26 are reproduced exactly (every 16-bit case
 * and most 24-bit ones); in the other four a coefficient is one count away in the last bit of a 24-bit word, where the library's own float sine, cosine and logarithm break a tie
 * between two candidates whose errors are equal to the last digit, which this port cannot reproduce without the library's exact functions.
 */
internal object MoondropSynopsys {
    class Result(val b0: Int, val b1: Int, val b2: Int, val a0: Int, val a1: Int, val gain: Int)

    private const val GAIN_BASE = 1.0592537251772889

    private class Coefficients(val b0: Float, val b1: Float, val b2: Float, val a1: Float, val a2: Float)

    private fun fma(a: Float, b: Float, c: Float): Float = (a.toDouble() * b.toDouble() + c.toDouble()).toFloat()

    private fun sinf(x: Float): Float = sin(x.toDouble()).toFloat()

    private fun cosf(x: Float): Float = cos(x.toDouble()).toFloat()

    /** The design of section 13, divided by a0 and rounded to 32-bit floats: filter 0 peaking, 1 low shelf, 2 high shelf, 3 low pass, 4 high pass. */
    private fun design(fs: Int, hz: Int, q: Double, gainDb: Double, filter: Int): Coefficients {
        val identity = Coefficients(1f, 0f, 0f, 0f, 0f)
        if (q == 0.0 || hz == 0 || hz >= fs / 2) return identity
        if (gainDb == 0.0 && filter in 0..2) return identity
        val w = 2 * PI * hz / fs.toFloat().toDouble()
        val s = sin(w)
        val c = cos(w)
        val a = GAIN_BASE.pow(gainDb)
        val alpha = if (filter == 0) {
            val bw = ((2 / ln(2.0)) * asinh(0.5 / q)).toFloat().toDouble()
            s * sinh((ln(2.0) / 2) * bw * w / s)
        } else s / (2 * q)
        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double
        when (filter) {
            0 -> {
                b0 = 1 + alpha * a; b1 = -2 * c; b2 = 1 - alpha * a
                a0 = 1 + alpha / a; a1 = -2 * c; a2 = 1 - alpha / a
            }
            1 -> {
                val beta = 2 * sqrt(a) * alpha
                b0 = a * ((a + 1) - (a - 1) * c + beta); b1 = 2 * a * ((a - 1) - (a + 1) * c); b2 = a * ((a + 1) - (a - 1) * c - beta)
                a0 = (a + 1) + (a - 1) * c + beta; a1 = -2 * ((a - 1) + (a + 1) * c); a2 = (a + 1) + (a - 1) * c - beta
            }
            2 -> {
                val beta = 2 * sqrt(a) * alpha
                b0 = a * ((a + 1) + (a - 1) * c + beta); b1 = -2 * a * ((a - 1) + (a + 1) * c); b2 = a * ((a + 1) + (a - 1) * c - beta)
                a0 = (a + 1) - (a - 1) * c + beta; a1 = 2 * ((a - 1) - (a + 1) * c); a2 = (a + 1) - (a - 1) * c - beta
            }
            3 -> {
                b0 = (1 - c) / 2 * a * a; b1 = (1 - c) * a * a; b2 = (1 - c) / 2 * a * a
                a0 = 1 + alpha; a1 = -2 * c; a2 = 1 - alpha
            }
            else -> {
                b0 = (1 + c) / 2 * a * a; b1 = -(1 + c) * a * a; b2 = (1 + c) / 2 * a * a
                a0 = 1 + alpha; a1 = -2 * c; a2 = 1 - alpha
            }
        }
        return Coefficients((b0 / a0).toFloat(), (b1 / a0).toFloat(), (b2 / a0).toFloat(), (a1 / a0).toFloat(), (a2 / a0).toFloat())
    }

    /** The response in dB at angular frequency [w] of the filter with these coefficients. */
    private fun responseDb(b0: Float, b1: Float, b2: Float, a1: Float, a2: Float, w: Float): Float {
        val c1 = cosf(w)
        val s1 = sinf(w)
        val c2 = cosf(2 * w)
        val s2 = sinf(2 * w)
        val nr = fma(b2, c2, fma(b1, c1, b0))
        val ni = -fma(b2, s2, b1 * s1)
        val dr = fma(a2, c2, fma(a1, c1, 1f))
        val di = -fma(a2, s2, a1 * s1)
        val num = fma(nr, nr, ni * ni)
        val den = fma(dr, dr, di * di)
        if (num == 0f) return -1000f
        if (den == 0f) return 1000f
        return (10 * log10((num / den).toDouble())).toFloat()
    }

    /** The coefficients for a band at sample rate [fs] with [bits] (16 or 24) of precision; [q] and [gainDb] are already the multiples of 1/256 the caller quantised them to. */
    fun coefficients(fs: Int, hz: Int, q: Double, gainDb: Double, filter: Int, bits: Int): Result? {
        val f = design(fs, hz, q, gainDb, filter)
        val values = floatArrayOf(f.b0, f.b1, f.b2, f.a1, f.a2)
        val m = values.maxOf { abs(it) }
        if (m == 0f || m.isNaN()) return null
        val e = floor(log2(m.toDouble())).toInt() + 1
        val scale = 2.0.pow(bits - 1 - e).toFloat()
        val limit = (1 shl (bits - 1)) - 1
        val base = IntArray(5) { floor((values[it] * scale).toDouble()).toInt() }
        val inverse = (1.0 / scale.toDouble()).toFloat()
        val w0 = 2 * PI * hz / fs.toFloat().toDouble()
        val angles = floatArrayOf((w0 / 2).toFloat(), w0.toFloat(), (1.2 * w0).toFloat())
        if (filter == 1 || filter == 3) angles[0] = 0f
        if (filter == 2 || filter == 4) angles[2] = PI.toFloat()
        val ideal = FloatArray(3) { responseDb(f.b0, f.b1, f.b2, f.a1, f.a2, angles[it]) }
        var best: IntArray? = null
        var bestError = 30000f
        for (mask in 0..31) {
            // Bit 0 moves a1, bit 1 a2, bit 2 b0, bit 3 b1, bit 4 b2.
            val a1 = (base[3] + (mask and 1)).coerceIn(-limit, limit)
            val a2 = (base[4] + ((mask shr 1) and 1)).coerceIn(-limit, limit)
            val b0 = (base[0] + ((mask shr 2) and 1)).coerceIn(-limit, limit)
            val b1 = (base[1] + ((mask shr 3) and 1)).coerceIn(-limit, limit)
            val b2 = (base[2] + ((mask shr 4) and 1)).coerceIn(-limit, limit)
            val fa1 = a1 * inverse
            val fa2 = a2 * inverse
            // The poles of z^2 + a1 z + a2 are strictly inside the unit circle.
            if (!(abs(fa2) < 1f && abs(fa1) < 1f + fa2)) continue
            var error = 0f
            for (i in 0..2) {
                val d = abs(responseDb(b0 * inverse, b1 * inverse, b2 * inverse, fa1, fa2, angles[i]) - ideal[i])
                if (d > error) error = d
            }
            if (error < bestError) {
                bestError = error
                best = intArrayOf(b0, b1, b2, a1, a2)
            }
        }
        val b = best ?: return null
        return Result(b[0], b[1], b[2], -b[3], -b[4], e + 2)
    }
}
