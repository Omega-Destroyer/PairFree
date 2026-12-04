package io.github.omegadestroyer.pairfree.protocol.moondrop

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The biquad coefficients of the SPV products' parametric equalizer (docs/moondrop/PROTOCOL.md section 11), written from what the app's native library does: the
 * filter at 96000 Hz whatever the phone's rate, divided by a0, each of b0, b1, b2, a1 and a2 multiplied by 2^30 and rounded half away from zero, saturated to 32 bits,
 * with the two denominator terms negated after rounding; twenty bytes, each word little-endian. The 15 outputs the contributor ran from the library are in
 * `data/moondrop/research/verification.json` and `MoondropSpvIirTest`.
 */
internal object MoondropSpvIir {
    private const val RATE = 96_000.0
    private const val SCALE = 1_073_741_824.0

    /** The five signed words for filter [type] (1 low shelf, 2 peaking, 3 high shelf, 4 low pass, 5 high pass); all zero for any other type. */
    fun words(hz: Double, q: Double, gainDb: Double, type: Int): IntArray {
        val w = 2 * PI * hz / RATE
        val c = cos(w)
        val s = sin(w)
        val a = 10.0.pow(gainDb / 40)
        val alpha = s / (2 * q)
        val b0: Double; val b1: Double; val b2: Double; val a0: Double; val a1: Double; val a2: Double
        when (type) {
            2 -> {
                b0 = 1 + alpha * a; b1 = -2 * c; b2 = 1 - alpha * a
                a0 = 1 + alpha / a; a1 = -2 * c; a2 = 1 - alpha / a
            }
            4 -> {
                b0 = (1 - c) / 2; b1 = 1 - c; b2 = (1 - c) / 2
                a0 = 1 + alpha; a1 = -2 * c; a2 = 1 - alpha
            }
            5 -> {
                b0 = (1 + c) / 2; b1 = -(1 + c); b2 = (1 + c) / 2
                a0 = 1 + alpha; a1 = -2 * c; a2 = 1 - alpha
            }
            1, 3 -> {
                // For the shelves the argument called Q is the slope.
                val shelf = (s / 2) * sqrt((a + 1 / a) * (1 / q - 1) + 2)
                val beta = 2 * sqrt(a) * shelf
                if (type == 1) {
                    b0 = a * ((a + 1) - (a - 1) * c + beta); b1 = 2 * a * ((a - 1) - (a + 1) * c); b2 = a * ((a + 1) - (a - 1) * c - beta)
                    a0 = (a + 1) + (a - 1) * c + beta; a1 = -2 * ((a - 1) + (a + 1) * c); a2 = (a + 1) + (a - 1) * c - beta
                } else {
                    b0 = a * ((a + 1) + (a - 1) * c + beta); b1 = -2 * a * ((a - 1) + (a + 1) * c); b2 = a * ((a + 1) + (a - 1) * c - beta)
                    a0 = (a + 1) - (a - 1) * c + beta; a1 = 2 * ((a - 1) - (a + 1) * c); a2 = (a + 1) - (a - 1) * c - beta
                }
            }
            else -> return IntArray(5)
        }
        fun q30(x: Double): Int {
            val scaled = x / a0 * SCALE
            val rounded = if (scaled >= 0) floor(scaled + 0.5) else -floor(-scaled + 0.5)
            return rounded.coerceIn(-2_147_483_648.0, 2_147_483_647.0).toLong().toInt()
        }
        val n1 = q30(a1)
        val n2 = q30(a2)
        return intArrayOf(q30(b0), q30(b1), q30(b2), if (n1 == Int.MIN_VALUE) Int.MIN_VALUE else -n1, if (n2 == Int.MIN_VALUE) Int.MIN_VALUE else -n2)
    }

    /** The twenty bytes of [words]. */
    fun bytes(hz: Double, q: Double, gainDb: Double, type: Int): ByteArray {
        val out = ByteArray(20)
        for ((i, v) in words(hz, q, gainDb, type).withIndex()) for (b in 0 until 4) out[i * 4 + b] = ((v shr (8 * b)) and 0xFF).toByte()
        return out
    }
}
