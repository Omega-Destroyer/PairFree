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
import io.github.omegadestroyer.pairfree.protocol.boat.BoatAirohaTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatBesTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatBluetrumTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatJieliTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatModel
import io.github.omegadestroyer.pairfree.protocol.boat.BoatModels
import io.github.omegadestroyer.pairfree.protocol.boat.BoatTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatWire
import io.github.omegadestroyer.pairfree.protocol.boat.BoatWuqiTalk
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

/**
 * boAt's earbuds, headphones and neckbands as boAt Hearables 1.8.4 drives them (docs/boat/PROTOCOL.md): five chip families, told apart by the service the earbuds advertise and else by
 * the model's name. A name with the word "boAt" that the table lacks is tried as its services say, else as a Bluetrum product. Factory reset and firmware update are never built. Not
 * tried on any device.
 */
object BoatSpec : BrandSpec(Brand.BOAT) {
    override val officialApp = "boAt Hearables"

    /** The words and confirmations of the brand's rows: data/boat/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.BoatRows.data

    override val offersRecording: Boolean get() = false

    override fun mayHaveEq(device: Paired): Boolean = true

    internal fun product(device: Paired): BoatModel? = BoatModels.ALL.firstOrNull { it.name == device.model } ?: BoatModels.fromName(device.name)

    /** The family of the service the earbuds advertise, else of the model's name. */
    internal fun family(uuids: List<String>, product: BoatModel?): String {
        fun advertises(uuid: String) = uuids.any { it.equals(uuid, ignoreCase = true) }
        return when {
            advertises(BoatWire.WUQI_UUID) -> "wuqi"
            advertises(BoatWire.AIROHA_UUID) -> "airoha"
            advertises(BoatWire.BES_UUID) -> "bes"
            advertises(BoatWire.BLUETRUM_UUID) -> "bluetrum"
            else -> product?.transport ?: "bluetrum"
        }
    }

    private fun service(family: String): String = when (family) {
        "wuqi" -> BoatWire.WUQI_UUID
        "airoha" -> BoatWire.AIROHA_UUID
        "bes" -> BoatWire.BES_UUID
        else -> BoatWire.SPP_UUID
    }

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = BoatModels.fromName(name)
        if (known == null && !name.contains("boAt", ignoreCase = true)) return null
        return Paired(address, name, brand, service(family(uuids, known)), known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model {
        val p = product(device)
        val single = p?.kind == "headphones" || p?.kind == "neckband"
        val form = if (single) Form.HEADPHONES else Form.EARBUDS
        return Model("BOAT", listOfNotNull(p?.name ?: device.name), "BOAT", form = form, wholeBattery = single)
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = BoatDriver(host, product(device))

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        val product = product(device)
        // the service chosen from what the earbuds advertised when they were listed
        val listed = device.service ?: service(product?.transport ?: "bluetrum")
        val family = when (listed) {
            BoatWire.WUQI_UUID -> "wuqi"
            BoatWire.AIROHA_UUID -> "airoha"
            BoatWire.BES_UUID -> "bes"
            else -> if (product?.transport == "jieli") "jieli" else "bluetrum"
        }
        (driver as? BoatDriver)?.family = family
        suspend fun serial(uuid: String): ControlLink {
            env.note("boAt $family serial service $uuid")
            val link = env.hold(transport.serial(device.address, uuid, env.linkLog))
            link.connect()
            return link
        }
        if (family != "bluetrum") return serial(listed)
        return try {
            serial(BoatWire.SPP_UUID)
        } catch (e: IOException) {
            if (transport.notPermitted(e)) throw e
            env.note("the serial service did not open; trying Bluetrum's own")
            currentCoroutineContext().ensureActive()
            serial(BoatWire.BLUETRUM_UUID)
        }
    }
}

/** One boAt product: the [BoatTalk] of its chip family over the serial channel [BoatSpec.open] opened. */
private class BoatDriver(host: DriverHost, private val product: BoatModel?) : TalkDriver<ByteArray, BoatTalk>(host) {
    /** The family of the channel now or last open. */
    var family: String? = null

    override fun talk(opened: ControlLink): BoatTalk? = when (family ?: product?.transport) {
        "wuqi" -> BoatWuqiTalk(product)
        "bes" -> BoatBesTalk(product)
        "airoha" -> BoatAirohaTalk(product)
        "jieli" -> BoatJieliTalk(product)
        "bluetrum", null -> BoatBluetrumTalk(product)
        else -> null
    }

    /** The equalizer, once the earbuds have said what they hold. */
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
            appendLine("Brand:           boAt")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table (matched by the brand word)"}")
            appendLine("Protocol family: ${family ?: "unknown"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine(
                "Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}/${current.state.battery(Command.BATTERY_RIGHT)?.percent ?: "-"}/" +
                    "${current.state.battery(Command.BATTERY_CASE)?.percent ?: "-"}",
            )
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each read PairFree made (family and command: bytes as hex):")
            for ((id, bytes) in current.answered) appendLine("  $id: ${hex(bytes)}")
            reportApp(info)
        }
    }
}
