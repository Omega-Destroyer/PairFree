package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.shokz.ShokzCatalog
import io.github.omegadestroyer.pairfree.protocol.shokz.ShokzModel
import io.github.omegadestroyer.pairfree.protocol.shokz.ShokzModels
import io.github.omegadestroyer.pairfree.protocol.shokz.ShokzOpenRunProSession
import io.github.omegadestroyer.pairfree.protocol.shokz.ShokzSession

/**
 * Shokz's earbuds as its app (cn.com.aftershokz.app) drives them (docs/shokz/PROTOCOL.md; data/shokz/research/FINDINGS.md):
 * classic RFCOMM, recognised by one of 25 catalogue names exactly; each model's service UUID is per-model, not guessed, so a
 * Shokz-named device the catalogue does not list (`Identify` still shows "Missing your earbuds?" for it, docs/DESIGN.md) opens
 * no channel until its model is added. All but the OpenRun Pro speak Shokz's own TLV frame ([ShokzSession]); the OpenRun Pro
 * alone speaks a small Qualcomm GAIA dialect ([ShokzOpenRunProSession]).
 * Not tried on any device; the two reports of the OpenRun Pro 2 (issues #217, #488) agree only that its SDP list shows the
 * firmware-update service, not FEF0, which the app still opens for it (FINDINGS.md section 13).
 */
object ShokzSpec : BrandSpec(Brand.SHOKZ) {
    override val officialApp = "Shokz"

    /** The words and confirmations of the brand's rows: data/shokz/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.ShokzRows.data

    override val offersRecording: Boolean get() = false

    override fun mayHaveEq(device: Paired): Boolean = true

    private fun product(device: Paired): ShokzModel? = ShokzModels.ALL.firstOrNull { it.name == device.model } ?: ShokzModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = ShokzModels.fromName(name) ?: return null
        val info = ShokzCatalog.of(known.name) ?: return null
        return Paired(address, name, brand, info.uuid, known.name)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val name = product(device)?.name ?: "Shokz"
        return Model(name, listOf(device.name), "SHOKZ", form = Form.EARBUDS)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver {
        val found = product(device)
        return if (ShokzCatalog.of(found?.name)?.family == 'B') ShokzOpenRunProDriver(host) else ShokzDriver(host, found)
    }
}

private class ShokzDriver(host: DriverHost, private val product: ShokzModel?) : TalkDriver<ByteArray, ShokzSession>(host) {
    override fun talk(opened: ControlLink): ShokzSession = ShokzSession(product)

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqReport != null } ?: return null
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
        return buildString {
            reportHead(info)
            appendLine("Brand:           Shokz")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine(
                "Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}/${current.state.battery(Command.BATTERY_RIGHT)?.percent ?: "-"}/" +
                    "${current.state.battery(Command.BATTERY_CASE)?.percent ?: "-"}",
            )
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            reportTraffic()
            reportApp(info)
        }
    }
}

private class ShokzOpenRunProDriver(host: DriverHost) : TalkDriver<ByteArray, ShokzOpenRunProSession>(host) {
    override fun talk(opened: ControlLink): ShokzOpenRunProSession = ShokzOpenRunProSession()

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqReport != null } ?: return null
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
        return buildString {
            reportHead(info)
            appendLine("Brand:           Shokz (OpenRun Pro, GAIA)")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}")
            appendLine("Bytes received:  ${current.received}")
            reportTraffic()
            reportApp(info)
        }
    }
}
