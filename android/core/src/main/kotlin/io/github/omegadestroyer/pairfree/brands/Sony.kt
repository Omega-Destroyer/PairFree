package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.eq.SonyBandEq
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.sony.SonyFunction
import io.github.omegadestroyer.pairfree.protocol.sony.SonyModels
import io.github.omegadestroyer.pairfree.protocol.sony.SonyOut
import io.github.omegadestroyer.pairfree.protocol.sony.SonySession
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.sony.SonyWire
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

/** Sony (docs/sony/PROTOCOL.md). */
object SonySpec : BrandSpec(Brand.SONY) {
    override val officialApp = "Sony | Sound Connect"

    /** A WF-C500 pairs with the class 0x1F00 (uncategorised) on some phones (issue #202); Sony's own service tells it from a Sony phone or camera. */
    override val matchesWithoutAudioClass = true

    override val rowFormat get() = SonyRowFormat

    override fun eqNote(device: Paired): EqNote = EqNote.SONY_NONE

    override fun paired(address: String, name: String, uuids: List<String>): Paired? =
        SonyModels.identify(name, uuids)?.let { Paired(address, name, Brand.SONY, it.service, it.model?.name) }

    /** By the model name the earbuds give, else their Bluetooth name; one battery is headphones. */
    override fun model(device: Paired, state: EarbudState): Model? =
        SonyModels.model(state.firmware?.code ?: device.model ?: device.name, if (state.supports(Command.BATTERY_RIGHT)) Form.EARBUDS else Form.HEADPHONES)

    override fun driver(device: Paired, host: DriverHost): BrandDriver = SonyDriver(host, device)

    override fun recordedModel(code: String?): Model? = code?.let { SonyModels.model(it) }
    override val recordedUnmatched: String get() = "Sony earbuds or headphones (model not matched)"

    /** Sony's earbuds say only in their replies. */
    override fun noiseOffline(device: Paired): List<NoiseChoice>? = null

    override val mayHaveNoise: Boolean get() = true

    override fun mayHaveEq(device: Paired): Boolean = true

    /**
     * Sony's app (Sound Connect 13.3.0, read 2026-12-03, issue #128) opens the serial channel while the phone's A2DP profile has the earbuds, and while its LE Audio profile
     * has them (set 2) Sony's own GATT service instead, with the same frames (docs/sony/PROTOCOL.md): three tries 2 s apart, and the serial channel when LE Audio is not
     * connected or the service is not there. PairFree does the same, and also falls back to the serial channel when the GATT tries fail (its own addition: the app has none).
     */
    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        // What the last channel of these earbuds was told: to drop the GATT link (wait before opening again) and which route to reconnect over.
        val last = lastSessions.remove(device.address)
        if (last?.dropRequested == true) {
            env.note("the earbuds asked to drop the GATT link: waiting $DROP_WAIT_MS ms before opening again")
            delay(DROP_WAIT_MS)
        }
        if (last?.reconnectRoute == 0) env.note("the earbuds named the serial channel for this connection")
        if (last?.reconnectRoute != 0 && transport.hasLe && SonyModels.tableSetOf(device.service) == 2 && leAudioNow(transport, device.address)) {
            val spec = GattSpec(
                GattUuids(SonyWire.GATT_SERVICE, SonyWire.GATT_NOTIFY, SonyWire.GATT_WRITE, 517),
                writeNoResponse = true,
                lengthCharacteristic = SonyWire.GATT_LENGTH,
                mtuDelayMs = 1_050,
            )
            for (attempt in 1..GATT_TRIES) {
                currentCoroutineContext().ensureActive()
                try {
                    env.note("LE Audio is on: Sony's GATT service, try $attempt of $GATT_TRIES")
                    return env.hold(transport.gatt(transport.at(device.address), spec, env.linkLog)).apply { connect() }
                } catch (e: IOException) {
                    env.note("failed: ${io.github.omegadestroyer.pairfree.protocol.ConnectionReport.describe(e)}")
                    if (attempt < GATT_TRIES) delay(2_000)
                }
            }
            env.note("no answer over GATT; trying the serial channel")
        }
        return super.open(env, device, driver)
    }

    /** Whether the LE Audio profile has the earbuds; the phone's profile proxy may take a moment to arrive, so it is asked for up to 2 s. */
    private suspend fun leAudioNow(transport: Transport, address: String): Boolean {
        repeat(8) {
            transport.leAudioConnected(address)?.let { return it }
            delay(250)
        }
        return false
    }

    private const val GATT_TRIES = 3

    /** How long to wait after the earbuds ask for the GATT link to go; the app's own wait was not read, so this is PairFree's. */
    private const val DROP_WAIT_MS = 5_000L

    /** The session of each earbuds' last channel, for what it learned about the next one (touched when a channel opens, one at a time per earbuds). */
    private val lastSessions = HashMap<String, SonySession>()

    internal fun remember(address: String, session: SonySession) {
        lastSessions[address] = session
    }
}

/** Sony earbuds and headphones ([SonySession], which is its own talk). */
class SonyDriver(host: DriverHost, private val device: Paired) : TalkDriver<SonyOut, SonySession>(host) {
    /** The session of the channel now or last open; for the device report. */
    val session: SonySession? get() = talk

    override fun talk(opened: ControlLink): SonySession =
        SonySession(SonyModels.tableSetOf(device.service), SonyModels.of(device.model)).also { SonySpec.remember(device.address, it) }

    /**
     * Sony's earbuds notify every change of their EQ (EQEBB_NTFY_PARAM), and Sony's app updates its EQ on each one
     * (13.3.0, read 2026-11-11; docs/sony/PROTOCOL.md): so does the Sound tab.
     */
    override val followsEqReports: Boolean get() = true

    /** Sony's EQ target hands over message payloads; they go through the talk's queue. */
    override fun sendEq(frames: List<ByteArray>) {
        val talk = talk ?: return
        if (send(talk, frames.mapNotNull(SonyBandEq::decode), emptyList())) eqIs(talk.eq, followsEqReports)
    }

    /** Sony earbuds list their presets and bands as they answer; the EQ opens once they have, and again if what they listed changes. */
    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val session = session ?: return null
        val eq = session.eq ?: return null
        if (eq.steps == null || eq.bands == null) return null
        val band = SonyBandEq(session, eq)
        val target = BandEqTarget(band)
        // A layout of its own per band set, so profiles saved for one model's bands stay with it.
        return EqSource(listOf(device.address, session, eq.presets, eq.bands, eq.steps), target.layout, target) { current ->
            this.session?.eq?.let { band.report(it) }?.let { target.reportedAs(it, current) }
        }
    }

    override fun report(info: ReportInfo): String? {
        val session = session ?: return null
        return buildString {
            reportHead(info)
            appendLine("Brand:           Sony")
            appendLine("Model:           ${session.modelName ?: session.model?.name ?: "unknown"}")
            appendLine("Firmware:        ${session.firmware ?: "unknown"}")
            appendLine("Table set:       ${session.tableSet} (service ${info.device?.service ?: "unknown"})")
            reportApp(info)
            appendLine()
            val names = if (session.tableSet == 1) SonyFunction.Set1.NAMES else SonyFunction.Set2.NAMES
            appendLine("Functions the earbuds list (data/sony/functions.json):")
            session.functions.sorted().forEach { appendLine("  ${it.hexText(2)} ${names[it] ?: "unknown"}") }
            appendLine()
            appendLine("The last message of each kind they sent (table, command, type: payload as hex):")
            reportReplies(session.replies)
        }
    }
}
