package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.ugreen.UgreenLegacyJieliModels
import io.github.omegadestroyer.pairfree.protocol.ugreen.UgreenLegacyJieliSession
import io.github.omegadestroyer.pairfree.protocol.ugreen.UgreenModel
import io.github.omegadestroyer.pairfree.protocol.ugreen.UgreenModels
import io.github.omegadestroyer.pairfree.protocol.ugreen.UgreenRealtekModels
import io.github.omegadestroyer.pairfree.protocol.ugreen.UgreenRealtekSession
import io.github.omegadestroyer.pairfree.protocol.ugreen.UgreenSession

/**
 * UGREEN's current-generation ("UG3 standard", schema-driven) headphones, read from the app's own bundled protocol schema
 * (docs/ugreen/PROTOCOL.md): one 0xAA-framed TLV command per feature, over classic RFCOMM SPP, the standard UUID (the
 * app's device-registration data lists only SPP/CLASSIC for every current headphone model; no BLE). The app also bundles
 * two older chip SDKs (JieLi, Realtek) for about 37 earlier models that do not speak this schema at all. 22 of the
 * JieLi-chip ones speak JieLi's own RCSP over the same classic RFCOMM channel (`com.ugreen.common.BleUUIDs`'s own
 * per-model table, docs/ugreen/PROTOCOL.md section 2); PairFree reads their battery, firmware and, on a Studio Max2
 * where the hardware was probed, their JieLi equalizer and key-settings rows through [UgreenLegacyJieliSession].
 * Eleven more, on Realtek's BBPro chip (the app's own `abMate` family, same classic
 * RFCOMM dispatch and the same standard SPP UUID), get the same two reads through [UgreenRealtekSession]. The rest
 * (two BLE JieLi models, two on a bespoke BLE module) are not covered here (data/completeness.json's
 * `ugreen-legacy-chip-models`). Recognised by the model names of the app's device-registration files and, as a
 * fallback, by the brand word, so an unlisted product still gets what its features offer. Battery and firmware reads were checked on a Studio Max2
 * (firmware 0.1.4); other devices are untried.
 */
object UgreenSpec : BrandSpec(Brand.UGREEN) {
    override val officialApp = "UGREEN Audio"

    /** The words and confirmations of the brand's rows: data/ugreen/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.UgreenRows.data

    override val offersRecording: Boolean get() = false

    override fun mayHaveEq(device: Paired): Boolean = realtek(device) == null

    private fun product(device: Paired): UgreenModel? = UgreenModels.ALL.firstOrNull { it.name == device.model } ?: UgreenModels.fromName(device.name)

    private fun legacyJieli(device: Paired): String? = device.model?.let { UgreenLegacyJieliModels.fromName(it) } ?: UgreenLegacyJieliModels.fromName(device.name)

    private fun realtek(device: Paired): String? = device.model?.let { UgreenRealtekModels.fromName(it) } ?: UgreenRealtekModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = UgreenModels.fromName(name)
        val legacy = if (known == null) UgreenLegacyJieliModels.fromName(name) else null
        val bbpro = if (known == null && legacy == null) UgreenRealtekModels.fromName(name) else null
        if (known == null && legacy == null && bbpro == null && !name.contains("UGREEN", ignoreCase = true)) return null
        return Paired(address, name, brand, null, known?.name ?: legacy ?: bbpro)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val legacy = legacyJieli(device)
        return Model(
            code = product(device)?.name ?: legacy ?: realtek(device) ?: "UGREEN",
            names = listOf(device.name),
            family = "ugreen",
            form = if (legacy != null && UgreenLegacyJieliModels.isHeadphones(legacy)) Form.HEADPHONES else Form.EARBUDS,
        )
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver {
        legacyJieli(device)?.let { return UgreenJieliDriver(host, it) }
        realtek(device)?.let { return UgreenRealtekDriver(host, it) }
        return UgreenDriver(host, product(device))
    }
}

private class UgreenDriver(host: DriverHost, private val product: UgreenModel?) : TalkDriver<ByteArray, UgreenSession>(host) {
    override fun talk(opened: ControlLink): UgreenSession = UgreenSession(product)

    /** The preset equalizer, once `queryHeadphoneStatus` has answered the EQ mode. The custom curve's own band grid is not sent (docs/ugreen/PROTOCOL.md: the schema gives no default). */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqKnown } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        if (!host.connected) return
        if (send(current, frames, replaces = EQ_WRITE)) publish(current)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return buildString {
            reportHead(info)
            appendLine("Brand:           UGREEN")
            appendLine("Model:           ${product?.name ?: "not matched by name"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.batteryLeft ?: "-"}/${current.state.batteryRight ?: "-"}/${current.state.batteryCase ?: "-"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each command PairFree asked (cmdType: bytes as hex):")
            for ((id, bytes) in current.replies) appendLine("  $id: ${hex(bytes)}")
            reportApp(info)
        }
    }
}

/** The 22 classic-RFCOMM legacy JieLi models (`UgreenLegacyJieliModels.CLASSIC`): battery, firmware, EQ and key rows on the probed models. */
private class UgreenJieliDriver(host: DriverHost, private val model: String) : TalkDriver<ByteArray, UgreenLegacyJieliSession>(host) {
    override fun talk(opened: ControlLink): UgreenLegacyJieliSession = UgreenLegacyJieliSession(model)

    /** The equalizer, once the earbuds have reported attribute 4. */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqKnown } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        if (!host.connected) return
        if (send(current, frames, replaces = EQ_WRITE)) publish(current)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return buildString {
            reportHead(info)
            appendLine("Brand:           UGREEN")
            appendLine("Model:           $model (legacy JieLi, classic RFCOMM; not the current schema protocol)")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.batteryLeft ?: "-"}/${current.state.batteryRight ?: "-"}/${current.state.batteryCase ?: "-"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each command PairFree asked:")
            for ((id, bytes) in current.replies) appendLine("  $id: ${hex(bytes)}")
            reportApp(info)
        }
    }
}

/** The 11 classic-RFCOMM Realtek BBPro "abMate" models (`UgreenRealtekModels.NAMES`): battery only, read above (package id is kept raw, no firmware string). */
private class UgreenRealtekDriver(host: DriverHost, private val model: String) : TalkDriver<ByteArray, UgreenRealtekSession>(host) {
    override fun talk(opened: ControlLink): UgreenRealtekSession = UgreenRealtekSession(model)

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return buildString {
            reportHead(info)
            appendLine("Brand:           UGREEN")
            appendLine("Model:           $model (legacy Realtek BBPro, classic RFCOMM; not the current schema protocol)")
            appendLine("Battery:         ${current.state.batteryLeft ?: "-"}/${current.state.batteryRight ?: "-"}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each command PairFree asked:")
            for ((id, bytes) in current.replies) appendLine("  $id: ${hex(bytes)}")
            reportApp(info)
        }
    }
}
