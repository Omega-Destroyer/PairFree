package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.edifier.EdifierDevices
import io.github.omegadestroyer.pairfree.protocol.edifier.EdifierModel
import io.github.omegadestroyer.pairfree.protocol.edifier.EdifierModels
import io.github.omegadestroyer.pairfree.protocol.edifier.EdifierSession
import io.github.omegadestroyer.pairfree.protocol.edifier.EdifierWire

/**
 * Edifier (Edifier Connect, EC v8.5.8): a fixed classic-Bluetooth SPP service carries every model (SPPManager.kt's
 * sppUUID, confirmed identical in all 359 of the app's catalogue entries); a separate per-model BLE GATT path also
 * exists and is not used (needs-report, data/completeness.json edifier-ble-gatt). Recognised by the model names of
 * the app's own decrypted products_release.json catalogue and, as a fallback, by the brand word, so an unlisted
 * product still gets what its features offer. Not tried on any device.
 */
object EdifierSpec : BrandSpec(Brand.EDIFIER) {
    override val officialApp = "Edifier Connect"

    /** The words and confirmations of the brand's rows: data/edifier/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.EdifierRows.data

    override val offersRecording: Boolean get() = false

    private fun product(device: Paired): EdifierModel? = EdifierModels.ALL.firstOrNull { it.name == device.model } ?: EdifierModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = EdifierModels.fromName(name)
        if (known == null && !name.contains("Edifier", ignoreCase = true)) return null
        return Paired(address, name, brand, EdifierWire.SPP_UUID, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? {
        val p = product(device) ?: return null
        return Model(code = p.name, names = p.names, family = "EDIFIER", form = if (p.kind == "earbuds") Form.EARBUDS else Form.HEADPHONES)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver {
        val p = product(device)
        val isTws = p?.kind == "earbuds"
        val encrypted = p != null && EdifierDevices.isEncrypted(p.name)
        return EdifierDriver(host, p, isTws, encrypted)
    }
}

private class EdifierDriver(
    host: DriverHost,
    private val product: EdifierModel?,
    private val isTws: Boolean,
    private val encrypted: Boolean,
) : TalkDriver<ByteArray, EdifierSession>(host) {
    override fun talk(opened: ControlLink): EdifierSession = EdifierSession(isTws, encrypted)

    override fun report(info: ReportInfo): String? {
        val active = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Edifier")
            appendLine("Model:           ${product?.name ?: "unknown"}")
            appendLine("Kind:            ${product?.kind ?: "unknown"}")
            appendLine("V1 frame model:  ${product != null && EdifierDevices.isV1(product.name)}")
            appendLine("Battery:         ${active.state.batteryLeft ?: "unknown"}")
            appendLine("Shared values:   ${active.state.values.keys.joinToString()}")
            appendLine("Settings read:   ${active.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportApp(info)
        }
    }
}
