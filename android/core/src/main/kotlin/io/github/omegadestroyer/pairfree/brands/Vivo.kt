package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.vivo.VivoModel
import io.github.omegadestroyer.pairfree.protocol.vivo.VivoModels
import io.github.omegadestroyer.pairfree.protocol.vivo.VivoSession
import io.github.omegadestroyer.pairfree.protocol.vivo.VivoWire

/**
 * vivo and iQOO (and JOVI-branded) TWS earbuds, from com.vivo.vivotws 2.2.41.9 (docs/vivo/PROTOCOL.md). Recognised by the model names of tws_config.json and,
 * as a fallback, by the brand word ("vivo", "iQOO", "JOVI Buds"/"JOVI Headphones"), so a product the table lacks still gets the shared settings its GAIA reads
 * answer. Not tried on any device.
 */
object VivoSpec : BrandSpec(Brand.VIVO) {
    override val officialApp = "vivo TWS"

    /** The words and confirmations of the brand's rows: data/vivo/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.VivoRows.data

    override val offersRecording: Boolean get() = false

    private fun product(device: Paired): VivoModel? = VivoModels.ALL.firstOrNull { it.name == device.model } ?: VivoModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = VivoModels.fromName(name)
        if (known == null && !BRAND_WORDS.any { name.contains(it, ignoreCase = true) }) return null
        return Paired(address, name, brand, VivoWire.SPP_SERVICE, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val p = product(device)
        val form = if (p?.kind == "headphones") Form.HEADPHONES else Form.EARBUDS
        return Model("VIVO", p?.names ?: listOf(device.name), "VIVO", form = form)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = VivoDriver(host, product(device))

    private val BRAND_WORDS = listOf("vivo", "iQOO", "JOVI")
}

private class VivoDriver(host: DriverHost, private val product: VivoModel?) : TalkDriver<ByteArray, VivoSession>(host) {
    override fun talk(opened: ControlLink): VivoSession = VivoSession(product)
}
