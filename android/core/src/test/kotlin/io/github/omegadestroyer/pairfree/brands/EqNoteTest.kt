package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.RecordedBrand
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The note that asks for a recording is only for brands whose Sound tab has the button and whose frames the recorder knows. */
class EqNoteTest {
    @Test
    fun onlyBrandsTheRecorderKnowsHaveTheButton() {
        val offering = Brands.ALL.filter { it.offersRecording }.map { it.brand }.toSet()
        assertEquals(setOf(Brand.SOUNDPEATS) + RecordedBrand.entries.map { Brand.valueOf(it.name) }, offering)
    }

    @Test
    fun onlyBrandsTheRecorderKnowsAskForARecording() {
        val asking = Brands.ALL.filter { it.eqNote(Paired("02:00:00:00:00:01", "", it.brand)) in setOf(EqNote.UNAVAILABLE, EqNote.SOUNDPEATS) }.map { it.brand }
        assertEquals(listOf(Brand.SOUNDPEATS, Brand.SAMSUNG), asking)
    }

    @Test
    fun theOthersOnlySayThereIsNoEqualizer() {
        for (brand in listOf(Brand.HONOR, Brand.HUAWEI, Brand.XIAOMI, Brand.BASEUS)) {
            assertEquals(EqNote.NONE, Brands[brand].eqNote(Paired("02:00:00:00:00:01", "", brand)), brand.name)
        }
    }
}
