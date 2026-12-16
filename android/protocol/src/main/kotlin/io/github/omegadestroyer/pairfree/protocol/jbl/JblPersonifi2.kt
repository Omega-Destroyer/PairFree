package io.github.omegadestroyer.pairfree.protocol.jbl

/**
 * PersoniFi 2.0's own curve (docs/jbl/PROTOCOL.md section 4.14), for the eight models whose wizard is JBL Headphones 5.37.10's `uj/k.java` and not `sk/q.java`. A port of what
 * the app does in Kotlin: `HearingTestBandProvider` (`gj/b.java`), `HearingTestBandComputation` (`gj/a.java`) with its tables (`fj/b.java`), and the closing step `k2` of the
 * wizard. It does not call the native library the 3.0 curve uses ([JblPersonifi]). The result is eighteen bands in the one equalizer, the left ear's nine and then the right's, both
 * ears' master gain 0.
 */
public object JblPersonifi2 {
    /** The tones of the test, in the order the wizard plays them (`uj.k.f50526k0`): each ear low to high. */
    public val TEST_FREQS: List<Int> = listOf(250, 500, 1000, 2000, 4000, 6000, 8000, 10000, 12000)

    /** The reference each level is compared against (`fj.b.v`) and the Q of each band (`fj.b.u`), by frequency in [TEST_FREQS]'s order. */
    private val REF = floatArrayOf(20f, 10f, 10f, 15f, 10f, 20f, 20f, 10f, 5f)
    private val Q = floatArrayOf(1f, 2f, 2f, 2f, 3f, 4f, 5f, 6f, 1f)

    private const val SLOPE = 0.6f
    private const val MAX_GAIN = 9f
    private const val SHELF_HZ = 8000
    private const val SHELF_GAIN = 2f

    /**
     * The curve for a test: each ear's level in dB by frequency ([JblPersonifi.levelDb] gives them). A level below 0 counts as 0 (`HearingTestResultCalculation.a`); a frequency
     * missing from an ear leaves that band out, as the app's map does.
     */
    public fun curve(left: Map<Int, Float>, right: Map<Int, Float>): JblPersonifi.Curve {
        val l = left.mapValues { maxOf(it.value, 0f) }
        val r = right.mapValues { maxOf(it.value, 0f) }
        // The smallest margin over the reference across both ears, never below 0 (`HearingTestBandProvider.a`).
        var minLoss = 100f
        for (m in listOf(l, r)) for ((hz, v) in m) minLoss = minOf(minLoss, v - ref(hz))
        if (minLoss < 0f) minLoss = 0f
        val leftBands = bands(l, minLoss)
        val bands = (leftBands + bands(r, minLoss)).toMutableList()
        // The wizard's closing step (`uj.k.k2`): with no gain anywhere the 8 kHz shelf of each ear is set again, and the 250 Hz band of each ear never has any.
        if (bands.size > 15 && bands.all { it.gain == 0f }) {
            for (i in listOf(6, 15)) bands[i] = Band(2, 2f, bands[i].freq, 1f)
        }
        for (i in listOf(0, 9)) if (i < bands.size) bands[i] = bands[i].let { Band(it.type, 0f, it.freq, it.q) }
        val n = leftBands.size
        return JblPersonifi.Curve(0.0, bands.take(n).map { it.toBand() }, bands.drop(n).map { it.toBand() })
    }

    private class Band(val type: Int, val gain: Float, val freq: Int, val q: Float) {
        fun toBand() = JblPersonifi.Band(type, gain.toDouble(), freq.toDouble(), q.toDouble())
    }

    private fun ref(hz: Int): Float = REF[TEST_FREQS.indexOf(hz)]

    /** One ear's bands (`HearingTestBandComputation.a`), in the order of [TEST_FREQS]. */
    private fun bands(levels: Map<Int, Float>, minLoss: Float): List<Band> {
        val out = ArrayList<Band>()
        for (hz in TEST_FREQS) {
            val level = levels[hz] ?: continue
            val i = TEST_FREQS.indexOf(hz)
            // 6 kHz and 8 kHz are not reduced by the smallest margin.
            var v = (level - REF[i]) - minLoss
            if (hz == 6000 || hz == 8000) v = level - REF[i]
            val raw = v * SLOPE
            val gain = minOf(maxOf(raw, 0f), MAX_GAIN)
            val type = if (hz == 250) 0 else if (hz == 12000) 2 else 1
            out += Band(type, gain, hz, Q[i])
        }
        // With no gain anywhere, or no band, the 8 kHz band is a gentle shelf (or one is added).
        if (out.none { it.gain > 0f }) {
            val shelf = Band(2, SHELF_GAIN, SHELF_HZ, 1f)
            val at = out.indexOfFirst { it.freq == SHELF_HZ }
            if (at >= 0) out[at] = shelf else out += shelf
        }
        return out
    }
}
