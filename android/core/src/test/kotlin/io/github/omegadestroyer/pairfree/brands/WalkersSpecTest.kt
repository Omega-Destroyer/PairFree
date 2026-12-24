package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.eq.TextStore
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.walkers.WalkersPreset
import io.github.omegadestroyer.pairfree.rows.Rows
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Walker's spec: which paired devices it takes, the channel presets kept on this device and the confirmation before a change of mode. */
class WalkersSpecTest {
    private class Memory : TextStore {
        val values = HashMap<String, String>()
        override fun get(key: String): String? = values[key]
        override fun put(key: String, value: String) {
            values[key] = value
        }
    }

    @AfterEach
    fun forget() {
        WalkersPresets.store = null
    }

    @Test
    fun presetsAreKeptReplacedAndRemoved() {
        assertTrue(WalkersPresets.list().isEmpty())
        WalkersPresets.store = Memory()
        WalkersPresets.save(WalkersPreset("Range \"A\"", 3, 12, 0))
        WalkersPresets.save(WalkersPreset("Home", 1, 0, 0))
        WalkersPresets.save(WalkersPreset("Range \"A\"", 4, 12, 2))
        assertEquals(listOf(WalkersPreset("Home", 1, 0, 0), WalkersPreset("Range \"A\"", 4, 12, 2)), WalkersPresets.list())
        WalkersPresets.remove("Home")
        assertEquals(1, WalkersPresets.list().size)
    }

    @Test
    fun aBrokenStoreReadsAsNoPresets() {
        WalkersPresets.store = Memory().apply { values["walkers_channel_presets"] = "not json" }
        assertTrue(WalkersPresets.list().isEmpty())
    }

    @Test
    fun productsAreTakenByNameAndOthersByTheBrandWord() {
        val muff = WalkersSpec.paired("00", "Digital Razor BT 2.0", emptyList())!!
        assertEquals("RazorMuff", muff.model)
        assertTrue(WalkersSpec.needsScan(muff))
        assertEquals(Form.HEADPHONES, WalkersSpec.model(muff, EarbudState()).form)
        val gaia = WalkersSpec.paired("00", "Razor XV 3.0", emptyList())!!
        assertTrue(WalkersSpec.model(gaia, EarbudState()).wholeBattery)
        assertNull(gaia.service)
        val disrupter = WalkersSpec.paired("00", "Disrupter", emptyList())!!
        assertNotNull(disrupter.service)
        assertTrue(WalkersSpec.mayHaveEq(disrupter))
        assertNotNull(WalkersSpec.paired("00", "Walker's New Muff", emptyList()))
        assertNull(WalkersSpec.paired("00", "Some Headphones", emptyList()))
    }

    @Test
    fun aChangeOfTheDisruptersModeIsAskedFirstAndPresetNamesAreShownAsTyped() {
        val words = Rows.words
        assertTrue(words.confirmsChoice("walkers_ambient_mode"))
        assertEquals("setting_walkers_confirm_life", words.choiceConfirmBody("walkers_ambient_mode", "life_style")?.name)
        assertEquals("setting_walkers_confirm_max", words.choiceConfirmBody("walkers_ambient_mode", "max_protection")?.name)
        assertEquals(listOf("Range"), words.option("walkers_wt_preset", "Range")?.map { it.args.single() })
        assertEquals("setting_walkers_custom", words.option("walkers_wt_preset", "custom")?.single()?.name)
        assertTrue(words.confirmsAction("walkers_wt_delete", false))
    }
}
