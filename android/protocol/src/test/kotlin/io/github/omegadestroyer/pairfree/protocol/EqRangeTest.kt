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

/** A Moondrop product whose catalogue entry has a gain range uses it; the others keep their route's default. */
class MoondropCatalogueRangeTest {
    private fun model(name: String) = io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropModels.ALL.first { it.name == name }

    @org.junit.jupiter.api.Test
    fun theCataloguesRangeReplacesTheRoutesDefault() {
        val xiang = io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropSession(model("MOONDROP XIANGXIANG")).bandEq
        org.junit.jupiter.api.Assertions.assertEquals(12, xiang.eqRangeDb)
        org.junit.jupiter.api.Assertions.assertEquals(5, xiang.eqHighestDb)
        val rose = io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropSpvSession(model("BLUE ROSE")).bandEq
        org.junit.jupiter.api.Assertions.assertEquals(-15, rose.eqLowestDb)
        org.junit.jupiter.api.Assertions.assertEquals(12, rose.eqHighestDb)
        val other = io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropSession(model("Space Travel 2")).bandEq
        org.junit.jupiter.api.Assertions.assertEquals(-12, other.eqLowestDb)
        org.junit.jupiter.api.Assertions.assertEquals(3, other.eqHighestDb)
    }
}
