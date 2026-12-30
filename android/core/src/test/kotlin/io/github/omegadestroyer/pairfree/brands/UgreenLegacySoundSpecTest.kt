package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.rows.Rows
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** UGREEN's legacy JieLi sound controls: the Sound tab gate and the words of the hardware-probed rows. */
class UgreenLegacySoundSpecTest {
    @Test
    fun theLegacyJieliModelsKeepTheSoundTabAndRealtekStillDoesNot() {
        val max2 = UgreenSpec.paired("AA:BB:CC:DD:EE:FF", "UGREEN Studio Max2", emptyList())!!
        assertTrue(UgreenSpec.mayHaveEq(max2))
        val s7 = UgreenSpec.paired("AA:BB:CC:DD:EE:FF", "UGREEN HiTune S7", emptyList())!!
        assertFalse(UgreenSpec.mayHaveEq(s7))
        val current = Paired("AA:BB:CC:DD:EE:FF", "UGREEN Studio Max8", Brand.UGREEN)
        assertTrue(UgreenSpec.mayHaveEq(current))
    }

    @Test
    fun theButtonRowsResolveToTheGeneratedStrings() {
        val words = Rows.words
        assertEquals("setting_ugreen_jieli_key_1_single", words.title("ugreen_jieli_key_1_single")?.name)
        assertEquals(listOf("setting_ugreen_o_jieli_key_answer"), words.option("ugreen_jieli_key_1_single", "answer")?.map { it.name })
        assertEquals(listOf("setting_ugreen_o_key_redial"), words.option("ugreen_jieli_key_1_single", "call_back")?.map { it.name })
        assertEquals(listOf("setting_ugreen_o_jieli_key_take_photo"), words.option("ugreen_jieli_key_2_long", "take_photo")?.map { it.name })
        assertEquals("setting_ugreen_group_physical_keys", words.group("ugreen_physical_keys")?.name)
    }
}
