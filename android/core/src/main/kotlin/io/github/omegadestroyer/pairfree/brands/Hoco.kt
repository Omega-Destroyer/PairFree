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
import io.github.omegadestroyer.pairfree.protocol.hoco.HocoTalk
import io.github.omegadestroyer.pairfree.protocol.hoco.HocoWire
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

/**
 * HOCO's earbuds as hoco.music drives them (docs/hoco/PROTOCOL.md): Bluetrum and JieLi chips on the standard serial service, told apart by which of two read-only probes they
 * answer, exactly as GOBOULT's two chip families. The app's own product list is on its maker's server (fetched without sign-in, data/hoco/products.json), keyed by the BLE
 * advert's vendor and product id; PairFree does not scan for it, so it matches the brand word and shows what the earbuds answer, applying the server's per-model hide rules
 * once JieLi's own settings attribute names the product. Also tried, read-only, on any paired device whose name merely holds "HOCO": the three requested models the research
 * package could not confirm in the app or its server (EQ10 Plus, EQ22 ANC, BW93; docs/hoco/PROTOCOL.md section 11) answer nothing if they do not speak either stack, which does
 * no harm. Factory reset, clearing the pairing list and firmware update are never built. Not tried on any device.
 */
object HocoSpec : BrandSpec(Brand.HOCO) {
    override val officialApp = "hoco.music"

    /** The words and confirmations of the brand's rows: data/hoco/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.HocoRows.data

    override val offersRecording: Boolean get() = false

    override fun mayHaveEq(device: Paired): Boolean = true

    override fun paired(address: String, name: String, uuids: List<String>): Paired? =
        if (name.contains("HOCO", ignoreCase = true)) Paired(address, name, brand, HocoWire.SPP_UUID, null) else null

    override fun model(device: Paired, state: EarbudState): Model = Model("HOCO", listOf(device.name), "HOCO", form = Form.EARBUDS)

    override fun driver(device: Paired, host: DriverHost): BrandDriver = HocoDriver(host)

    /** The serial service, which the app uses for both chip families; a JieLi product that keeps none is tried on JieLi's own GATT service over the classic link (section 2.2). */
    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        try {
            env.note("HOCO serial service ${HocoWire.SPP_UUID}")
            val link = env.hold(transport.serial(device.address, HocoWire.SPP_UUID, env.linkLog))
            link.connect()
            return link
        } catch (e: IOException) {
            if (transport.notPermitted(e) || !transport.hasLe) throw e
            env.note("the serial service did not open; trying JieLi's own GATT service")
            currentCoroutineContext().ensureActive()
            val spec = GattSpec(GattUuids(HocoWire.JIELI_GATT_SERVICE, HocoWire.JIELI_GATT_NOTIFY, HocoWire.JIELI_GATT_WRITE, JIELI_MTU))
            val link = env.hold(transport.gatt(transport.at(device.address), spec, env.linkLog))
            link.connect()
            return link
        }
    }

    private const val JIELI_MTU = 512
}

private class HocoDriver(host: DriverHost) : TalkDriver<ByteArray, HocoTalk>(host) {
    override fun talk(opened: ControlLink): HocoTalk = HocoTalk()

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
        val stack = current.stack
        return buildString {
            reportHead(info)
            appendLine("Brand:           HOCO")
            appendLine("Protocol family: ${stack?.name ?: "neither probe was answered"}")
            appendLine("Product:         ${stack?.product?.productName ?: "not known (needs JieLi's settings attribute 6, or a listed product)"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine(
                "Battery:         ${current.state.battery(Command.BATTERY_LEFT)?.percent ?: "-"}/${current.state.battery(Command.BATTERY_RIGHT)?.percent ?: "-"}/" +
                    "${current.state.battery(Command.BATTERY_CASE)?.percent ?: "-"}",
            )
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each read PairFree made (tag or attribute: bytes as hex):")
            for ((id, bytes) in stack?.answered.orEmpty()) appendLine("  $id: ${hex(bytes)}")
            reportApp(info)
        }
    }
}
