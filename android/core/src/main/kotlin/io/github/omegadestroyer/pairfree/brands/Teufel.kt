package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.teufel.TeufelFamily
import io.github.omegadestroyer.pairfree.protocol.teufel.TeufelFeature
import io.github.omegadestroyer.pairfree.protocol.teufel.TeufelModel
import io.github.omegadestroyer.pairfree.protocol.teufel.TeufelModels
import io.github.omegadestroyer.pairfree.protocol.teufel.TeufelTalk
import io.github.omegadestroyer.pairfree.protocol.teufel.TeufelWire
import io.github.omegadestroyer.pairfree.protocol.teufel.teufelTalk
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice

/**
 * Teufel's 14 earbuds and headphones from the Teufel Go app 1.20 (docs/teufel/PROTOCOL.md): the AIRY TWS PRO over GAIA v3, the GAIA v1 earbuds and headphones,
 * and the six Airoha RACE models. The app also names ten speakers (ACTIONS or GAIA v1): they are recorded in the device page and held as future work.
 * All four families use classic Bluetooth RFCOMM; the RACE models talk on Airoha's own service. Not tried on any device.
 */
object TeufelSpec : BrandSpec(Brand.TEUFEL) {
    override val officialApp = "Teufel Go"

    /** The words and confirmations of the brand's rows: data/teufel/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.TeufelRows.data

    override val offersRecording: Boolean get() = false
    override val mayHaveNoise: Boolean get() = true
    override val reportOnlyWhenUnknown: Boolean get() = true

    private fun product(device: Paired): TeufelModel? =
        TeufelModels.ALL.firstOrNull { it.name == device.model } ?: TeufelModels.fromName(device.model ?: device.name)

    /** The built models with a noise control, or null while the earbuds' replies say; empty for the others. */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? {
        val model = product(device) ?: return null
        if (!model.built) return emptyList()
        val has = model.features.any {
            it == TeufelFeature.NOISE_PLAIN || it == TeufelFeature.NOISE_NC3 || it == TeufelFeature.NOISE_T2 ||
                it == TeufelFeature.ADAPTIVE_ANC || it == TeufelFeature.ANC_LEVEL
        }
        return if (has) null else emptyList()
    }

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = TeufelModels.fromName(name)
        // The speaker products are recorded and held for future work: they are not offered for control.
        if (known != null && !known.built) return null
        if (known == null && !name.contains("Teufel", ignoreCase = true)) return null
        val list = uuids.map { it.lowercase() }
        val service = when (known?.family) {
            TeufelFamily.RACE -> TeufelWire.RACE_UUID
            else -> when {
                TeufelWire.SPP_UUID in list -> TeufelWire.SPP_UUID
                TeufelWire.SERIAL_UUID in list -> TeufelWire.SERIAL_UUID
                TeufelWire.QUALCOMM_UUID.lowercase() in list -> TeufelWire.QUALCOMM_UUID
                else -> TeufelWire.SPP_UUID
            }
        }
        return Paired(address, name, brand, service = service, model = known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? {
        val model = product(device)
        if (model == null) {
            if (!device.name.contains("Teufel", ignoreCase = true)) return null
            return Model(
                code = device.model ?: device.name,
                names = listOf(device.name),
                family = "TEUFEL",
                form = Form.EARBUDS,
                reportOnly = true,
            )
        }
        val family = when (model.family) {
            TeufelFamily.GAIA3 -> "TEUFEL-GAIA3"
            TeufelFamily.GAIA1 -> "TEUFEL-GAIA1"
            TeufelFamily.RACE -> "TEUFEL-RACE"
            TeufelFamily.ACTIONS -> "TEUFEL-ACTIONS"
        }
        return Model(
            code = model.name,
            names = model.names,
            family = family,
            form = model.form,
            reportOnly = !model.built,
        )
    }

    override fun mayHaveEq(device: Paired): Boolean = product(device)?.built == true

    override fun driver(device: Paired, host: DriverHost): BrandDriver = TeufelDriver(host, product(device))
}

private class TeufelDriver(host: DriverHost, private val product: TeufelModel?) : TalkDriver<ByteArray, TeufelTalk>(host) {
    override fun talk(opened: ControlLink): TeufelTalk? = teufelTalk(product)

    override val followsEqReports: Boolean get() = false

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq: BandEq = talk ?: return null
        if (eq.eqBandsHz.isEmpty() && eq.eqPresetNames.isEmpty()) return null
        val target = BandEqTarget(eq)
        return EqSource(Triple(eq, eq.eqBandsHz, eq.eqPresetNames), target.layout, target) { current ->
            eq.eqReport?.let { target.reportedAs(it, current) }
        }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        if (send(current, frames, replaces = EQ_WRITE)) publish(current)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Teufel")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table"}")
            appendLine("Protocol:        ${when (product?.family) { TeufelFamily.GAIA3 -> "GAIA v3"; TeufelFamily.GAIA1 -> "GAIA v1"; TeufelFamily.RACE -> "Airoha RACE"; else -> "unknown" }}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.number(Command.BATTERY_LEFT) ?: "-"}/${current.state.number(Command.BATTERY_RIGHT) ?: "-"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            reportTraffic()
            reportApp(info)
        }
    }
}
