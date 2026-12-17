package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The notification's, widget's and tile's noise buttons need the brand's noise choices (issue #416: a Nord Buds 4 Pro's did nothing). */
class OneplusNoiseChoicesTest {
    @Test
    fun nordBuds4ProCyclesOffNoiseCancellingTransparency() {
        val device = Paired("00:00:00:00:00:00", "OnePlus Nord Buds 4 Pro", Brand.ONEPLUS, null, "066814")
        val choices = OneplusSpec.noiseOffline(device)
        assertEquals(listOf("off", "anc", "transparency"), choices?.map { it.mode })
    }
}
