package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeqBand

/**
 * The payloads of TOZO's equalizer writes, as the app builds them (`EqSynthesisUtils`, `FunctionViewModel.compileArray`): gains in tenths of a dB, the bands at the
 * app's base frequencies, and on the earbuds with an Airoha chip the coefficients of Airoha's PEQ library as well (docs/tozo/PROTOCOL.md section 7).
 */
public object TozoEq {
    public val BASE_HZ: List<Int> get() = TozoTables.eq_base_freq
    public val BASE_Q_TENTHS: List<Int> get() = TozoTables.eq_base_q

    /** The 21 bytes of `100B`: ten gains and ten Qs as signed bytes of tenths, then the save flag. */
    public fun standard(gainsTenths: List<Int>, qTenths: List<Int> = BASE_Q_TENTHS, save: Boolean = true): ByteArray {
        require(gainsTenths.size == 10 && qTenths.size == 10)
        val out = ByteArray(21)
        for (i in 0 until 10) out[i] = gainsTenths[i].toByte()
        for (i in 0 until 10) out[10 + i] = qTenths[i].toByte()
        out[20] = if (save) 1 else 0
        return out
    }

    /** `100D` (and `1019` for the senior curve): the 21 bytes and the coefficients of every sample rate the chip takes, for a mark that is [fourRates] (the X1) or not. */
    public fun airoha(gainsTenths: List<Int>, qTenths: List<Int>, save: Boolean, fourRates: Boolean): ByteArray? {
        val rates = if (fourRates) TozoTables.x1_rates.zip(TozoTables.x1_rate_ids) else TozoTables.rates.zip(TozoTables.rate_ids)
        val bands = BASE_HZ.indices.map { i ->
            val hz = BASE_HZ[i].toDouble()
            // Airoha's library takes a band's width as the frequency over Q (the app: `NativePeq.setPeqPoint(0, i, f, gain, f / q)`).
            AirohaPeqBand(hz, gainsTenths[i] / 10.0, hz / (qTenths[i] / 10.0))
        }
        var container = byteArrayOf(rates.size.toByte(), 0, 0, 0)
        for ((rate, id) in rates) {
            val shorts = AirohaPeq.coefficients(rate.toDouble(), bands, 0.0, AirohaPeq.Library.PEQ).shorts ?: return null
            container += byteArrayOf(id.toByte(), 0, shorts.size.toByte(), (shorts.size shr 8).toByte())
            for (s in shorts) container += byteArrayOf(s.toByte(), (s.toInt() shr 8).toByte())
        }
        return standard(gainsTenths, qTenths, save) + container
    }

    /**
     * What `EqConvertAdapter.convertSet` swaps in for two marks on the Airoha SDK stack (the T10, mark 49, and the T6U, mark 64): their own band frequencies and Qs, and a gain added to each
     * of the user's; `convertGet` takes it off again. Every other mark's curve is the user's on the app's base bands.
     */
    public class StackExtra(public val hz: List<Int>, public val gainTenths: List<Int>, public val qTenths: List<Int>)

    public fun stackExtra(mark: String?): StackExtra? = when (mark) {
        "49" -> StackExtra(TozoTables.eq_extra_49_freq, TozoTables.eq_extra_49_gain, TozoTables.eq_extra_49_q)
        "64" -> StackExtra(TozoTables.eq_extra_64_freq, TozoTables.eq_extra_64_gain, TozoTables.eq_extra_64_q)
        else -> null
    }

    /** `1018`: the save flag, then each band's frequency (two bytes, little-endian), gain in tenths of a dB and Q as a byte. */
    public fun senior(freqs: List<Int>, gainsTenths: List<Int>, q: List<Int>, save: Boolean = true): ByteArray {
        var out = byteArrayOf(if (save) 1 else 0)
        for (i in freqs.indices) {
            out += byteArrayOf(freqs[i].coerceIn(0, 65535).toByte(), (freqs[i].coerceIn(0, 65535) shr 8).toByte(), gainsTenths[i].coerceIn(-128, 127).toByte(), q[i].coerceIn(0, 255).toByte())
        }
        return out
    }
}
