package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.epos.EposModel
import io.github.omegadestroyer.pairfree.protocol.epos.EposModels
import io.github.omegadestroyer.pairfree.protocol.epos.EposSession
import io.github.omegadestroyer.pairfree.protocol.epos.EposWire
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice

/**
 * EPOS' headsets and earbuds from the EPOS Connect 2.5.0 app (docs/epos/PROTOCOL.md): the ADAPT, IMPACT and MB 660 lines and the C20 and C50, all over the one
 * serial service the app opens. Recognised by the names of the app's product list and, as a fallback, by the brand word, so an unlisted product still gets what
 * its features offer. Speakerphones are speakers and are not controlled. Not tried on any device.
 */
object EposSpec : BrandSpec(Brand.EPOS) {
    override val officialApp = "EPOS Connect"

    /** The words and confirmations of the brand's rows: data/epos/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.EposRows.data

    override val offersRecording: Boolean get() = false

    internal fun product(device: Paired): EposModel? = EposModels.ALL.firstOrNull { it.name == device.model } ?: EposModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = EposModels.fromName(name)
        if (known == null && !name.contains("EPOS", ignoreCase = true)) return null
        return Paired(address, name, brand, EposWire.SPP_UUID, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val p = product(device)
        return Model("EPOS", p?.names ?: listOf(device.name), "EPOS", form = if (p?.kind == "earbuds") Form.EARBUDS else Form.HEADPHONES)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = EposDriver(host, product(device), device.name)

    /** The modes the product's screens offer: off, noise cancelling and TalkThrough, or the on and off switch; null for a product the list does not hold. */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? {
        val p = product(device) ?: return null
        return when {
            "anc_modes" in p.features -> three()
            "noise_switch" in p.features -> listOf(OFF, NoiseChoice("anc"))
            else -> emptyList()
        }
    }

    override val mayHaveNoise: Boolean get() = true
}

/** One EPOS product: the [EposSession] over the channel. */
private class EposDriver(host: DriverHost, private val product: EposModel?, private val name: String) : TalkDriver<ByteArray, EposSession>(host) {
    override fun talk(opened: ControlLink): EposSession = EposSession(product)

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           EPOS")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table (matched by the brand word)"}")
            appendLine("Firmware:        ${current.firmware ?: "unknown"}")
            appendLine(
                "Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}/${current.state.battery(Command.BATTERY_RIGHT)?.percent ?: "-"}/" +
                    "${current.state.battery(Command.BATTERY_CASE)?.percent ?: "-"}",
            )
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            reportTraffic()
            reportApp(info)
            appendLine()
            appendLine("The last answer to each read PairFree made (name: the answer's bytes as hex):")
            reportReplies(current.answered)
        }
    }
}
