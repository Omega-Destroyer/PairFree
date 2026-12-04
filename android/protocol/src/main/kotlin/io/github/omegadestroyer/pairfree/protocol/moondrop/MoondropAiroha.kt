package io.github.omegadestroyer.pairfree.protocol.moondrop

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The Airoha products' custom equalizer as Moondrop's app sends it (docs/moondrop/PROTOCOL.md sections 4 and 12): GAIA feature 5 carries a container of
 * biquad coefficients for four sample rates, built by the app's native library from peaking bands. PairFree computes the same numbers from the equations of
 * section 12 (written from what the library does; no code of it is used), and they match the 18 outputs the contributor ran from the library
 * (`data/moondrop/research/verification.json`, `MoondropAirohaTest`). The upload is: the preparation message (command 8, `2C E4`), the container in 64-byte
 * chunks (command 6: a sequence byte from 0, then up to 63 container bytes, zero-padded), then the bands for the screen (command 7: start, end, BE16 pre-gain
 * times 60, and seven-byte records of frequency, Q times 4096, filter and gain times 60).
 */
internal object MoondropAiroha {
    /** The sample rates the app calculates for, and the element id of each in the container. */
    val RATES: List<Int> = listOf(44_100, 48_000, 96_000, 192_000)
    val ELEMENT_IDS: List<Int> = listOf(1, 2, 6, 9)

    /** A band as the screen holds it: frequency in Hz, Q and gain in dB. The filter type does not change the coefficients (section 12). */
    class Band(val hz: Double, val q: Double, val gainDb: Double, val filter: Int = 0)

    private class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    /** The peaking filter of section 11 at the real sample rate, divided by a0. */
    private fun design(band: Band, fs: Int): Biquad {
        val w = 2 * PI * band.hz / fs
        val c = cos(w)
        val s = sin(w)
        val a = 10.0.pow(band.gainDb / 40)
        val alpha = s / (2 * band.q)
        val a0 = 1 + alpha / a
        return Biquad((1 + alpha * a) / a0, -2 * c / a0, (1 - alpha * a) / a0, -2 * c / a0, (1 - alpha / a) / a0)
    }

    private fun quantise(x: Double, bits: Int): Int {
        val scaled = floor(x * (1L shl bits).toDouble() + 0.5)
        return scaled.coerceIn(-8_388_608.0, 8_388_607.0).toInt()
    }

    /** The 16-bit words of one sample rate's element, in the order the container holds them (before the little-endian split), as signed 32-bit values for the stages. */
    fun element(bands: List<Band>, fs: Int): ByteArray {
        val sorted = bands.withIndex().sortedWith(compareByDescending<IndexedValue<Band>> { it.value.gainDb }.thenBy { it.index }).map { it.value }
        val filters = sorted.map { design(it, fs) }
        // The cumulative response over the whole grid decides the headroom.
        val peak = DoubleArray(filters.size)
        for (k in 0 until fs / 2) {
            val theta = -2 * PI * k / fs
            val zr = cos(theta)
            val zi = sin(theta)
            val z2r = cos(2 * theta)
            val z2i = sin(2 * theta)
            var pr = 1.0
            var pi = 0.0
            for ((j, f) in filters.withIndex()) {
                val nr = f.b0 + f.b1 * zr + f.b2 * z2r
                val ni = f.b1 * zi + f.b2 * z2i
                val dr = 1 + f.a1 * zr + f.a2 * z2r
                val di = f.a1 * zi + f.a2 * z2i
                val den = dr * dr + di * di
                val hr = (nr * dr + ni * di) / den
                val hi = (ni * dr - nr * di) / den
                val r = pr * hr - pi * hi
                pi = pr * hi + pi * hr
                pr = r
                val magnitude = hypot(pr, pi)
                if (magnitude > peak[j]) peak[j] = magnitude
            }
        }
        val g = peak.lastOrNull() ?: 1.0
        val d = max(1.0, g / 4)
        var previousScale = 1.0
        var product = 1.0
        val words = mutableListOf<Int>()
        for ((j, f) in filters.withIndex()) {
            var m = max(abs(f.b0), max(abs(f.b1) / 2, abs(f.b2)))
            var norm = if (j == 0) m * 1.19 * d else m
            if (peak[j] * previousScale / norm > 4) {
                m = max(1.0, m)
                norm = if (j == 0) m * 1.19 * d else m
            }
            product *= norm
            previousScale /= norm
            words += quantise(f.b0 / norm, 23) shl 8
            words += quantise(f.b1 / norm, 22) shl 8
            words += quantise(f.b2 / norm, 23) shl 8
            words += quantise(f.a1, 22) shl 8
            words += quantise(f.a2, 23) shl 8
        }
        words += quantise(product * min(1.0, 1 / g), 18) shl 8
        val out = ArrayList<Byte>()
        fun le16(v: Int) {
            out += (v and 0xFF).toByte()
            out += ((v shr 8) and 0xFF).toByte()
        }
        le16(filters.size)
        // Each 32-bit value goes out upper half first, lower half second, each half little-endian.
        for (w in words) {
            le16((w shr 16) and 0xFFFF)
            le16(w and 0xFFFF)
        }
        return out.toByteArray()
    }

    /** The container: the element count, two zero bytes, then for each rate its id, its count of 16-bit words and the element's words. */
    fun container(bands: List<Band>): ByteArray {
        val out = ArrayList<Byte>()
        fun le16(v: Int) {
            out += (v and 0xFF).toByte()
            out += ((v shr 8) and 0xFF).toByte()
        }
        le16(RATES.size)
        out += 0
        out += 0
        for ((i, fs) in RATES.withIndex()) {
            val element = element(bands, fs)
            le16(ELEMENT_IDS[i])
            le16(element.size / 2)
            for (b in element) out += b
        }
        return out.toByteArray()
    }

    /** The 64-byte bodies of command 6: a sequence byte from 0 and up to 63 container bytes, the last zero-padded. */
    fun chunks(container: ByteArray): List<ByteArray> =
        (0 until (container.size + 62) / 63).map { i ->
            val body = ByteArray(64)
            body[0] = i.toByte()
            val from = i * 63
            container.copyInto(body, 1, from, min(from + 63, container.size))
            body
        }

    /** The body of command 7: start 0, end count-1, the pre-gain times 60, and the seven-byte records (the app truncates Q times 4096 and gain times 60 to whole numbers). */
    fun uiData(bands: List<Band>, preGainDb: Double): ByteArray {
        val out = ByteArray(bands.size * 7 + 4)
        out[1] = (bands.size - 1).toByte()
        fun be16(v: Int, at: Int) {
            out[at] = ((v shr 8) and 0xFF).toByte()
            out[at + 1] = (v and 0xFF).toByte()
        }
        be16((preGainDb * 60).toInt(), 2)
        for ((i, b) in bands.withIndex()) {
            val o = 4 + i * 7
            be16(b.hz.toInt(), o)
            be16((b.q * 4096).toInt(), o + 2)
            out[o + 4] = b.filter.toByte()
            be16((b.gainDb * 60).toInt(), o + 5)
        }
        return out
    }
}
