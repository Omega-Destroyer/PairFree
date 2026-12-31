package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.protocol.vivo.VivoWire
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What Edifier's and vivo's specs make of a paired device. */
class EdifierVivoSpecTest {
    private val address = "00:11:22:33:44:55"

    /** Issue #564: the earbuds report the brand before the catalogue's model name. */
    @Test
    fun edifierModelIsFoundWithTheBrandInFront() {
        assertEquals("X2s", EdifierSpec.paired(address, "EDIFIER X2s", emptyList())?.model)
        assertEquals("X2s", EdifierSpec.paired(address, "X2s", emptyList())?.model)
    }

    /** Issue #548: the app's GAIA service, not the standard serial port. */
    @Test
    fun vivoOpensItsOwnService() {
        assertEquals(VivoWire.SPP_SERVICE, VivoSpec.paired(address, "iQOO Buds", emptyList())?.service)
    }
}
