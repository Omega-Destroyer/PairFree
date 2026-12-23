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
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoAirohaTalk
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoJuxinTalk
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModel
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModels
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoNames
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

    override fun driver(device: Paired, host: DriverHost): BrandDriver = TozoEitherDriver(host, product(device))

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
        val mark = env.transport.findTozoMark(device.address, env.linkLog)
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

    private val juxinSpec = GattSpec(
        GattUuids(TozoWire.JUXIN_SERVICE, TozoWire.JUXIN_NOTIFY, TozoWire.JUXIN_WRITE, TozoWire.MTU),
        writeNoResponse = false,
        discoverFirst = true,
    )

    /** A GATT channel on the classic address, else on the address a named scan finds. */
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
            val found = transport.findNamedLe(listOf(device.name), device.address, env.linkLog) ?: throw NotFound()
            env.note("$what over LE on the address the scan found")
            link = gatt(found).apply { connect() }
            tozo?.route = "GATT over LE on the address a scan found"
        }
        return link
    }
}

/**
 * The driver of one TOZO pair, which keeps what the two stacks share (the product, the route, the advert's mark) and hands the channel to the stack that opened: the unified
 * one ([TozoDriver]), the Airoha SDK one ([TozoAirohaDriver]; [open] sets [useAiroha]) or JuXin's ([TozoJuxinDriver]; [useJuxin]).
 */
class TozoEitherDriver(host: DriverHost, var product: TozoModel?) : BrandDriver(host) {
    /** The route of the channel now or last open, for the device report. */
    var route: String? = null

    /** The mark the advert carried, for the device report, and whether the scan for it has been tried on this connection. */
    var markSeen: String? = null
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
    override fun talk(opened: ControlLink): TozoSession = TozoSession(shared.product)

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
