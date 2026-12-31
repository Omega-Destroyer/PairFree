package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.ConnectionReport
import io.github.omegadestroyer.pairfree.protocol.Conversation
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.TalkWire
import io.github.omegadestroyer.pairfree.protocol.boat.BoatAirohaTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatBesTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatCaseAdvert
import io.github.omegadestroyer.pairfree.protocol.boat.BoatCaseTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatBluetrumTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatCevaTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatJieliTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatModel
import io.github.omegadestroyer.pairfree.protocol.boat.BoatModels
import io.github.omegadestroyer.pairfree.protocol.boat.BoatTalk
import io.github.omegadestroyer.pairfree.protocol.boat.BoatWire
import io.github.omegadestroyer.pairfree.protocol.boat.BoatWuqiTalk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.io.IOException

/**
 * boAt's earbuds, headphones and neckbands as boAt Hearables drives them (docs/boat/PROTOCOL.md): six chip families, told apart by the service the earbuds advertise and else by
 * the model's name. A name with the word "boAt" that the table lacks is tried as its services say, else as a Bluetrum product. Factory reset and firmware update are never built. Not
 * tried on any device.
 */
object BoatSpec : BrandSpec(Brand.BOAT) {
    override val officialApp = "boAt Hearables"

    /** The words and confirmations of the brand's rows: data/boat/rows.json, made into Kotlin by tools/gen_brand_rows.py (docs/ROWS_CLEANUP.md). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.BoatRows.data

    override val offersRecording: Boolean get() = false

    override fun mayHaveEq(device: Paired): Boolean = true

    /** Only the Nirvana Crown has anything to scan for: its case advertises on its own. */
    override fun needsScan(device: Paired): Boolean = product(device)?.name == CROWN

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
            else -> product?.transport?.takeIf { it == "jieli" || it == "ceva" } ?: "bluetrum"
        }
        (driver as? BoatDriver)?.let { boat ->
            boat.family = family
            boat.caseOpener = if (product?.name == CROWN) ({ openCase(env, device) }) else null
        }
        suspend fun serial(uuid: String): ControlLink {
            env.note("boAt $family serial service $uuid")
            val link = env.hold(transport.serial(device.address, uuid, env.linkLog))
            link.connect()
            return link
        }
        if (family != "bluetrum") return serial(listed)
        // Airdopes Stride's standard serial service opens but stays silent; its owner reached it in this order (pull request #557).
        val uuidsToTry = if (product?.name == STRIDE) {
            listOf(BoatWire.BLUETRUM_UUID, BoatWire.FAST_PAIR_UUID, BoatWire.SPP_UUID)
        } else {
            listOf(BoatWire.SPP_UUID, BoatWire.BLUETRUM_UUID)
        }
        for ((index, uuid) in uuidsToTry.withIndex()) {
            try {
                return serial(uuid)
            } catch (e: IOException) {
                if (transport.notPermitted(e)) throw e
                if (index == uuidsToTry.lastIndex) throw e
                env.note("the serial service $uuid did not open; trying next")
                currentCoroutineContext().ensureActive()
            }
        }
        error("unreachable: the last service either opens or throws")
    }

    /** The charging case's own LE link, or null where none is found; the earbuds' channel never depends on it. */
    private suspend fun openCase(env: OpenEnv, device: Paired): ControlLink? {
        val transport = env.transport
        if (!transport.hasLe || !transport.mayScan) return null
        val found = transport.findBoatCase(device.address, env.linkLog) ?: return null
        val link = transport.gatt(found, caseSpec, env.linkLog)
        try {
            link.connect()
        } catch (e: IOException) {
            link.close()
            env.log?.invoke("the charging case's link did not open: ${ConnectionReport.describe(e)}")
            return null
        }
        return link
    }

    private val caseSpec = GattSpec(GattUuids(BoatCaseAdvert.SERVICE, BoatCaseAdvert.NOTIFY, BoatCaseAdvert.WRITE, CASE_MTU))

    private const val CROWN = "Nirvana Crown"
    private const val STRIDE = "Airdopes Stride"
    private const val CASE_MTU = 517
}

/** One boAt product: the [BoatTalk] of its chip family over the serial channel [BoatSpec.open] opened. */
private class BoatDriver(host: DriverHost, private val product: BoatModel?) : TalkDriver<ByteArray, BoatTalk>(host) {
    private companion object {
        const val CASE_RETRY_MS = 120_000L
    }

    /** The family of the channel now or last open. */
    var family: String? = null

    /** Opens the charging case's link, for the product that has one. */
    var caseOpener: (suspend () -> ControlLink?)? = null
    private var caseTalk: BoatCaseTalk? = null
    private var caseConversation: Conversation<ByteArray>? = null
    private var caseJob: Job? = null

    override fun talk(opened: ControlLink): BoatTalk? {
        caseJob?.cancel()
        caseJob = caseOpener?.let { open -> host.launch { keepCase(open) } }
        return earbuds()
    }

    private suspend fun keepCase(open: suspend () -> ControlLink?) {
        while (true) {
            val link = try {
                open()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                host.log?.invoke("the charging case: ${e.message}")
                null
            }
            if (link != null) {
                val case = BoatCaseTalk()
                val wire = object : TalkWire {
                    override suspend fun send(frame: ByteArray) = link.send(frame)
                    override fun reads(): Flow<ByteArray> = link.reads()
                    override fun close() = link.close()
                }
                val running = Conversation(case, wire, host.log, changed = { showCase() })
                caseTalk = case
                caseConversation = running
                try {
                    running.run()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    host.log?.invoke("the charging case's link ended: ${e.message}")
                } finally {
                    link.close()
                    caseConversation = null
                    caseTalk = null
                    showCase()
                }
            }
            delay(CASE_RETRY_MS)
        }
    }

    private fun showCase() {
        val current = talk ?: return
        host.settings.value = current.groups + caseTalk?.groups.orEmpty()
    }

    override fun publish(talk: BoatTalk) {
        super.publish(talk)
        showCase()
    }

    override fun changeSetting(change: SettingChange) {
        val case = caseTalk
        if (case != null && change.key.startsWith("boat_case_")) {
            val out = case.change(change) ?: return
            val running = caseConversation ?: return
            running.send(out)
            val reads = case.takeReadBacks()
            host.launch {
                delay(io.github.omegadestroyer.pairfree.bluetooth.EarbudsConnection.READ_BACK_MS)
                running.send(reads)
            }
            showCase()
            return
        }
        super.changeSetting(change)
    }

    private fun earbuds(): BoatTalk? = when (family ?: product?.transport) {
        "wuqi" -> BoatWuqiTalk(product)
        "bes" -> BoatBesTalk(product)
        "airoha" -> BoatAirohaTalk(product)
        "jieli" -> BoatJieliTalk(product)
        "ceva" -> BoatCevaTalk(product)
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
            appendLine("Charging case:   ${caseTalk?.let { c -> "linked, ${c.received} bytes received, ${if (c.answering) "answering" else "silent"}" } ?: if (caseOpener == null) "none" else "not linked"}")
            appendLine("Bytes received:  ${current.received}")
            reportTraffic()
            appendLine()
            appendLine("The last answer to each read PairFree made (family and command: bytes as hex):")
            for ((id, bytes) in current.answered) appendLine("  $id: ${hex(bytes)}")
            reportApp(info)
        }
    }
}
