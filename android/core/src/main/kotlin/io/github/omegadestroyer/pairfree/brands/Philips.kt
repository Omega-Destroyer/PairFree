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
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsModel
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsModels
import io.github.omegadestroyer.pairfree.protocol.philips.PhilipsSession

/**
 * Philips Headphones (com.tpvison.headphone), written from the app's own code; no vendor research pull request for this one
 * (docs/philips/PROTOCOL.md). Recognised by one of the catalogue's model names, or, as a fallback, by
 * "Philips" in the Bluetooth name, so an unlisted product still gets what its features offer, as classic headphones or earbuds.
 * A handful of catalogue models speak Philips' same frame over Bluetooth LE instead of classic SPP (`ble_only` in
 * data/philips/commands.json); PairFree does not open that channel yet (registry item philips-ble-only-models).
 * Not tried on any device.
 */
object PhilipsSpec : BrandSpec(Brand.PHILIPS) {
    override val officialApp = "Philips Headphones"

    /** The words and confirmations of the brand's rows: data/philips/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.PhilipsRows.data

    override val offersRecording: Boolean get() = false

    override fun mayHaveEq(device: Paired): Boolean = product(device)?.transport != "ble"

    private fun product(device: Paired): PhilipsModel? = PhilipsModels.ALL.firstOrNull { it.name == device.model } ?: PhilipsModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = PhilipsModels.fromName(name)
        if (known == null && !name.contains("Philips", ignoreCase = true)) return null
        return Paired(address, name, brand, null, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val found = product(device)
        val form = if (found?.kind == "headphones") Form.HEADPHONES else Form.EARBUDS
        return Model(found?.name ?: "Philips", listOf(device.name), "PHILIPS", form = form)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = PhilipsDriver(host, product(device))
}

private class PhilipsDriver(host: DriverHost, private val product: PhilipsModel?) : TalkDriver<ByteArray, PhilipsSession>(host) {
    override fun talk(opened: ControlLink): PhilipsSession = PhilipsSession(product)

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqBandsHz.isNotEmpty() } ?: return null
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
            appendLine("Brand:           Philips (${product?.name ?: "unlisted"})")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine(
                "Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}/${current.state.battery(Command.BATTERY_RIGHT)?.percent ?: "-"}/" +
                    "${current.state.battery(Command.BATTERY_CASE)?.percent ?: "-"}",
            )
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportTraffic()
            reportApp(info)
        }
    }
}
