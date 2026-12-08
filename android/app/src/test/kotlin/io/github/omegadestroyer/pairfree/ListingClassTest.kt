package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.brands.Brands
import io.github.omegadestroyer.pairfree.brands.FairbudsSpec
import io.github.omegadestroyer.pairfree.brands.JblSpec
import io.github.omegadestroyer.pairfree.brands.NothingSpec
import io.github.omegadestroyer.pairfree.brands.QcySpec
import io.github.omegadestroyer.pairfree.brands.SonySpec
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Which of Android's device classes lets a recognised pair be listed (issue #172: a CMF Buds Pro 2 came with 0x0000). */
class ListingClassTest {
    private val audio = 0x0400
    private val uncategorised = 0x1F00
    private val misc = 0x0000
    private val phone = 0x0200

    @Test fun audioIsAlwaysListed() {
        for (spec in Brands.ALL) assertTrue(spec.listedForClass(audio), spec.brand.name)
    }

    @Test fun nothingAcceptsAMissingUncategorisedOrMiscellaneousClass() {
        for (c in listOf(null, uncategorised, misc)) assertTrue(NothingSpec.listedForClass(c), "class $c")
        assertFalse(NothingSpec.listedForClass(phone))
    }

    @Test fun fairbudsKeepsAcceptingThem() {
        for (c in listOf(null, uncategorised, misc)) assertTrue(FairbudsSpec.listedForClass(c), "class $c")
    }

    @Test fun qcyAcceptsThemToo() {
        // Issue #190: a QCY MeloBuds N65 pairs with 0x1F00.
        for (c in listOf(null, uncategorised, misc)) assertTrue(QcySpec.listedForClass(c), "class $c")
        assertFalse(QcySpec.listedForClass(phone))
    }

    @Test fun sonyAcceptsThemToo() {
        // Issue #202: a WF-C500 pairs with 0x1F00 on a Xiaomi phone running Android 16.
        for (c in listOf(null, uncategorised, misc)) assertTrue(SonySpec.listedForClass(c), "class $c")
        assertFalse(SonySpec.listedForClass(phone))
    }

    @Test fun jblAcceptsThemToo() {
        // Issue #229: a JBL TUNE BUDS pairs with 0x0000.
        for (c in listOf(null, uncategorised, misc)) assertTrue(JblSpec.listedForClass(c), "class $c")
        assertFalse(JblSpec.listedForClass(phone))
    }

    @Test fun aBrandWithoutTheFlagStillNeedsAudio() {
        val spec = Brands.ALL.first { !it.matchesWithoutAudioClass }
        assertFalse(spec.listedForClass(misc), spec.brand.name)
        assertFalse(spec.listedForClass(null), spec.brand.name)
    }
}
