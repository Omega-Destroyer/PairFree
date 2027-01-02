package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.jabra.JabraLinkSession
import io.github.omegadestroyer.pairfree.protocol.jabra.JabraLinkWire
import io.github.omegadestroyer.pairfree.rows.Rows
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

/** The Link 390 dongle as a wired Jabra device. */
class JabraLinkSpecTest {
    private val dongle = Paired("usb:0b0e:1", JabraLinkWire.PRODUCT, Brand.JABRA, model = JabraLinkWire.PRODUCT, wired = true)

    @Test
    fun itIsAWiredDeviceWithItsOwnModel() {
        assertEquals(Form.HEADPHONES, JabraSpec.model(dongle, EarbudState())?.form)
        assertFalse(JabraSpec.needsScan(dongle))
    }

    @Test
    fun itsRowsHaveWords() {
        assertEquals("setting_jabra_link_group", Rows.words.group(JabraLinkSession.GROUP)?.name)
        for (key in listOf(JabraLinkSession.KEY_HEADSET, JabraLinkSession.KEY_HEADSET_FIRMWARE)) assertNotNull(Rows.words.title(key), key)
        assertEquals("setting_jabra_link_none", Rows.words.option(JabraLinkSession.KEY_HEADSET, "none")?.single()?.name)
        assertEquals("setting_jabra_link_unknown", Rows.words.option(JabraLinkSession.KEY_HEADSET, "unknown")?.single()?.name)
        assertEquals("Jabra Evolve2 55", Rows.words.option(JabraLinkSession.KEY_HEADSET, "Jabra Evolve2 55")?.single()?.let { it.args.firstOrNull() ?: it.name })
    }
}
