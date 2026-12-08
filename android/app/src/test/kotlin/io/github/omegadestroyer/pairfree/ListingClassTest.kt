package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.brands.Brands
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Which of Android's device classes lets a recognised pair be listed, for every brand. Many earbuds come with no class, the uncategorised class
 * 0x1F00 or the miscellaneous 0x0000 (issues #169, #172, #190, #202, #229, #231, #285); a phone, a computer, a wearable (the Galaxy Fit3 of issue
 * #195 is 0x0704) or a peripheral is not an earbud whatever its name.
 */
class ListingClassTest {
    private val audio = 0x0400
    private val uncategorised = 0x1F00
    private val misc = 0x0000

    @Test fun everyBrandListsAudio() {
        for (spec in Brands.ALL) assertTrue(spec.listedForClass(audio), spec.brand.name)
    }

    @Test fun everyBrandListsAMissingUncategorisedOrMiscellaneousClass() {
        for (spec in Brands.ALL) for (c in listOf(null, uncategorised, misc)) assertTrue(spec.listedForClass(c), "${spec.brand.name} class $c")
    }

    @Test fun noBrandListsAPhoneAComputerAWearableOrAPeripheral() {
        for (spec in Brands.ALL) for (c in listOf(0x0100, 0x0200, 0x0500, 0x0700)) assertFalse(spec.listedForClass(c), "${spec.brand.name} class 0x${c.toString(16)}")
    }
}
