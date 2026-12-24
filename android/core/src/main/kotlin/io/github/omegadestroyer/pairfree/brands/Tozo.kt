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
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.Conversation
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.TalkWire
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoAirohaTalk
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoCaseSession
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoJuxinTalk
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModel
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModels
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoNames
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoSession
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoWire
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.io.IOException

/**
 * TOZO's earbuds, controlled as the TOZO Tech app does for the products on its unified Bluetooth LE protocol (docs/tozo/PROTOCOL.md): one GATT service whose
 * `b611` characteristic takes the frames and `b612` sends the answers. Recognised by the brand word in the Bluetooth name (the app's own name table lives on its
 * server, which asks for a signed request); the product's mark, which names its features in the app's function table, is read from the earbuds' advert where
 * the user allows scanning, and the session works from the earbuds' answers where it is not known. The 25 products the server puts on the app's Airoha SDK
 * stack are driven over Airoha's serial service ([TozoAirohaTalk]: batteries, noise control, touch buttons and the equalizer), the 3 on JuXin's own `faa0` stack over its BLE service ([TozoJuxinTalk]); the speakers and the charging cases are not built (data/completeness.json). Not tried on any device.
 */
/** A product PairFree refuses (a speaker, a charging case), which no other channel is tried for. */
private class Refused(message: String) : IOException(message)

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
        val known = TozoModels.fromName(name) ?: TozoNames.byName(name)
        if (known == null && !name.contains("TOZO", ignoreCase = true)) return null
        // a pair that lists Airoha's serial service may be on the Airoha SDK stack; only the product's mark tells (27 other products of an Airoha chip are unified), so it is a candidate
        val airoha = uuids.any { it.equals(JblRace.SPP_UUID, ignoreCase = true) }
        return Paired(address, name, brand, if (airoha) JblRace.SPP_UUID else null, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? =
        Model("TOZO", listOf(device.name), "TOZO", form = Form.EARBUDS)

    override fun driver(device: Paired, host: DriverHost): BrandDriver = TozoEitherDriver(host, product(device), device.address)

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        val tozo = driver as? TozoEitherDriver
        // A pair that lists Airoha's serial service may be on the app's Airoha SDK stack (docs/tozo/PROTOCOL.md section 10); the product's mark, from the advert, tells, so it is read first.
        val candidate = device.service == JblRace.SPP_UUID
        if (candidate && tozo != null && tozo.product == null && !tozo.markTried && transport.mayScan && transport.hasLe) readMark(env, device, tozo)
        when (tozo?.product?.stack) {
            "airoha" -> return openAiroha(env, device, tozo)
            "juxin" -> return openJuxin(env, device, tozo)
        }
        if (!transport.hasLe && !candidate) throw IOException("Bluetooth LE is unavailable on this system")
        if (!candidate) {
            if (tozo?.product != null) return openUnified(env, device, tozo)
            // a product PairFree cannot name: the unified channel, and JuXin's service when the earbuds have no unified one (the 3 products on it are named in the server's list only by their mark)
            try {
                return openUnified(env, device, tozo)
            } catch (e: IOException) {
                if (transport.notPermitted(e) || e is ScanNotAllowed || e is NotFound || e is Refused) throw e
                env.note("the unified channel did not open (${ConnectionReport.describe(e)}); trying JuXin's service")
                currentCoroutineContext().ensureActive()
                return openJuxin(env, device, tozo)
            }
        }
        // the mark is not known and the pair lists Airoha's service: the unified channel first, and the Airoha serial one when that does not open
        try {
            return openUnified(env, device, tozo)
        } catch (e: IOException) {
            if (transport.notPermitted(e)) throw e
            env.note("the unified channel did not open (${ConnectionReport.describe(e)}); trying Airoha's serial service")
            currentCoroutineContext().ensureActive()
            return openAiroha(env, device, tozo)
        }
    }

    /** The product's mark from the earbuds' advert, the app's way of naming it; null when none was seen. A speaker or a charging case is refused. */
    private suspend fun readMark(env: OpenEnv, device: Paired, tozo: TozoEitherDriver) {
        tozo.markTried = true
        currentCoroutineContext().ensureActive()
        val seen = env.transport.findTozoAdvert(device.address, env.linkLog)
        tozo.advertTarget = seen?.target
        val mark = seen?.mark
        val model = mark?.let { TozoModels.fromMark(it) }
        tozo.markSeen = mark
        if (model != null) {
            if (model.kind != "earbuds") throw Refused("This TOZO product (mark $mark) is a ${model.kind}, which PairFree does not offer yet")
            tozo.product = model
        }
    }

    /** The Airoha SDK stack: Airoha's serial service on the classic address, as the app's SDK connects (`com.airoha.liblinker`). */
    private suspend fun openAiroha(env: OpenEnv, device: Paired, tozo: TozoEitherDriver?): ControlLink {
        env.note("TOZO Airoha SDK stack over the serial service ${JblRace.SPP_UUID}")
        val link = env.hold(env.transport.serial(device.address, JblRace.SPP_UUID, env.linkLog)).apply { connect() }
        tozo?.route = "Airoha serial service"
        tozo?.useAiroha = true
        return link
    }

    private suspend fun openUnified(env: OpenEnv, device: Paired, tozo: TozoEitherDriver?): ControlLink {
        val link = openGatt(env, device, tozo, unifiedSpec, "TOZO unified protocol")
        tozo?.caseOpener = { openCase(env, tozo) }
        // The product's mark, once, from the earbuds' advert; without it the session works from the earbuds' answers.
        val transport = env.transport
        if (tozo != null && tozo.product == null && !tozo.markTried && transport.mayScan) {
            try {
                readMark(env, device, tozo)
            } catch (e: IOException) {
                link.close()
                throw e
            }
        }
        return link
    }

    /**
     * The smart charging case's own link, for the earbuds that have one worth looking for (docs/tozo/PROTOCOL.md section 11): the case advertises on its own, with the
     * earbuds' id byte and a batch of 09 to 0C, and speaks the unified frames on a service of its own (`000001ff-...`). Null where none is found; the earbuds' own channel never depends on it.
     */
    private suspend fun openCase(env: OpenEnv, tozo: TozoEitherDriver): ControlLink? {
        val product = tozo.product
        val transport = env.transport
        if (!TozoCaseSession.wanted(product) || !transport.hasLe || !transport.mayScan) return null
        val found = transport.findTozoCase(product!!.mark.take(2), env.linkLog) ?: return null
        env.log?.invoke("TOZO charging case found; opening its link")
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

    /** JuXin's stack: its own BLE service (`faa0`), written with a response (the library's write type 2) (docs/tozo/PROTOCOL.md section 10.2). */
    private suspend fun openJuxin(env: OpenEnv, device: Paired, tozo: TozoEitherDriver?): ControlLink {
        val link = openGatt(env, device, tozo, juxinSpec, "TOZO JuXin stack")
        tozo?.useJuxin = true
        return link
    }

    private val unifiedSpec = GattSpec(
        GattUuids(TozoWire.SERVICE, TozoWire.NOTIFY, TozoWire.WRITE, TozoWire.MTU),
        writeNoResponse = true,
        mtuDelayMs = 500L,
        discoverFirst = true,
    )

    /** The case's own service holds the same two characteristics (`b611`, `b612`) and takes the same frames. */
    private val caseSpec = GattSpec(
        GattUuids(TozoWire.CASE_SERVICE, TozoWire.NOTIFY, TozoWire.WRITE, TozoWire.MTU),
        writeNoResponse = true,
        mtuDelayMs = 500L,
        discoverFirst = true,
    )

    private val juxinSpec = GattSpec(
        GattUuids(TozoWire.JUXIN_SERVICE, TozoWire.JUXIN_NOTIFY, TozoWire.JUXIN_WRITE, TozoWire.MTU),
        writeNoResponse = false,
        discoverFirst = true,
    )

    /** A GATT channel on the classic address, else on the address that sent the earbuds' advert (the TOZO app's way), else on the one a named scan finds. */
    private suspend fun openGatt(env: OpenEnv, device: Paired, tozo: TozoEitherDriver?, spec: GattSpec, what: String): ControlLink {
        val transport = env.transport
        if (!transport.hasLe) throw IOException("Bluetooth LE is unavailable on this system")
        fun gatt(target: LeTarget) = env.hold(transport.gatt(target, spec, env.linkLog))
        var link: ControlLink? = null
        try {
            env.note("$what over LE on the classic address")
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
            // The LE address is often not the classic one, and its advert need not carry the earbuds' name (issue #498): the advert that names the classic address comes first.
            if (tozo != null && tozo.advertTarget == null && !tozo.markTried) readMark(env, device, tozo)
            val advertised = tozo?.advertTarget
            if (advertised == null) env.note("no TOZO advert carried this pair's address")
            val found = advertised ?: transport.findNamedLe(listOf(device.name), device.address, env.linkLog) ?: throw NotFound()
            val how = if (advertised != null) "the address that sent the earbuds' advert" else "the address the scan found"
            env.note("$what over LE on $how")
            link = gatt(found).apply { connect() }
            tozo?.route = "GATT over LE on $how"
        }
        return link
    }
}

/**
 * The driver of one TOZO pair, which keeps what the two stacks share (the product, the route, the advert's mark) and hands the channel to the stack that opened: the unified
 * one ([TozoDriver]), the Airoha SDK one ([TozoAirohaDriver]; [open] sets [useAiroha]) or JuXin's ([TozoJuxinDriver]; [useJuxin]).
 */
class TozoEitherDriver(host: DriverHost, var product: TozoModel?, val address: String = "") : BrandDriver(host) {
    /** Opens the charging case's link, as the channel that opened left it; null where the earbuds have no case to look for. */
    var caseOpener: (suspend () -> ControlLink?)? = null

    /** The route of the channel now or last open, for the device report. */
    var route: String? = null

    /** The mark the advert carried, for the device report, and whether the scan for it has been tried on this connection. */
    var markSeen: String? = null
    /** Where the earbuds' advert came from, once one carrying this pair's address was heard. */
    var advertTarget: LeTarget? = null
    var markTried: Boolean = false

    /** True when the Airoha serial channel opened. */
    var useAiroha: Boolean = false

    /** True when JuXin's channel opened. */
    var useJuxin: Boolean = false

    private val unified = TozoDriver(host, this)
    private val airoha = TozoAirohaDriver(host, this)
    private val juxin = TozoJuxinDriver(host, this)
    private var active: BrandDriver = unified

    override suspend fun serve(opened: ControlLink) {
        active = if (useAiroha) airoha else if (useJuxin) juxin else unified
        active.serve(opened)
    }

    override fun set(command: Command, payload: IntArray) = active.set(command, payload)

    override fun changeSetting(change: io.github.omegadestroyer.pairfree.protocol.SettingChange) = active.changeSetting(change)

    override fun sendEq(frames: List<ByteArray>) = active.sendEq(frames)

    override fun eqSource(device: Paired, model: Model?): EqSource? = active.eqSource(device, model)

    override fun report(info: ReportInfo): String? = active.report(info)
}

/** A TOZO product on the unified protocol: [TozoSession] over the unified service, the Sound tab's equalizer where the earbuds have one. */
private class TozoDriver(host: DriverHost, val shared: TozoEitherDriver) : TalkDriver<ByteArray, TozoSession>(host) {
    private var caseTalk: TozoCaseSession? = null
    private var caseConversation: Conversation<ByteArray>? = null
    private var caseJob: Job? = null

    override fun talk(opened: ControlLink): TozoSession {
        val session = TozoSession(shared.product)
        caseJob?.cancel()
        caseJob = shared.caseOpener?.let { open -> host.launch { keepCase(open) } }
        return session
    }

    /**
     * The charging case beside the earbuds: found by its advert, kept open as long as the connection is, and looked for again a couple of minutes after it was not found
     * or closed (a case in the pocket sleeps). The earbuds' rows never wait for it.
     */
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
                val product = shared.product
                val talk = TozoCaseSession(TozoCaseSession.caseOf(product?.mark?.take(2).orEmpty()), shared.address) {
                    host.localTime()?.let { byteArrayOf((it.year - 2000).toByte(), it.month.toByte(), it.day.toByte(), it.hour.toByte(), it.minute.toByte(), it.second.toByte()) }
                }
                val wire = object : TalkWire {
                    override suspend fun send(frame: ByteArray) = link.send(frame)
                    override fun reads(): Flow<ByteArray> = link.reads()
                    override fun close() = link.close()
                }
                var told = false
                val running = Conversation(talk, wire, host.log, changed = {
                    // The case has named its earbuds: these are this pair's, which the app then tells the earbuds; another pair's case is let go.
                    if (talk.pairedWith != null && !told) {
                        if (talk.mine) {
                            told = true
                            this.talk?.let { send(it, it.caseLinked(true), reads = emptyList()) }
                        } else {
                            link.close()
                        }
                    }
                    showCase()
                })
                caseTalk = talk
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
                    if (told) this.talk?.let { send(it, it.caseLinked(false), reads = emptyList()) }
                    showCase()
                }
            }
            delay(CASE_RETRY_MS)
        }
    }

    /** The earbuds' rows with the case's after them. */
    private fun showCase() {
        val current = talk ?: return
        host.settings.value = current.groups + caseTalk?.groups.orEmpty()
    }

    override fun publish(talk: TozoSession) {
        super.publish(talk)
        showCase()
    }

    override fun changeSetting(change: SettingChange) {
        val case = caseTalk
        if (case != null && change.key.startsWith("tozo_case_")) {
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

    private companion object {
        const val CASE_RETRY_MS = 120_000L
    }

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
        val product = shared.product
        return buildString {
            reportHead(info)
            appendLine("Brand:           TOZO")
            appendLine("Product mark:    ${product?.mark ?: shared.markSeen ?: "not read"}${product?.let { " (${it.chip} chip, ${it.stack} stack, touch version ${it.touch})" } ?: ""}")
            appendLine("Channel:         ${shared.route ?: "unknown"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.number(Command.BATTERY_LEFT) ?: "-"}/${current.state.number(Command.BATTERY_RIGHT) ?: "-"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Charging case:   ${caseTalk?.let { c -> "linked, ${c.received} bytes received, rows: ${c.groups.flatMap { it.settings }.joinToString { it.key }.ifEmpty { "none" }}" } ?: if (shared.caseOpener == null) "not looked for" else "not linked"}")
            appendLine("Bytes received:  ${current.received}")
            appendLine("Last sent:       ${current.sentFrames.joinToString(" ").ifEmpty { "nothing" }}")
            appendLine()
            appendLine("The last answer to each read PairFree made (command: payload as hex):")
            for ((id, bytes) in current.answered) appendLine("  ${id.toString(16).padStart(4, '0')}: ${hex(bytes)}")
            reportApp(info)
        }
    }
}

/** A TOZO product on the Airoha SDK stack: [TozoAirohaTalk], the unified session's screens over Airoha's RACE (docs/tozo/PROTOCOL.md section 10). */
private class TozoAirohaDriver(host: DriverHost, val shared: TozoEitherDriver) : TalkDriver<RacePacket, TozoAirohaTalk>(host) {
    override fun talk(opened: ControlLink): TozoAirohaTalk = TozoAirohaTalk(shared.product)

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val eq = talk?.takeIf { it.eqBandsHz.isNotEmpty() && it.eqReport != null } ?: return null
        val target = BandEqTarget(eq)
        return EqSource(eq.eqPresetNames to eq.eqBandsHz, target.layout, target) { existing -> eq.eqReport?.let { target.reportedAs(it, existing) } }
    }

    /** The first frames of the curve's flow (the later steps follow as the earbuds answer), as RACE. */
    override fun sendEq(frames: List<ByteArray>) {
        val current = talk ?: return
        if (!host.connected) return
        val parser = RaceParser()
        if (send(current, frames.flatMap { parser.feed(it) }, reads = emptyList(), replaces = EQ_WRITE)) publish(current)
    }

    override fun report(info: ReportInfo): String? {
        val current = talk ?: return null
        val product = shared.product
        return buildString {
            reportHead(info)
            appendLine("Brand:           TOZO (Airoha SDK stack)")
            appendLine("Product mark:    ${product?.mark ?: shared.markSeen ?: "not read"}${product?.let { " (${it.chip} chip, ${it.stack} stack)" } ?: ""}")
            appendLine("Channel:         ${shared.route ?: "unknown"}")
            appendLine("Battery:         ${current.state.number(Command.BATTERY_LEFT) ?: "-"}/${current.state.number(Command.BATTERY_RIGHT) ?: "-"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            reportApp(info)
        }
    }
}

/** A TOZO product on JuXin's own stack: [TozoJuxinTalk], the unified session's screens over the vendor library's frames (docs/tozo/PROTOCOL.md section 10.2). */
private class TozoJuxinDriver(host: DriverHost, val shared: TozoEitherDriver) : TalkDriver<ByteArray, TozoJuxinTalk>(host) {
    override fun talk(opened: ControlLink): TozoJuxinTalk = TozoJuxinTalk(shared.product)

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
        val product = shared.product
        return buildString {
            reportHead(info)
            appendLine("Brand:           TOZO (JuXin stack)")
            appendLine("Product mark:    ${product?.mark ?: shared.markSeen ?: "not read"}${product?.let { " (${it.chip} chip, ${it.stack} stack)" } ?: ""}")
            appendLine("Channel:         ${shared.route ?: "unknown"}")
            appendLine("Firmware:        ${current.state.firmware?.text ?: "unknown"}")
            appendLine("Battery:         ${current.state.number(Command.BATTERY_LEFT) ?: "-"}/${current.state.number(Command.BATTERY_RIGHT) ?: "-"}")
            appendLine("Settings read:   ${current.groups.flatMap { it.settings }.joinToString { it.key }}")
            appendLine("Bytes received:  ${current.received}")
            reportApp(info)
        }
    }
}
