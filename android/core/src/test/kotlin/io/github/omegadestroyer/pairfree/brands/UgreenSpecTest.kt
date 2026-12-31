package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class UgreenSpecTest {
    private fun paired(name: String) = Paired(address = "AA:BB:CC:DD:EE:FF", name = name, brand = Brand.UGREEN)

    @Test
    fun legacyOverEarModelsUseTheHeadphoneForm() {
        assertEquals(Form.HEADPHONES, UgreenSpec.model(paired("UGREEN Studio Max2"), EarbudState()).form)
        assertEquals(Form.EARBUDS, UgreenSpec.model(paired("UGREEN HiTune T3 Pro"), EarbudState()).form)
    }
}
