package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.ConnectionReport
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropJiuSession
import io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropModel
import io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropSpvSession
import io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropModels
import io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropSession
import io.github.omegadestroyer.pairfree.protocol.moondrop.MoondropWire
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

/**
 * Moondrop's GAIA v3 earbuds and headphones from the vendor's Moondrop app 2.28.0c-261203ai (docs/moondrop/PROTOCOL.md): the 45 Bluetooth audio products of the
 * app's catalogue, over Bluetooth LE or the serial service, with the controls each earbud lists (battery, Audio Curation noise control and DAC gain where a table
 * is known, Touch V2). Not tried on any earbuds. The rest of the app's controls are in the research (data/moondrop/research) and build one session at a time.
 */
object MoondropSpec : BrandSpec(Brand.MOONDROP) {
    override val officialApp = "Moondrop"

    override val rows get() = io.github.omegadestroyer.pairfree.rows.MoondropRows.data

    override val offersRecording: Boolean get() = false

    override val mayHaveNoise: Boolean get() = true

    /** The Sound tab shows a Moondrop equalizer once the earbuds say it is there (feature 5). */
    override fun mayHaveEq(device: Paired): Boolean = true

    /** The earbuds' control channel is Bluetooth LE: when it does not answer on the classic address, a scan finds the device. */
    override fun needsScan(device: Paired): Boolean = !device.wired

    private fun product(device: Paired): MoondropModel? = MoondropModels.ALL.firstOrNull { it.name == device.model } ?: MoondropModels.fromName(device.name)

    /**
     * A product of the app's catalogue by its name, or any device whose name holds "Moondrop" (the session works from the features the earbuds list, so an
     * unlisted one still gets what they answer). The serial service is the one the earbuds list, the standard one else (docs/moondrop/PROTOCOL.md section 3).
     */
    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = MoondropModels.fromName(name)
        if (known == null && !name.contains("moondrop", ignoreCase = true)) return null
        // A USB product reaches PairFree as a wired device (the desktop's transport lists them), not through the Bluetooth list.
        if (known?.usb == true) return null
        val list = uuids.map { it.lowercase() }
        val service = if (MoondropWire.CLASSIC_UUID.lowercase() in list) MoondropWire.CLASSIC_UUID else if (MoondropWire.CLASSIC_GAIA_UUID.lowercase() in list) MoondropWire.CLASSIC_GAIA_UUID else MoondropWire.CLASSIC_UUID
        return Paired(address, name, brand, service, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? = product(device)?.let { MoondropModels.model(it.name) }

    /** The modes a product offers are in its table; the screens show them as soon as the earbuds answer. */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = if (product(device)?.curation?.isNotEmpty() == true) null else emptyList()

    override fun driver(device: Paired, host: DriverHost): BrandDriver = MoondropDriver(host, product(device))

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        // A USB product's control channel is its HID interface (docs/moondrop/PROTOCOL.md sections 6 and 10).
        if (device.wired) {
            env.note("Moondrop USB HID control channel")
            return env.hold(transport.usb(device.address)).apply { connect() }
        }
        val moondrop = driver as? MoondropDriver
        moondrop?.noteSilence()
        // A route that stayed silent through the negotiation is skipped the next time, until every route has been silent (issues #104 and #239).
        val skip = moondrop?.silentRoutes.orEmpty().let { if (it.containsAll(ROUTES)) emptySet() else it }
        if (skip.size != moondrop?.silentRoutes?.size) moondrop?.silentRoutes?.clear()
        fun opened(route: String, link: ControlLink): ControlLink = link.also { moondrop?.route = route }
        // The app opens GAIA over the serial channel for earbuds Android lists as connected for audio, and over LE only for those its LE scan alone found
        // (BluetoothConnectionHandler: a CLASSIC entry is never replaced by LOW_ENERGY; the connected list is built from the A2DP and headset profiles).
        if (ROUTE_SERIAL !in skip) {
            val uuid = device.service ?: MoondropWire.CLASSIC_UUID
            try {
                env.note("Moondrop serial channel $uuid")
                val classic = env.hold(transport.serial(device.address, uuid, env.linkLog))
                try {
                    classic.connect()
                    return opened(ROUTE_SERIAL, classic)
                } catch (e: IOException) {
                    classic.close()
                    throw e
                }
            } catch (e: IOException) {
                env.note("failed: ${ConnectionReport.describe(e)}")
            }
            currentCoroutineContext().ensureActive()
        }
        if (!transport.hasLe) throw IOException("Bluetooth LE is unavailable on this system")
        val spec = GattSpec(GattUuids(MoondropWire.GAIA_SERVICE, MoondropWire.GAIA_NOTIFY, MoondropWire.GAIA_WRITE, MoondropWire.MTU), writeNoResponse = true)
        fun gatt(target: LeTarget) = env.hold(transport.gatt(target, spec, env.linkLog))
        if (ROUTE_LE_CLASSIC !in skip) {
            try {
                env.note("Moondrop GAIA over LE on the classic address")
                return opened(ROUTE_LE_CLASSIC, gatt(transport.at(device.address)).apply { connect() })
            } catch (e: IOException) {
                env.log?.invoke("LE on the classic address: ${e.message}")
                env.note("failed: ${ConnectionReport.describe(e)}")
            }
            currentCoroutineContext().ensureActive()
        }
        val names = (product(device)?.names.orEmpty() + device.name).distinct()
        val modelKey = product(device)?.name ?: device.model ?: device.name
        val open: suspend (LeTarget) -> ControlLink = { target -> opened(ROUTE_LE_SCAN, gatt(target).apply { connect() }) }
        transport.rememberedLe(device.brand, device.address, modelKey)?.let { remembered ->
            env.note("Moondrop GAIA over LE on the remembered address")
            rememberedOrScan(env, device, modelKey, remembered, { transport.findNamedLe(names, device.address, env.linkLog) }, open)?.let { return it }
            throw NotFound()
        }
        if (!transport.mayScan) throw ScanNotAllowed()
        val found = transport.findNamedLe(names, device.address, env.linkLog) ?: throw NotFound()
        transport.rememberLe(device.brand, device.address, modelKey, found)
        env.note("Moondrop GAIA over LE on the address the scan found")
        return open(found)
    }

    /** The routes [open] tries, in its order: what the device report names as the channel that opened. */
    const val ROUTE_SERIAL = "serial (RFCOMM)"
    const val ROUTE_LE_CLASSIC = "GATT over LE on the classic address"
    const val ROUTE_LE_SCAN = "GATT over LE on the address a scan found"
    private val ROUTES = setOf(ROUTE_SERIAL, ROUTE_LE_CLASSIC, ROUTE_LE_SCAN)
}

/** A Moondrop product: [MoondropSession] over GATT, one command at a time. */
internal class MoondropDriver(host: DriverHost, private val product: MoondropModel?) : TalkDriver<ByteArray, SessionTalk<ByteArray>>(host) {
    /** The route of the channel now or last open ([MoondropSpec.open]). */
    var route: String? = null

    /** The routes whose channel stayed silent through the negotiation; [MoondropSpec.open] skips them. */
    val silentRoutes: MutableSet<String> = mutableSetOf()

    /** Notes the last channel's route as silent when its session gave up on it for saying nothing. */
    fun noteSilence() {
        val last = talk as? MoondropSession ?: return
        val r = route ?: return
        if (last.closeRequested()) silentRoutes += r
    }

    /** The conversation by the product's chip label: GAIA over Bluetooth, SPV or Jiu over USB (the other USB chips are not built, see data/completeness.json). */
    override fun talk(opened: ControlLink): SessionTalk<ByteArray>? = when {
        product?.usb != true -> MoondropSession(product, ble = opened is GattChannel)
        product.chip == "spv" -> MoondropSpvSession(product)
        product.chip == "jiu" -> MoondropJiuSession(product)
        else -> null
    }

    /** The Sound tab opens over the bands the earbuds report once they have said their equalizer is there. */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq: BandEq = ((talk as? MoondropSession)?.bandEq?.takeIf { it.available }) ?: ((talk as? MoondropJiuSession)?.bandEq?.takeIf { it.available }) ?: ((talk as? MoondropSpvSession)?.bandEq?.takeIf { it.available }) ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    /** The equalizer goes out through the talk's queue, one message after another. */
    override fun sendEq(frames: List<ByteArray>) {
        val talk = talk ?: return
        if (!host.connected) return
        if (send(talk, frames)) publish(talk)
    }

    override fun report(info: ReportInfo): String? {
        val any = talk ?: return null
        fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        val session = any as? MoondropSession
        return buildString {
            reportHead(info)
            appendLine("Brand:           Moondrop")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table"}")
            if (session != null) {
                appendLine("GAIA family:     ${session.family ?: "unknown"}")
                appendLine("Firmware:        ${session.state.firmware?.version ?: "unknown"}")
                appendLine("Features:        ${session.featureVersions.entries.joinToString { "${it.key}:v${it.value}" }}")
            } else {
                appendLine("USB protocol:    ${product?.chip ?: "unknown"}")
                appendLine("Firmware:        ${any.state.firmware?.version ?: "unknown"}")
            }
            reportApp(info)
            if (session != null) {
                // Tells earbuds that send nothing from replies PairFree could not read (issues #104 and #239).
                appendLine("Channel:         ${route ?: "unknown"}")
                if (silentRoutes.isNotEmpty()) appendLine("Silent before:   ${silentRoutes.joinToString()}")
                val first = hex(session.firstBytes)
                appendLine("Bytes received:  ${session.received} (${session.framesRead} messages read)${if (first.isEmpty()) "" else ", starting $first"}")
                appendLine("Last sent:       ${session.sentFrames.joinToString(" ").ifEmpty { "nothing" }}")
            }
            appendLine()
            appendLine("The last answer to each command PairFree read (feature:command: payload as hex):")
            if (session != null) for ((id, bytes) in session.answered) appendLine("  $id: ${hex(bytes)}")
            (any as? MoondropSpvSession)?.let { spv -> for ((id, bytes) in spv.answered) appendLine("  ${id.toString(16)}: ${hex(bytes)}") }
        }
    }
}
