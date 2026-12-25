package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.ConnectionReport
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.kz.KzGaiaTalk
import io.github.omegadestroyer.pairfree.protocol.kz.KzJieLiTalk
import io.github.omegadestroyer.pairfree.protocol.kz.KzModel
import io.github.omegadestroyer.pairfree.protocol.kz.KzModels
import io.github.omegadestroyer.pairfree.protocol.kz.KzTalk
import io.github.omegadestroyer.pairfree.protocol.kz.KzWire
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

/**
 * KZ Audio's earbuds (KZ Carol and KZ Carol Pro) from KZ Audio 1.0.8 (docs/kz/PROTOCOL.md): both of the app's bundled control stacks, JieLi RCSP
 * (`jie_li`) and Qualcomm GAIA (`qualcomm_re`), are tried over the serial service and over Bluetooth LE, JieLi first. The app binds neither stack to a
 * model name; the model list comes from its product tables (data/kz/research/models.json). Not tried on any device. Never sent: factory reset, format,
 * file deletes, reboot, every OTA/upgrade command and the JieLi composite name-change-and-reboot (the talks' closed lists).
 */
object KzSpec : BrandSpec(Brand.KZ) {
    override val officialApp = "KZ Audio"

    /** The words and confirmations of the brand's rows: data/kz/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.KzRows.data

    override val offersRecording: Boolean get() = false

    override val mayHaveNoise: Boolean get() = true

    override fun mayHaveEq(device: Paired): Boolean = true

    /** Both stacks may be reached over Bluetooth LE: a scan finds the earbuds when the classic address does not answer. */
    override fun needsScan(device: Paired): Boolean = !device.wired

    private fun lookup(name: String): KzModel? {
        val trimmed = name.trim()
        val stripped = if (trimmed.startsWith("KZ ", ignoreCase = true)) trimmed.substring(3).trim() else trimmed
        return KzModels.fromName(trimmed) ?: KzModels.fromName(stripped)
    }

    private fun product(device: Paired): KzModel? = KzModels.ALL.firstOrNull { it.name == device.model } ?: lookup(device.name)

    /**
     * A product of the app's tables by its Bluetooth name, or any device whose name holds "KZ" (the session works from the replies, so an unlisted one
     * still gets what its earbuds answer). The serial service is the standard one the earbuds list, else GAIA's legacy service when that is the one they
     * list, else the standard one (KZ Audio's RfcommClient prefers SPP, then the legacy UUID).
     */
    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = KzModels.fromName(name)
        if (known == null && !name.contains("KZ", ignoreCase = true)) return null
        val list = uuids.map { it.lowercase() }
        val service = if (KzWire.JIELI_SPP_UUID.lowercase() in list) KzWire.JIELI_SPP_UUID
        else if (KzWire.GAIA_LEGACY_SPP_UUID.lowercase() in list) KzWire.GAIA_LEGACY_SPP_UUID
        else KzWire.JIELI_SPP_UUID
        return Paired(address, name, brand, service, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? {
        val p = product(device)
        return if (p != null) Model(code = p.name, names = p.names, family = "KZ", form = Form.EARBUDS)
        else Model(code = device.name, names = listOf(device.name), family = "KZ", form = Form.EARBUDS)
    }

    /** The modes and the equalizer are only known from the earbuds' replies or their app's tables; the screens show them as they answer. */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = null

    override fun driver(device: Paired, host: DriverHost): BrandDriver = KzDriver(host, product(device))

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        val kz = driver as? KzDriver
        kz?.noteSilence()
        val skip = kz?.silentRoutes.orEmpty().let { if (it.containsAll(ROUTES)) emptySet() else it }
        if (skip.size != kz?.silentRoutes?.size) kz?.silentRoutes?.clear()
        fun opened(route: String, link: ControlLink): ControlLink = link.also { kz?.route = route }

        // The serial channel first: JieLi on the standard SPP UUID, then GAIA on the UUID the earbuds list (SPP if there, else GAIA's legacy UUID).
        if (ROUTE_JIELI_SERIAL !in skip) {
            try {
                env.note("KZ JieLi RCSP over serial ${KzWire.JIELI_SPP_UUID}")
                val classic = env.hold(transport.serial(device.address, KzWire.JIELI_SPP_UUID, env.linkLog))
                try {
                    classic.connect()
                    return opened(ROUTE_JIELI_SERIAL, classic)
                } catch (e: IOException) {
                    classic.close()
                    throw e
                }
            } catch (e: IOException) {
                env.note("failed: ${ConnectionReport.describe(e)}")
            }
            currentCoroutineContext().ensureActive()
        }
        if (ROUTE_GAIA_SERIAL !in skip) {
            val uuid = device.service ?: KzWire.JIELI_SPP_UUID
            try {
                env.note("KZ Qualcomm GAIA over serial $uuid")
                val classic = env.hold(transport.serial(device.address, uuid, env.linkLog))
                try {
                    classic.connect()
                    return opened(ROUTE_GAIA_SERIAL, classic)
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
        val jieliSpec = GattSpec(GattUuids(KzWire.JIELI_SERVICE_UUID, KzWire.JIELI_NOTIFY_UUID, KzWire.JIELI_WRITE_UUID, KzWire.JIELI_MTU), writeNoResponse = true)
        val gaiaSpec = GattSpec(GattUuids(KzWire.GAIA_SERVICE_UUID, KzWire.GAIA_RESPONSE_UUID, KzWire.GAIA_COMMAND_UUID, KzWire.GAIA_MTU), writeNoResponse = true)

        if (ROUTE_JIELI_LE_CLASSIC !in skip) {
            try {
                env.note("KZ JieLi RCSP over LE on the classic address")
                val gatt = env.hold(transport.gatt(transport.at(device.address), jieliSpec, env.linkLog))
                return opened(ROUTE_JIELI_LE_CLASSIC, gatt.apply { connect() })
            } catch (e: IOException) {
                env.log?.invoke("JieLi LE on the classic address: ${e.message}")
                env.note("failed: ${ConnectionReport.describe(e)}")
            }
            currentCoroutineContext().ensureActive()
        }
        if (ROUTE_GAIA_LE_CLASSIC !in skip) {
            try {
                env.note("KZ Qualcomm GAIA over LE on the classic address")
                val gatt = env.hold(transport.gatt(transport.at(device.address), gaiaSpec, env.linkLog))
                return opened(ROUTE_GAIA_LE_CLASSIC, gatt.apply { connect() })
            } catch (e: IOException) {
                env.log?.invoke("GAIA LE on the classic address: ${e.message}")
                env.note("failed: ${ConnectionReport.describe(e)}")
            }
            currentCoroutineContext().ensureActive()
        }
        val scanNeeded = ROUTE_JIELI_LE_SCAN !in skip || ROUTE_GAIA_LE_SCAN !in skip
        if (!scanNeeded) throw NotFound()
        if (!transport.mayScan) throw ScanNotAllowed()
        val names = (product(device)?.names.orEmpty() + device.name).distinct()
        val found = transport.findNamedLe(names, device.address, env.linkLog) ?: throw NotFound()
        if (ROUTE_JIELI_LE_SCAN !in skip) {
            try {
                env.note("KZ JieLi RCSP over LE on the address the scan found")
                val gatt = env.hold(transport.gatt(found, jieliSpec, env.linkLog))
                return opened(ROUTE_JIELI_LE_SCAN, gatt.apply { connect() })
            } catch (e: IOException) {
                env.log?.invoke("JieLi LE after scan: ${e.message}")
                env.note("failed: ${ConnectionReport.describe(e)}")
                currentCoroutineContext().ensureActive()
            }
        }
        env.note("KZ Qualcomm GAIA over LE on the address the scan found")
        val gatt = env.hold(transport.gatt(found, gaiaSpec, env.linkLog))
        return opened(ROUTE_GAIA_LE_SCAN, gatt.apply { connect() })
    }

    /** The routes [open] tries, in its order: what the device report names as the channel that opened. */
    const val ROUTE_JIELI_SERIAL = "JieLi RCSP over serial (RFCOMM), SPP UUID"
    const val ROUTE_GAIA_SERIAL = "Qualcomm GAIA over serial (RFCOMM)"
    const val ROUTE_JIELI_LE_CLASSIC = "JieLi RCSP over LE GATT on the classic address"
    const val ROUTE_GAIA_LE_CLASSIC = "Qualcomm GAIA over LE GATT on the classic address"
    const val ROUTE_JIELI_LE_SCAN = "JieLi RCSP over LE GATT on the address a scan found"
    const val ROUTE_GAIA_LE_SCAN = "Qualcomm GAIA over LE GATT on the address a scan found"
    private val ROUTES = setOf(
        ROUTE_JIELI_SERIAL, ROUTE_GAIA_SERIAL, ROUTE_JIELI_LE_CLASSIC, ROUTE_GAIA_LE_CLASSIC, ROUTE_JIELI_LE_SCAN, ROUTE_GAIA_LE_SCAN,
    )
}

/** A KZ earbud: whoever answers first, [KzJieLiTalk] or [KzGaiaTalk], over the channel the route opened. */
internal class KzDriver(host: DriverHost, private val product: KzModel?) : TalkDriver<ByteArray, KzTalk>(host) {
    /** The route of the channel now or last open ([KzSpec.open]). */
    var route: String? = null

    /** The routes whose channel stayed silent through the negotiation; [KzSpec.open] skips them. */
    val silentRoutes: MutableSet<String> = mutableSetOf()

    /** Notes the last channel's route as silent when its session gave up on it for saying nothing. */
    fun noteSilence() {
        val last = talk ?: return
        val r = route ?: return
        if (last.closeRequested()) silentRoutes += r
    }

    override fun talk(opened: ControlLink): KzTalk? = when (route) {
        KzSpec.ROUTE_GAIA_SERIAL -> KzGaiaTalk(product, classic = true)
        KzSpec.ROUTE_GAIA_LE_CLASSIC, KzSpec.ROUTE_GAIA_LE_SCAN -> KzGaiaTalk(product, classic = false)
        else -> KzJieLiTalk(product)
    }

    /** Both stacks' apps follow the earbuds' own equalizer reports (JieLi `onEqChange`, GAIA v3 MUSIC notifications). */
    override val followsEqReports: Boolean get() = true

    /** The Sound tab opens once the earbuds have reported an equalizer; the band count and presets come from them. */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq: BandEq = talk?.bandEq?.takeIf { it.available } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    /** The equalizer goes out through the talk's queue, one message after another; a newer curve replaces what is left of an older one. */
    override fun sendEq(frames: List<ByteArray>) {
        val t = talk ?: return
        if (!host.connected) return
        if (send(t, frames, reads = emptyList(), replaces = EQ_WRITE)) publish(t)
    }

    override fun report(info: ReportInfo): String? {
        val t = talk ?: return null
        val gaia = t as? KzGaiaTalk
        fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        return buildString {
            reportHead(info)
            appendLine("Brand:           KZ Audio")
            appendLine("Model:           ${product?.name ?: "not in PairFree's table"}")
            appendLine("Protocol:        ${t.protocolName}")
            appendLine("Firmware:        ${t.state.firmware?.version ?: "unknown"}")
            if (gaia != null) {
                appendLine("GAIA family:     ${gaia.family ?: "unknown"} (api version ${gaia.protocolVersion ?: "unknown"}.${gaia.apiMinor ?: "unknown"})")
                appendLine("GAIA version:    ${gaia.gaiaVersion ?: "unknown"}")
                appendLine("App version:     ${gaia.appVersion ?: "unknown"}")
                appendLine("Features:        ${gaia.features.entries.joinToString { "${it.key}:v${it.value}" }.ifEmpty { "none listed" }}")
            }
            reportApp(info)
            appendLine("Channel:         ${route ?: "unknown"}")
            if (silentRoutes.isNotEmpty()) appendLine("Silent before:   ${silentRoutes.joinToString()}")
            reportTraffic()
            val first = hex(t.firstBytes)
            appendLine("Bytes received:  ${t.received} (${t.framesRead} messages read)${if (first.isEmpty()) "" else ", starting $first"}")
            appendLine("Last sent:       ${t.sentFrames.joinToString(" ").ifEmpty { "nothing" }}")
            appendLine()
            appendLine("The last answer to each read PairFree made (id: payload as hex):")
            for ((id, bytes) in t.answered) appendLine("  $id: ${hex(bytes)}")
        }
    }
}
