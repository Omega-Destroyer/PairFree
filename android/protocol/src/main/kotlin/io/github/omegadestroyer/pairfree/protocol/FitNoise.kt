package io.github.omegadestroyer.pairfree.protocol

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The sound a phone plays while earbuds measure the fit of their ear tips, made by shaping noise to the power each band of a vendor's own clip holds (the clips stay
 * out of the repo; their spectra were read outside it). It is made from a fixed seed, so it is the same sound every time, and it loops without a seam: each band's
 * filter runs over the noise twice and the second pass is kept.
 */
public object FitNoise {
    /** [seconds] of the sound as mono samples at [rate] Hz: noise whose power in each of [bands] (low edge, high edge in Hz, share in percent) is the share's, at [rms] and under [peak]. */
    public fun make(rate: Int, seconds: Int, bands: List<Triple<Double, Double, Double>>, rms: Double, peak: Double): FloatArray {
        val n = rate * seconds
        val out = DoubleArray(n)
        var seed = 0x2545F491L
        fun noise(): Double {
            // xorshift, summed three times: close enough to a Gaussian for noise to listen to.
            var s = 0.0
            repeat(3) {
                seed = seed xor (seed shl 13 and 0xFFFFFFFFL)
                seed = seed xor (seed shr 17)
                seed = seed xor (seed shl 5 and 0xFFFFFFFFL)
                s += (seed and 0xFFFFFFFFL).toDouble() / 0x80000000L - 1.0
            }
            return s
        }
        val white = DoubleArray(n) { noise() }
        for ((lo, hi, share) in bands) {
            val band = filter(white, rate, lo, hi)
            val level = sqrt(band.sumOf { it * it } / n)
            if (level == 0.0) continue
            val scale = sqrt(share / 100.0) / level
            for (i in 0 until n) out[i] += band[i] * scale
        }
        val total = sqrt(out.sumOf { it * it } / n)
        var highest = 0.0
        for (i in 0 until n) {
            out[i] *= rms / total
            highest = max(highest, abs(out[i]))
        }
        val limit = if (highest > peak) peak / highest else 1.0
        return FloatArray(n) { (out[it] * limit).toFloat() }
    }

    /** [x] through a second-order low-pass ([lo] 0) or band-pass filter, run twice over the noise (the second run starts where the first ended, so the ends meet). */
    private fun filter(x: DoubleArray, rate: Int, lo: Double, hi: Double): DoubleArray {
        val (b0, b1, b2, a1, a2) = if (lo <= 0.0) {
            val w = 2 * PI * hi / rate
            val alpha = sin(w) / (2 * 0.7071)
            val a0 = 1 + alpha
            Coefficients((1 - cos(w)) / 2 / a0, (1 - cos(w)) / a0, (1 - cos(w)) / 2 / a0, -2 * cos(w) / a0, (1 - alpha) / a0)
        } else {
            val f0 = sqrt(lo * hi)
            val w = 2 * PI * f0 / rate
            val alpha = sin(w) / (2 * (f0 / (hi - lo)))
            val a0 = 1 + alpha
            Coefficients(alpha / a0, 0.0, -alpha / a0, -2 * cos(w) / a0, (1 - alpha) / a0)
        }
        val out = DoubleArray(x.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        for (pass in 0 until 2) {
            for (i in x.indices) {
                val y = b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1
                x1 = x[i]
                y2 = y1
                y1 = y
                if (pass == 1) out[i] = y
            }
        }
        return out
    }

    private data class Coefficients(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)
}
