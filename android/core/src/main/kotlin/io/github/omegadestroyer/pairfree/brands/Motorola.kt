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
import io.github.omegadestroyer.pairfree.protocol.motorola.MotorolaFeatures
import io.github.omegadestroyer.pairfree.protocol.motorola.MotorolaModel
import io.github.omegadestroyer.pairfree.protocol.motorola.MotorolaModels
import io.github.omegadestroyer.pairfree.protocol.motorola.MotorolaSession
import io.github.omegadestroyer.pairfree.protocol.motorola.MotorolaWire
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice

/**
 * Motorola's Moto Buds from the Moto Buds app (docs/motorola/PROTOCOL.md): eight earbuds over one MIPP PDU protocol on classic Bluetooth RFCOMM.
 * The app also names models and capabilities in its own registries; the ones that need the phone's Moto services or account keys are
 * recorded in the device page and the protocol doc, and not built. Not tried on any device.
 */
object MotorolaSpec : BrandSpec(Brand.MOTOROLA) {
    override val officialApp = "Moto Buds"

    /** The words and confirmations of the brand's rows: data/motorola/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.MotorolaRows.data

    override val offersRecording: Boolean get() = false
    override val mayHaveNoise: Boolean get() = true
    override val reportOnlyWhenUnknown: Boolean get() = true

    private fun product(device: Paired): MotorolaModel? =
        MotorolaModels.ALL.firstOrNull { it.name == device.model } ?: MotorolaModels.fromName(device.model ?: device.name)

    /** The built models with a noise control, or null while the earbuds' replies say; empty for the others. */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? {
        val model = product(device) ?: return null
        return if (model.features.contains(MotorolaFeatures.ACTIVE_NOISE_CANCELLATION)) null else emptyList()
    }

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = MotorolaModels.fromName(name)
        if (known == null && !name.contains("moto", ignoreCase = true)) return null
        return Paired(address, name, brand, service = MotorolaWire.SPP_UUID, model = known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? {
        val model = product(device)
        if (model == null) {
            if (!device.name.contains("moto", ignoreCase = true)) return null
            return Model(
                code = device.model ?: device.name,
                names = listOf(device.name),
                family = "MOTOROLA-MIPP",
                form = Form.EARBUDS,
                reportOnly = true,
            )
        }
        return Model(
            code = model.productId,
            names = model.names,
            family = "MOTOROLA-MIPP",
            form = Form.EARBUDS,
        )
    }

    override fun mayHaveEq(device: Paired): Boolean = product(device) != null || device.name.contains("moto", ignoreCase = true)

    override fun driver(device: Paired, host: DriverHost): BrandDriver = MotorolaDriver(host, product(device))
}

private class MotorolaDriver(host: DriverHost, private val product: MotorolaModel?) : TalkDriver<ByteArray, MotorolaSession>(host) {
    override fun talk(opened: ControlLink): MotorolaSession = MotorolaSession(product)

    override val followsEqReports: Boolean get() = true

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
        if (frames.isNotEmpty() && send(current, frames, replaces = EQ_WRITE)) publish(current)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Motorola")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table"}")
            appendLine("Protocol:        Motorola MIPP PDU (HEAD/TAIL frames)")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.number(Command.BATTERY_LEFT) ?: "-"}/${current.state.number(Command.BATTERY_RIGHT) ?: "-"}${current.state.number(Command.BATTERY_CASE)?.let { "/$it" } ?: ""}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            current.replies.forEach { (opcode, reply) -> appendLine("Opcode $opcode: $reply") }
            reportTraffic()
            reportApp(info)
        }
    }
}
