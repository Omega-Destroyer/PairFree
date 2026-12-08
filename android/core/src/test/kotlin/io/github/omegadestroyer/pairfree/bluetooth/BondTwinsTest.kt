package io.github.omegadestroyer.pairfree.bluetooth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BondTwinsTest {
    private fun bond(address: String, name: String, leOnly: Boolean, brand: Brand = Brand.SONY) = Bond(Paired(address, name, brand), leOnly)

    @Test
    fun anLeTwinOfAClassicBondUnderTheSameNameIsLeftOut() {
        val list = listOf(bond("A", "WF-1000XM5", leOnly = true), bond("B", "WF-1000XM5", leOnly = false)).withoutLeTwins()
        assertEquals(listOf("B"), list.map { it.address })
    }

    @Test
    fun anLeBondWithNoClassicTwinStays() {
        val list = listOf(bond("A", "INZONE Buds", leOnly = true), bond("B", "WF-1000XM5", leOnly = false)).withoutLeTwins()
        assertEquals(listOf("A", "B"), list.map { it.address })
    }

    @Test
    fun aClassicBondOfAnotherBrandUnderTheSameNameDoesNotHideAnLeBond() {
        val list = listOf(bond("A", "Buds", leOnly = true), bond("B", "Buds", leOnly = false, brand = Brand.JBL)).withoutLeTwins()
        assertEquals(listOf("A", "B"), list.map { it.address })
    }
}
