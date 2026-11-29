package io.github.omegadestroyer.pairfree.protocol.airoha

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The frequencies and Qs a user may now choose (EqTuning) on Airoha's chips: the library must accept every one, and its coefficients must be numbers,
 * since a refused curve sends nothing and the earbuds keep what the coefficients say.
 */
class AirohaPeqTuningTest {
    @Test
    fun everyBandTheScreenAllowsGivesCoefficients() {
        for (library in AirohaPeq.Library.entries) {
            for (fs in listOf(44100.0, 48000.0, 88200.0, 96000.0)) {
                for (hz in listOf(20.0, 21.0, 100.0, 1000.0, 10_000.0, 19_999.0, 20_000.0)) {
                    for (q in listOf(0.1, 0.5, 1.0, 5.0, 10.0)) {
                        for (gain in listOf(-12.0, 0.0, 12.0)) {
                            val width = if (library == AirohaPeq.Library.SERIALIZE) q else hz / q
                            val r = AirohaPeq.coefficients(fs, listOf(AirohaPeqBand(hz, gain, width)), 0.0, library)
                            assertEquals(0, r.code, "$library $fs Hz: $hz Hz, Q $q, $gain dB")
                            assertTrue(r.shorts!!.isNotEmpty())
                            assertTrue(AirohaPeq.peakDb(listOf(AirohaPeqBand(hz, gain, width)), 0.0, library).isFinite())
                        }
                    }
                }
            }
        }
    }
}
