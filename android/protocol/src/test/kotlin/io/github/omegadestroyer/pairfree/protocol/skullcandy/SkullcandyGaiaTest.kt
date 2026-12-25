package io.github.omegadestroyer.pairfree.protocol.skullcandy

import io.github.omegadestroyer.pairfree.protocol.Command
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Crusher ANC, Crusher Evo and Crusher 540 Active over Qualcomm's GAIA (docs/skullcandy/PROTOCOL.md section 17, read from Skullcandy 5.0.6). */
class SkullcandyGaiaTest {
    private fun hex(b: ByteArray) = b.joinToString(" ") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
    private fun talk(name: String) = SkullcandyGaiaTalk(SkullcandyModels.leFromName(name)!!)

    @Test
    fun theFramesAreTheAppsOwn() {
        assertEquals("00 0A 02 94", hex(SkullcandyGaia.frame(SkullcandyGaia.EQ_GET)))
        assertEquals("00 0A 02 14 02", hex(SkullcandyGaia.frame(SkullcandyGaia.EQ_SET, 2)))
    }

    @Test
    fun theThreeCrusherModelsAreGaiaAndTheOthersCChip() {
        val gaia = SkullcandyProducts.ALL.filter { it.usesGaia }
        assertEquals(setOf("Crusher ANC", "Crusher Evo", "Crusher 540 Active"), gaia.map { it.name }.toSet())
        val cchip = SkullcandyProducts.ALL.filter { it.usesCChip }
        assertEquals(setOf("Indy Fuel", "Indy Evo", "Push Ultra"), cchip.map { it.name }.toSet())
    }

    @Test
    fun aReplyWithOrWithoutAStatusByteGivesTheValue() {
        // the response bit of the command word is cleared; the app reads the payload's second byte, after Qualcomm's status
        val withStatus = SkullcandyGaia.parse(byteArrayOf(0x00, 0x0A, 0x82.toByte(), 0x94.toByte(), 0x00, 0x01))!!
        assertEquals(SkullcandyGaia.EQ_GET, withStatus.command)
        assertEquals(1, withStatus.value)
        val without = SkullcandyGaia.parse(byteArrayOf(0x00, 0x0A, 0x02, 0x94.toByte(), 0x02))!!
        assertEquals(2, without.value)
        // another vendor's frame, a short one and the battery's single byte are not GAIA replies
        assertNull(SkullcandyGaia.parse(byteArrayOf(0x00, 0x0B, 0x02, 0x94.toByte(), 1)))
        assertNull(SkullcandyGaia.parse(byteArrayOf(0x00, 0x0A, 0x02)))
        assertNull(SkullcandyGaia.parse(byteArrayOf(55)))
    }

    @Test
    fun theEvoReadsAndSetsThePresetsAndTakesTheBatteryFromTheLevelByte() {
        val t = talk("Crusher Evo")
        assertTrue(t.hasEq)
        assertEquals(listOf("00 0A 02 94"), t.start().map { hex(it) })
        assertEquals(listOf("Music" to 0, "Podcast" to 1, "Movie" to 2), t.eqPresets)
        t.feed(byteArrayOf(80))
        assertEquals(80, t.state.number(Command.BATTERY_LEFT))
        t.feed(byteArrayOf(0x00, 0x0A, 0x82.toByte(), 0x94.toByte(), 0x00, 0x01))
        assertEquals("Podcast", t.eqPresetName)
        // a value no preset has is ignored, and so is a level over 100
        t.feed(byteArrayOf(0x00, 0x0A, 0x82.toByte(), 0x94.toByte(), 0x00, 0x09))
        assertEquals("Podcast", t.eqPresetName)
        t.feed(byteArrayOf(120))
        assertEquals(80, t.state.number(Command.BATTERY_LEFT))
        assertEquals(listOf("00 0A 02 14 02"), t.eqPreset("Movie")!!.map { hex(it) })
        assertNull(t.eqPreset("Rock"))
    }

    @Test
    fun theCrusherAncAsksNothingAndOnlyTheTwoFramesGoOut() {
        val anc = talk("Crusher ANC")
        assertFalse(anc.hasEq)
        assertTrue(anc.start().isEmpty())
        assertTrue(anc.eqPresets.isEmpty())
        val evo = talk("Crusher Evo")
        assertTrue(evo.allowed(SkullcandyGaia.frame(SkullcandyGaia.EQ_GET)))
        assertTrue(evo.allowed(SkullcandyGaia.frame(SkullcandyGaia.EQ_SET, 2)))
        assertFalse(evo.allowed(SkullcandyGaia.frame(SkullcandyGaia.EQ_SET, 3)), "no such preset on the Evo")
        assertFalse(evo.allowed(SkullcandyGaia.frame(0x0A01, 1)), "noise cancelling is not on the Evo")
        assertFalse(evo.allowed(SkullcandyGaia.frame(0x021A, 0, 0, 0, 0, 0)), "custom bands are not on the Evo")
        assertFalse(anc.allowed(SkullcandyGaia.frame(SkullcandyGaia.EQ_GET)))
    }
}
