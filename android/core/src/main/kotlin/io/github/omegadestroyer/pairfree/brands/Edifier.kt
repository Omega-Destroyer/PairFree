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
 * Edifier (Edifier Connect, EC v8.5.8): a classic-Bluetooth SPP service (SPPManager.kt's sppUUID) carries most
 * models. 35 of the app's 231 published models have no classic SPP UUID in the app's own decrypted catalogue and
 * speak over their own per-model Bluetooth LE GATT service instead ([open], `ble` in data/edifier/commands.json's
 * model entries: each model's own `serviceUuid`/`readUuid`/`writeUuid` from the app's decrypted products_release.json,
 * `BLEManager.java`); the same EC/ED or V1 frame carries over unchanged (`protocolVersion` and `encryptionMethod` in
 * that catalogue match the classic models already built, confirmed per model), so this is a channel only, not a new
 * protocol, the same shape as Philips' BLE-only models. Three more catalogue entries (H180 Plus (Type C), H230P
 * Type-C, H1000 光年) have neither a classic nor a BLE service at all: they connect over USB-C only, not Bluetooth,
 * out of scope here. Recognised by the model names of the app's own decrypted products_release.json catalogue and,
 * as a fallback, by the brand word, so an unlisted product still gets what its features offer. Not tried on any
 * device.
 */
object EdifierSpec : BrandSpec(Brand.EDIFIER) {
    override val officialApp = "Edifier Connect"

    /** The words and confirmations of the brand's rows: data/edifier/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.EdifierRows.data

    override val offersRecording: Boolean get() = false

    private fun product(device: Paired): EdifierModel? = EdifierModels.ALL.firstOrNull { it.name == device.model } ?: fromName(device.name)

    /** The catalogue names a product without the brand ("X2s"); the earbuds report it with it ("EDIFIER X2s", issue #564). */
    private fun fromName(name: String): EdifierModel? =
        EdifierModels.fromName(name) ?: EdifierModels.fromName(name.trim().replaceFirst(BRAND_PREFIX, ""))

    private val BRAND_PREFIX = Regex("^edifier\\s+", RegexOption.IGNORE_CASE)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = fromName(name)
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
        val isV1 = p != null && EdifierDevices.isV1(p.name)
        return EdifierDriver(host, p, isTws, encrypted, isV1)
    }

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val p = product(device)
        if (p == null || p.bleService.isEmpty()) return super.open(env, device, driver)
        env.note("Edifier EC/ED frame over Bluetooth LE (${p.name})")
        val transport = env.transport
        // The app's command channel asks for no documented MTU of its own (only its OTA path names one, 500,
        // BLEManager.java's otaMTU); 247 is the usual BLE 4.2 Data Length Extension ceiling and comfortably over
        // every frame this brand's session sends.
        val spec = GattSpec(GattUuids(p.bleService, p.bleNotify, p.bleWrite, 247))
        val link = transport.gatt(transport.at(device.address), spec, env.linkLog)
        return env.hold(link).apply { connect() }
    }
}

private class EdifierDriver(
    host: DriverHost,
    private val product: EdifierModel?,
    private val isTws: Boolean,
    private val encrypted: Boolean,
    private val isV1: Boolean,
) : TalkDriver<ByteArray, EdifierSession>(host) {
    override fun talk(opened: ControlLink): EdifierSession = EdifierSession(isTws, encrypted, isV1)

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
