package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Only the SOUNDPEATS driver turns noise control off for the fit test, so only its models may have the screen say so. */
class FitTestNoiseTest {
    private fun keeps(brand: Brand, name: String, model: String? = null): Boolean? =
        modelOf(Paired("02:00:00:00:00:01", name, brand, model = model), EarbudState(emptyMap()))?.fitKeepsAnc

    @Test
    fun noiseControlStaysOnForTheOtherBrands() {
        val models = listOf(
            Brand.ONEPLUS to "OnePlus Buds Pro", Brand.NOTHING to "Nothing Ear (2)", Brand.PIXEL to "Pixel Buds Pro",
            Brand.QCY to "QCY MeloBuds N70", Brand.BOSE to "Bose QC Ultra Earbuds", Brand.TECHNICS to "EAH-AZ80", Brand.HUAWEI to "HUAWEI FreeBuds Pro 3",
            Brand.HONOR to "HONOR Earbuds 3 Pro", Brand.TOZO to "TOZO NC9", Brand.XIAOMI to "Xiaomi Buds 4 Pro", Brand.MOTOROLA to "moto buds+",
            Brand.JABRA to "Jabra Elite 10", Brand.SKULLCANDY to "Skullcandy Method 360 ANC",
        )
        for ((brand, name) in models) assertEquals(true, keeps(brand, name), name)
        assertEquals(true, keeps(Brand.SAMSUNG, "Galaxy Buds2 Pro", "SM-R510"))
        assertEquals(true, keeps(Brand.SOUNDCORE, "soundcore Liberty 2 Pro", "A3951"))
    }

    @Test
    fun soundpeatsTurnsItOffUnlessTheModelSaysOtherwise() {
        assertEquals(false, keeps(Brand.SOUNDPEATS, "SOUNDPEATS H3"))
        assertEquals(true, keeps(Brand.SOUNDPEATS, "SOUNDPEATS Air6 Pro"))
    }
}
