package io.github.omegadestroyer.pairfree.protocol

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The equalizer's gain range as the vendor's app gives it: symmetric unless the earbuds' own app is not (Dell, Moondrop, Cambridge Audio). */
class EqRangeTest {
    private class Plain : BandEq {
        override val eqBandsHz: List<Int> = listOf(100, 1000)
        override val eqRangeDb: Int = 6
        override val eqPresetNames: List<String> = emptyList()
        override fun eqPresetFrames(name: String): List<ByteArray>? = null
        override val eqReport: BandEqReport? = null
        override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = null
    }

    private class Asymmetric : BandEq {
        override val eqBandsHz: List<Int> = listOf(100, 1000)
        override val eqRangeDb: Int = 9
        override val eqHighestDb: Int = 3
        override val eqPresetNames: List<String> = emptyList()
        override fun eqPresetFrames(name: String): List<ByteArray>? = null
        override val eqReport: BandEqReport? = null
        override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = null
    }

    @Test
    fun aRangeIsSymmetricUnlessTheEarbudsSayOtherwise() {
        val plain = Plain().toLayout()
        assertEquals(-6, plain.userMinDb)
        assertEquals(6, plain.userMaxDb)
        val low = Asymmetric().toLayout()
        assertEquals(9, low.userRangeDb)
        assertEquals(-9, low.userMinDb)
        assertEquals(3, low.userMaxDb)
    }

    @Test
    fun theLayoutsOfOtherPlacesKeepTheirSymmetricRange() {
        val layout = EqLayout(command = 0, masterGainDb = 0.0, userRangeDb = 12, bands = emptyList())
        assertEquals(-12, layout.userMinDb)
        assertEquals(12, layout.userMaxDb)
    }
}
