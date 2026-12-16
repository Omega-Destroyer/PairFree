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

    private fun u(short: String) = "0000$short-0000-1000-8000-00805f9b34fb"

    @Test
    fun aBondWithOnlyLeAudioServicesIsTheLeSideEvenWhenAndroidCallsItDual() {
        val le = listOf(u("1800"), u("1801"), u("1844"), u("1846"), u("184e"))
        val classic = listOf(u("110b"), u("110e"), u("111e"), "956C7B26-D49A-4BA8-B03F-B17D393CB6E2", u("1844"))
        assertEquals(true, isLeSide(false, le))
        assertEquals(false, isLeSide(false, classic))
        assertEquals(true, isLeSide(true, classic))
        assertEquals(false, isLeSide(false, emptyList()))
        val list = listOf(bond("A", "WF-1000XM5", leOnly = isLeSide(false, le)), bond("B", "WF-1000XM5", leOnly = isLeSide(false, classic))).withoutLeTwins()
        assertEquals(listOf("B"), list.map { it.address })
    }
}
