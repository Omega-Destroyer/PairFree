package io.github.omegadestroyer.pairfree.bluetooth

import io.github.omegadestroyer.pairfree.brands.SonySpec
import io.github.omegadestroyer.pairfree.protocol.Identify
import io.github.omegadestroyer.pairfree.protocol.Maker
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

    // The reporter's two bonds of one WF-1000XM5 on a Galaxy S24 Ultra, verbatim from the saved connection reports of issue #128: the classic bond's
    // services from the 0.18.1 report and the LE bond's from the 0.23.1 failure report; both are typed "classic and LE" and named WF-1000XM5.
    private val reporterClassic = listOf(
        "00000000-deca-fade-deca-deafdecacaff",
        "00001108-0000-1000-8000-00805f9b34fb",
        "0000110b-0000-1000-8000-00805f9b34fb",
        "0000110e-0000-1000-8000-00805f9b34fb",
        "0000111e-0000-1000-8000-00805f9b34fb",
        "00001124-0000-1000-8000-00805f9b34fb",
        "0000180f-0000-1000-8000-00805f9b34fb",
        "00001844-0000-1000-8000-00805f9b34fb",
        "00001846-0000-1000-8000-00805f9b34fb",
        "0000184e-0000-1000-8000-00805f9b34fb",
        "0000184f-0000-1000-8000-00805f9b34fb",
        "109b862f-50e3-45cc-8ea1-ac62de4846d1",
        "2573f2dd-a2f8-486c-8476-a63734909acb",
        "443cce33-e85d-4b85-8d53-6e319ede53ae",
        "45c93e07-d90d-4b93-a9db-91e5dd734e35",
        "81c2e72a-0591-443e-a1ff-05f988593351",
        "8901dfa8-5c7e-4d8f-9f0c-c2b70683f5f0",
        "931c7e8a-540f-4686-b798-e8df0a2ad9f7",
        "956c7b26-d49a-4ba8-b03f-b17d393cb6e2",
        "9b26d8c0-a8ed-440b-95b0-c4714a518bcc",
        "df21fe2c-2515-4fdb-8886-f12c4d67927c",
        "f76acb00-7cab-495f-bb1a-e664598fd77f",
        "f7a96061-a1b3-40de-aff0-e78ec45a151e",
        "f8d1fbe4-7966-4334-8024-ff96c9330e15",
    )
    private val reporterLe = listOf(
        "0000180f-0000-1000-8000-00805f9b34fb",
        "00001844-0000-1000-8000-00805f9b34fb",
        "00001846-0000-1000-8000-00805f9b34fb",
        "0000184e-0000-1000-8000-00805f9b34fb",
        "0000184f-0000-1000-8000-00805f9b34fb",
    )

    @Test
    fun theReportersWf1000Xm5BondsLeaveOneEntryWhenAndroidCallsBothDual() {
        // Both bonds are named WF-1000XM5 and Android types both "classic and LE": Identify and SonySpec take both as Sony's set 2 WF-1000XM5.
        assertEquals(Maker.SONY, Identify.maker("WF-1000XM5", reporterClassic))
        assertEquals(Maker.SONY, Identify.maker("WF-1000XM5", reporterLe))
        val classic = SonySpec.paired("AA:BB:CC:DD:EE:01", "WF-1000XM5", reporterClassic)!!
        val le = SonySpec.paired("AA:BB:CC:DD:EE:02", "WF-1000XM5", reporterLe)!!
        assertEquals(classic.copy(address = le.address), le)
        val bonds = listOf(Bond(classic, isLeSide(false, reporterClassic)), Bond(le, isLeSide(false, reporterLe)))
        assertEquals(listOf(false, true), bonds.map { it.leOnly })
        assertEquals(listOf(classic.address), bonds.withoutLeTwins().map { it.address })
    }

    @Test
    fun twoWf1000Xm5BondsStayWhenAndroidLeavesNeitherOrBothLookingLikeTheLeSide() {
        // The classic bond without any classic audio profile (or typed LE) looks like the LE side too, so withoutLeTwins has no classic twin to keep and drops neither.
        val classicNoProfiles = reporterClassic.filterNot { it.substring(4, 8).lowercase() in setOf("1108", "110b", "110e", "111e") }
        assertEquals(true, isLeSide(false, classicNoProfiles))
        val bothLeLooking = listOf(
            bond("A", "WF-1000XM5", leOnly = isLeSide(false, classicNoProfiles)),
            bond("B", "WF-1000XM5", leOnly = isLeSide(false, reporterLe)),
        )
        assertEquals(listOf("A", "B"), bothLeLooking.withoutLeTwins().map { it.address })
        // The LE bond whose UUIDs are not cached (or that lists a classic profile) is not the LE side, so both bonds stay.
        assertEquals(false, isLeSide(false, emptyList()))
        assertEquals(false, isLeSide(false, reporterLe + u("110b")))
        val neitherLeLooking = listOf(
            bond("A", "WF-1000XM5", leOnly = isLeSide(false, reporterClassic)),
            bond("B", "WF-1000XM5", leOnly = isLeSide(false, emptyList())),
        )
        assertEquals(listOf("A", "B"), neitherLeLooking.withoutLeTwins().map { it.address })
    }
}
