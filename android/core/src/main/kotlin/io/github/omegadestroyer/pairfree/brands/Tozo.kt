package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.ConnectionReport
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModel
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModels
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoSession
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoWire
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

/**
 * TOZO's earbuds, controlled as the TOZO Tech app does for the products on its unified Bluetooth LE protocol (docs/tozo/PROTOCOL.md): one GATT service whose
 * `b611` characteristic takes the frames and `b612` sends the answers. Recognised by the brand word in the Bluetooth name (the app's own name table lives on its
 * server, which asks for a signed request); the product's mark, which names its features in the app's function table, is read from the earbuds' advert where
 * the user allows scanning, and the session works from the earbuds' answers where it is not known. The products on the app's two other stacks (an Airoha SDK
 * channel and JuXin's `faa0` service) and the speakers and charging cases are not built (data/completeness.json). Not tried on any device.
 */
object TozoSpec : BrandSpec(Brand.TOZO) {
    override val officialApp = "TOZO Tech"

    /** The words and confirmations of the brand's rows: data/tozo/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.TozoRows.data

    override val offersRecording: Boolean get() = false
    override val mayHaveNoise: Boolean get() = true

    override fun mayHaveEq(device: Paired): Boolean = true

    /** The scan reads the product's mark from the advert and finds the earbuds when the classic address does not answer on LE. */
    override val needsScan: Boolean get() = true

    /** The modes are the product's own list, known from its mark or from the earbuds' answers. */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = null

    private fun product(device: Paired): TozoModel? = TozoModels.ALL.firstOrNull { it.name == device.model }

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = TozoModels.fromName(name)
        if (known == null && !name.contains("TOZO", ignoreCase = true)) return null
        return Paired(address, name, brand, null, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? =
        Model("TOZO", listOf(device.name), "TOZO", form = Form.EARBUDS)

    override fun driver(device: Paired, host: DriverHost): BrandDriver = TozoDriver(host, product(device))

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        val tozo = driver as? TozoDriver
        if (!transport.hasLe) throw IOException("Bluetooth LE is unavailable on this system")
        // TOZO's write characteristic (b611) only advertises write-without-response (properties = 4), and its app waits 500 ms
        // after service discovery before requesting the MTU (BleManagerImpl$gattCallback$1$onServicesDiscovered$2) so an
        // early Android 13 peer MTU callback cannot collide with the CCCD descriptor write.
        val spec = GattSpec(
            GattUuids(TozoWire.SERVICE, TozoWire.NOTIFY, TozoWire.WRITE, TozoWire.MTU),
            writeNoResponse = true,
            mtuDelayMs = 500L,
            discoverFirst = true,
        )
        fun gatt(target: LeTarget) = env.hold(transport.gatt(target, spec, env.linkLog))
        var link: ControlLink? = null
        try {
            env.note("TOZO unified protocol over LE on the classic address")
            link = gatt(transport.at(device.address)).apply { connect() }
            tozo?.route = "GATT over LE on the classic address"
        } catch (e: IOException) {
            env.log?.invoke("LE on the classic address: ${e.message}")
            env.note("failed: ${ConnectionReport.describe(e)}")
            if (transport.notPermitted(e)) throw e
        }
        currentCoroutineContext().ensureActive()
        if (link == null) {
            if (!transport.mayScan) throw ScanNotAllowed()
            val found = transport.findNamedLe(listOf(device.name), device.address, env.linkLog) ?: throw NotFound()
            env.note("TOZO unified protocol over LE on the address the scan found")
            link = gatt(found).apply { connect() }
            tozo?.route = "GATT over LE on the address a scan found"
        }
        // The product's mark, once, from the earbuds' advert (the app's way of naming the product); without it the session works from the earbuds' answers.
        if (tozo != null && tozo.product == null && !tozo.markTried && transport.mayScan) {
            tozo.markTried = true
            currentCoroutineContext().ensureActive()
            val mark = transport.findTozoMark(device.address, env.linkLog)
            val model = mark?.let { TozoModels.fromMark(it) }
            tozo.markSeen = mark
            if (model != null) {
                if (model.kind != "earbuds") {
                    link.close()
                    throw IOException("This TOZO product (mark $mark) is a ${model.kind}, which PairFree does not offer yet")
                }
                tozo.product = model
            }
        }
        return link
    }
}

/** A TOZO product: [TozoSession] over the unified service, the Sound tab's equalizer where the earbuds have one. */
private class TozoDriver(host: DriverHost, var product: TozoModel?) : TalkDriver<ByteArray, TozoSession>(host) {
    /** The route of the channel now or last open, for the device report. */
    var route: String? = null

    /** The mark the advert carried, for the device report, and whether the scan for it has been tried on this connection. */
    var markSeen: String? = null
    var markTried: Boolean = false

    override fun talk(opened: ControlLink): TozoSession = TozoSession(product)

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqBandsHz.isNotEmpty() && it.eqReport != null } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        if (!host.connected) return
        if (send(current, frames, reads = emptyList(), replaces = EQ_WRITE)) publish(current)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return buildString {
            reportHead(info)
            appendLine("Brand:           TOZO")
            appendLine("Product mark:    ${product?.mark ?: markSeen ?: "not read"}${product?.let { " (${it.chip} chip, touch version ${it.touch})" } ?: ""}")
            appendLine("Channel:         ${route ?: "unknown"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.number(Command.BATTERY_LEFT) ?: "-"}/${current.state.number(Command.BATTERY_RIGHT) ?: "-"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            appendLine("Last sent:       ${current.sentFrames.joinToString(" ").ifEmpty { "nothing" }}")
            appendLine()
            appendLine("The last answer to each read PairFree made (command: payload as hex):")
            for ((id, bytes) in current.answered) appendLine("  ${id.toString(16).padStart(4, '0')}: ${hex(bytes)}")
            reportApp(info)
        }
    }
}
