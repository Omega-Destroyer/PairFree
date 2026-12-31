package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.EarbudsConnection
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.eq.EqTarget
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Conversation
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.EqLayout
import io.github.omegadestroyer.pairfree.protocol.FitTest
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.ReportPrivacy
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SoundpeatsBandEq
import io.github.omegadestroyer.pairfree.protocol.Talk
import io.github.omegadestroyer.pairfree.protocol.TalkWire
import io.github.omegadestroyer.pairfree.protocol.Wire
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.widget.Sub
import kotlinx.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What a brand's [BrandDriver] may use of the connection it serves ([EarbudsConnection]): the state and rows the
 * screens show, the open channel, and the scope everything one connection runs in.
 */
interface DriverHost {
    /** Gets a line per frame in debug builds; null in release builds. */
    val log: ((String) -> Unit)?

    /** What the shared screens show. */
    val state: MutableStateFlow<EarbudState>

    /** The brand's settings beyond the shared ones, as rows. */
    val settings: MutableStateFlow<List<SettingGroup>>

    /** Something of the brand's own for a screen of its own (Soundcore's state, for its touch controls). */
    val extra: MutableStateFlow<Any?>

    /** True while the channel is open. */
    val connected: Boolean

    /** The channel, open or opening; null after a disconnect. */
    val link: ControlLink?

    /** Runs [block] with the connection, so it ends when the connection does. Null when there is none. */
    fun launch(block: suspend CoroutineScope.() -> Unit): Job?

    /** Tells the Sound tab's opener that what the earbuds said about their EQ changed. */
    fun eq(event: EqEvent)

    /** Whether the phone's digital assistant is Google's (Samsung's touch-and-hold option asks). */
    fun assistantIsGoogle(): Boolean

    /** The local date and time, for the earbuds whose case keeps a clock (JBL's smart case); null where the system does not say. */
    fun localTime(): LocalTime?

    /** The system PairFree runs on. */
    val platform: PlatformInfo

    /**
     * The system's Bluetooth, for a driver whose EQ or another screen needs a second, temporary channel of its own
     * alongside the main one, briefly let go and taken back (Philips' Airoha-chip equalizer: its own app disconnects
     * the main channel before opening the chip's RACE one, docs/philips/PROTOCOL.md section 5; philips-airoha-eq in
     * data/completeness.json). Null by default: every other driver has no need of it, and nothing here changes how
     * the main channel opens or reconnects for them. [link] is already the main channel to let go of; closing it
     * (safe to call at any time) ends this connection's conversation the same way any drop does, and the existing
     * retry in [io.github.omegadestroyer.pairfree.bluetooth.EarbudsConnection] opens it again once the temporary
     * channel this gives access to has closed.
     */
    val transport: Transport? get() = null
}

/**
 * What the brands and the reports need to know about the system PairFree runs on, in words of its own: [os] for a device
 * report ("Android 16 (API 36)"), [osAndDevice] with the maker and build where a report asks for the phone,
 * [madeBySamsung] and [androidSdk] (0 off Android) for the Galaxy Buds, whose settings differ on Samsung's own phones,
 * and [host], the phone or computer itself as a connection report's line named [hostLabel] ("Phone") gives it.
 */
class PlatformInfo(val os: String, val osAndDevice: String, val madeBySamsung: Boolean, val androidSdk: Int, val hostLabel: String, val host: String)

/** What the Sound tab says while a brand's earbuds have no equalizer to show; each has a text of its own in the language file (`eq_<name>`). */
enum class EqNote {
    UNAVAILABLE, NONE, APPLE, BEATS, BOSE, CAMBRIDGE, CAMBRIDGE_CONNECT, EARFUN, JBL, NOTHING, ONEMORE, ONEPLUS, PIXEL, QCY, SENNHEISER, SONY_NONE,
    SOUNDCORE_UNCHECKED, BASEUS, SOUNDPEATS,
}

/** What changed about the earbuds' EQ, for [io.github.omegadestroyer.pairfree.eq.EqOpener]. */
enum class EqEvent {
    /** The earbuds answered what the EQ needs, or listed other bands: open it (again). */
    OPEN,

    /** More arrived for an EQ that opens from the model's table: open it again if it is open. */
    OPEN_IF_OPEN,

    /** The earbuds reported the EQ they hold: the open screen follows it. */
    REPORT,
}

/** What a device report starts with, the same for every brand. */
class ReportInfo(val device: Paired?, val version: String?, val date: String, val issues: String, platform: PlatformInfo) {
    val name: String get() = ReportPrivacy.name(device?.name.orEmpty())
    val os: String = platform.os
    val osAndPhone: String = platform.osAndDevice
}

/** A number as the reports print it in hex: small digits, zero-filled to [width] ("%02x" in Java; a negative number as its 32 bits). */
internal fun Int.hexText(width: Int, upper: Boolean = false): String = toUInt().toString(16).padStart(width, '0').let { if (upper) it.uppercase() else it }

/** Bytes as the reports print them: two hex digits each, a space between. */
internal fun ByteArray.reportHex(): String = joinToString(" ") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

/**
 * One brand's side of a connection: it talks to the earbuds over the open channel in the brand's protocol and turns what
 * they say into the [DriverHost]'s state and rows, and the screens' requests into the brand's messages. One is made for
 * each connection ([BrandSpec.driver]); its session is made anew each time the channel opens, as the earbuds start over.
 *
 * A new brand is a [BrandSpec] and a driver in this package and a line in [Brands]; nothing else in the app names it.
 */
abstract class BrandDriver(protected val host: DriverHost) {
    /** Talks to the earbuds over [opened] until the channel closes. */
    abstract suspend fun serve(opened: ControlLink)

    /** One of the shared settings ([Command]); the change shows at once and the earbuds' answer confirms it. */
    open fun set(command: Command, payload: IntArray) = Unit

    /** One of the brand's own rows ([DriverHost.settings]). */
    open fun changeSetting(change: SettingChange) = Unit

    /** What the Sound tab's [EqTarget] built for these earbuds, to go out as the brand sends it. */
    open fun sendEq(frames: List<ByteArray>) = Unit

    /** The session, when the earbuds run an ear tip fit test themselves. */
    open val fitTest: FitTest? get() = null

    /** Starts the fit test. [keepAnc] matters to SOUNDPEATS alone. */
    open fun startFitTest(keepAnc: Boolean) {
        val fit = fitTest ?: return
        val frames = fit.startFitTest() ?: return
        sendEq(frames)
        host.state.value = fit.state
    }

    /** Factory reset, where PairFree has one for the brand. Only from a confirmation the user has just accepted. */
    open fun factoryResetConfirmedByUser() = Unit

    /**
     * The brand's equalizer for the Sound tab, or null while the model or the earbuds' answers give none. By default the
     * model's own table, as SOUNDPEATS' models have it.
     */
    open fun eqSource(device: Paired, model: Model?): EqSource? =
        model?.eq?.let { layout -> BandEqTarget(SoundpeatsBandEq(layout)).let { EqSource("plain", it.layout, it) } }

    /** The device report for an issue, or null while there is nothing of the brand's to report. */
    open fun report(info: ReportInfo): String? = null

    /** The first lines of every device report. */
    protected fun StringBuilder.reportHead(info: ReportInfo, bluetoothName: Boolean = true) {
        appendLine("PairFree device report")
        appendLine("Paste this whole report into a new issue at")
        appendLine("${info.issues} to help check")
        appendLine("this model. It holds no serial number, address or other personal data.")
        appendLine()
        if (bluetoothName) appendLine("Bluetooth name:  ${info.name}")
    }

    /** The app, phone and time lines of a device report. */
    protected fun StringBuilder.reportApp(info: ReportInfo, phone: Boolean = false) {
        appendLine("App:             PairFree ${info.version}")
        appendLine("OS:              ${if (phone) info.osAndPhone else info.os}")
        appendLine("Captured:        ${info.date}")
    }

    /** A session's last answers, one per line. */
    protected fun StringBuilder.reportReplies(replies: Map<String, ByteArray>) {
        replies.forEach { (key, payload) -> appendLine("  $key: ${payload.reportHex()}") }
    }

    /**
     * Runs one packet's handling, keeping a single bad frame from killing the connection: a thrown
     * exception (other than cancellation) is logged and the frame dropped, so the channel stays open.
     * None of the device code has been tried on most models, so an unforeseen byte must not freeze it.
     */
    protected inline fun guardPacket(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            host.log?.invoke("dropped a frame: ${e.message}")
        }
    }

    /** Shows [state] and [groups] on the screens. */
    protected fun show(state: EarbudState, groups: List<SettingGroup>) {
        host.state.value = state
        host.settings.value = groups
    }

    private var eqSeen: Any? = null

    /**
     * Notes what the earbuds last said about their EQ, and tells the opener when it changed: to open the EQ, and with
     * [follow] to bring an open screen up to what they hold now.
     */
    protected fun eqIs(value: Any?, follow: Boolean = false) {
        if (eqSeen == value) return
        eqSeen = value
        host.eq(EqEvent.OPEN)
        if (follow) host.eq(EqEvent.REPORT)
    }
}

/**
 * The driver of a brand whose conversation is a [Talk]: the one loop every brand shares ([Conversation]) runs it, so the
 * driver only says which talk the channel gets, and adds what the brand has beyond it (its EQ for the Sound tab, its
 * device report). [M] is the talk's message.
 */
abstract class TalkDriver<M, T : Talk<M>>(host: DriverHost) : BrandDriver(host) {
    /** The talk of the channel now or last open. */
    var talk: T? = null
        private set
    private var conversation: Conversation<M>? = null

    /** The channel now or last open; its byte counts go in the device report, so a silent channel shows as one. */
    protected var link: ControlLink? = null
        private set

    /** The device report's line on the channel's traffic, where the link counts it. */
    protected fun StringBuilder.reportTraffic() {
        link?.traffic?.let { appendLine("Channel:         $it") }
    }

    /** The talk for the channel that has just opened, or null when the model is not one PairFree can talk to. */
    protected abstract fun talk(opened: ControlLink): T?

    final override suspend fun serve(opened: ControlLink) {
        val talk = talk(opened) ?: throw NotTalkable()
        this.talk = talk
        link = opened
        val wire = object : TalkWire {
            override suspend fun send(frame: ByteArray) = opened.send(frame)
            override fun reads(): Flow<ByteArray> = opened.reads()
            override fun close() = opened.close()
        }
        val running = Conversation(talk, wire, host.log, changed = { publish(talk) }, fed = { fed(talk) })
        conversation = running
        try {
            running.run()
        } finally {
            if (conversation === running) conversation = null
            ended(talk)
        }
    }

    /** Release connection-only data even when the talk stays available for a device report. */
    protected open fun ended(talk: T) = Unit

    /**
     * True when the open Sound tab follows every EQ report the earbuds send, as the brand's own app does: for earbuds
     * that report a change of their EQ unasked. False where they only answer PairFree's own reads, or where what the
     * brand's app does with a report has not been read: the screen then takes what they hold when the EQ opens.
     */
    protected open val followsEqReports: Boolean get() = false

    /** Shows what the talk holds now, and tells the Sound tab when what the earbuds said about their EQ changed. */
    protected open fun publish(talk: T) {
        show(talk.state, talk.groups)
        eqIs(talk.eq, followsEqReports)
    }

    /** After every read of the channel, changed or not. */
    protected open fun fed(talk: T) = Unit

    /**
     * Queues [out] on the open conversation, and [EarbudsConnection.READ_BACK_MS] later [reads], which confirm them.
     * With [replaces] ([EQ_WRITE]) they take the place of what an older write of that kind still has waiting. False when
     * there is no open channel.
     */
    protected fun send(talk: T, out: List<M>, reads: List<M> = talk.takeReadBacks(), replaces: Any? = null): Boolean {
        if (!host.connected) return false
        val running = conversation ?: return false
        running.send(out, replaces)
        if (reads.isNotEmpty()) {
            host.launch {
                delay(EarbudsConnection.READ_BACK_MS)
                running.send(reads)
            }
        }
        return true
    }

    override fun set(command: Command, payload: IntArray) {
        val talk = talk ?: return
        val out = talk.set(command, payload.singleOrNull() ?: return) ?: return
        if (send(talk, out)) publish(talk)
    }

    override fun changeSetting(change: SettingChange) {
        val talk = talk ?: return
        val out = talk.change(change) ?: return
        if (send(talk, out)) publish(talk)
    }

    override val fitTest: FitTest? get() = talk?.fitTest

    protected companion object {
        /** The kind of write an EQ curve is: a newer one replaces what is left of the one before ([send]). */
        val EQ_WRITE = Any()
    }
}

/** What opening a channel may use of the connection ([BrandSpec.open]). */
interface OpenEnv {
    /** The system's Bluetooth, which makes the channels. */
    val transport: Transport

    /** The debug log; null in release builds. */
    val log: ((String) -> Unit)?

    /** The log for a link: its lines also count as steps of the connection report while the channel opens. */
    val linkLog: (String) -> Unit

    /** A step of the connection report. */
    fun note(step: String)

    /** Makes [link] the connection's before it opens, so a disconnect can abort it. */
    fun <L : ControlLink> hold(link: L): L
}

/** Earbuds that need an LE scan, which the user has not allowed. */
class ScanNotAllowed : IOException("scan not allowed")

/** Earbuds whose advert a scan did not find. */
class NotFound : IOException("not found")

/** AirPods on a phone whose Bluetooth stack LibrePods' list does not include. */
class NeedsNewerAndroid : IOException("needs Android 17")

/** A [TalkDriver] whose model or firmware this channel has nothing to talk: not a channel that opened and closed. */
class NotTalkable : RuntimeException("no talk for this model")

/**
 * Everything the app knows about one brand apart from talking to its earbuds: how to tell its earbuds among the paired
 * devices, which model they are, how their channel opens, and what the screens and the widget say about the brand.
 */
/** Android's major device classes (`BluetoothClass.Device.Major`), as the numbers the platform gives. */
private const val AUDIO_VIDEO_CLASS = 0x0400
private const val UNCATEGORIZED_CLASS = 0x1F00
private const val MISC_CLASS = 0x0000

abstract class BrandSpec(val brand: Brand) {
    /** The brand's own app, which holds the control channel while it is open. A name, so not translated; empty when there is none. */
    abstract val officialApp: String

    /** True when finding the earbuds may take an LE scan, so the permission is asked for when the user opens them. */
    open val needsScan: Boolean get() = false

    /**
     * How an advert of the brand's own earbuds places a paired device whose name tells nothing, as the vendor's app finds them (owner,
     * 2026-12-15, issue #393; docs/DESIGN.md, Finding the earbuds). Null where the brand's app does not match adverts to the paired address.
     * The scan runs only when the user asks for it on the connect screen ("Find renamed earbuds"), never for a device already placed.
     */
    open val placeByAdvert: io.github.omegadestroyer.pairfree.protocol.AdvertRule? get() = null

    /** True when this device may need the scan: by default the brand's [needsScan]; Sennheiser's only for the products Smart Control opens over LE. */
    open fun needsScan(device: Paired): Boolean = needsScan

    /**
     * Whether a paired device of this brand is listed given Android's major device class (null when it gives none). Audio/video always; also a
     * missing, uncategorised (0x1F00) or miscellaneous (0x0000) class, which Android gives many earbuds (issues #169, #172, #190, #202, #229, #231 and
     * #285): the brand's own recognition ([io.github.omegadestroyer.pairfree.bluetooth.Identify], then [paired]) decides what they are. Any other class
     * (phone, computer, wearable such as a fitness band, peripheral) is not listed.
     */
    fun listedForClass(major: Int?): Boolean =
        major == AUDIO_VIDEO_CLASS || major == null || major == UNCATEGORIZED_CLASS || major == MISC_CLASS

    /** What the Controls tab shows: by default the driver's rows. */
    open val controls: Controls get() = Controls.ROWS

    /** True when PairFree has a factory reset for the brand, offered behind a confirmation. */
    open val hasFactoryReset: Boolean get() = false

    /** True when a model the tables do not know is shown as report-only, asking for a device report. */
    open val reportOnlyWhenUnknown: Boolean get() = false

    /**
     * The hearing test the brand's own app runs through the earbuds, where PairFree has it for [device]: the Sound tab then
     * offers that one. Null for the others, which get the phone-run test where their EQ can take its result.
     */
    open fun ownHearingTest(device: Paired): OwnHearingTest? = null

    /**
     * The model of earbuds of this brand found in a recording of the official app, by the code the paired device has, or
     * null when the tables do not know it; and what the report calls such earbuds then. Only brands whose traffic the
     * recorder recognizes need these.
     */
    open fun recordedModel(code: String?): Model? = null
    open val recordedUnmatched: String get() = "${brand.name.lowercase().replaceFirstChar { it.uppercase() }} earbuds (model not matched)"

    /** True when the Device tab offers to put a sound of the user's on [device] (the Soundcore Sleep A30's local mode, issue #23). */
    open fun offersSleepSounds(device: Paired): Boolean = false

    /** True when the Sound tab offers a recording from the official app for earbuds with no EQ yet: only where the recorder knows the brand's frames. */
    open val offersRecording: Boolean get() = true

    /** What the Sound tab says while there is no equalizer to show. */
    open fun eqNote(device: Paired): EqNote = if (offersRecording) EqNote.UNAVAILABLE else EqNote.NONE

    /** The paired device as this brand's earbuds, or null when PairFree cannot control it. */
    abstract fun paired(address: String, name: String, uuids: List<String>): Paired?

    /** The model's table entry, as far as the name or the earbuds' answers so far say. */
    abstract fun model(device: Paired, state: EarbudState): Model?

    /** The words and confirmations of this brand's setting rows (data/<brand>/rows.json, written into the brand's rows file by tools/gen_brand_rows.py); null when the screens' own tables still hold them. */
    open val rows: io.github.omegadestroyer.pairfree.rows.RowData? get() = null

    /** What the rows' tables cannot say: the words of rows whose keys are built from numbers or names the earbuds report; the brand's own code. */
    open val rowFormat: io.github.omegadestroyer.pairfree.rows.RowFormatter? get() = null

    /** The rows the screens show: by default the ones the driver reported. */
    open fun groups(state: EarbudState, model: Model?, reported: List<SettingGroup>): List<SettingGroup> = reported

    abstract fun driver(device: Paired, host: DriverHost): BrandDriver

    /** Opens the control channel: by default the serial channel on the device's service, else the standard serial port. */
    open suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val uuid = device.service ?: Wire.SPP_UUID
        env.note("serial channel $uuid")
        return env.hold(env.transport.serial(device.address, uuid, env.linkLog)).apply { connect() }
    }

    /** The widget's noise choices as the brand's tables give them, or null where only the earbuds' replies say. Empty: the model has none. */
    open fun noiseOffline(device: Paired): List<NoiseChoice>? = emptyList()

    /** True when earbuds of the brand may have noise control that [noiseOffline] cannot tell. */
    open val mayHaveNoise: Boolean get() = false

    /** The brand's EQ layout and target from its tables alone, for the widget, or null where it needs what the earbuds report. */
    open fun eqOffline(device: Paired): Pair<EqLayout, EqTarget>? = null

    /** True when [device] may have an EQ that [eqOffline] cannot tell. */
    open fun mayHaveEq(device: Paired): Boolean = false

    protected companion object {
        val OFF = NoiseChoice("off")

        /** Off, cancelling and transparency, each with the sub-modes given for it. */
        fun three(cancelling: List<Sub> = emptyList(), transparency: List<Sub> = emptyList()): List<NoiseChoice> =
            listOf(OFF, NoiseChoice("anc")) + cancelling.map { NoiseChoice("anc", it) } +
                listOf(NoiseChoice("transparency")) + transparency.map { NoiseChoice("transparency", it) }
    }
}

/** A hearing test a brand's own app runs through the earbuds, each with a screen of its own. */
sealed interface OwnHearingTest {
    /** The Galaxy Buds' (the Buds4 family); [legacy] picks the older packet framing. */
    data class Samsung(val legacy: Boolean) : OwnHearingTest

    /** JBL's PersoniFi (docs/jbl/PROTOCOL.md section 4.14); [openFit] models leave their lowest tone out of the curve. */
    data class Jbl(val openFit: Boolean) : OwnHearingTest

    /** QCY's personalised listening test (docs/qcy/PROTOCOL.md section 8), on the 8 models whose panel has it. */
    data class Qcy(val spec: io.github.omegadestroyer.pairfree.protocol.qcy.QcyPersonal) : OwnHearingTest

    /** Soundcore's HearID test (docs/soundcore/PROTOCOL.md, HearID), on the models whose screen in its app was read. */
    data class Soundcore(val spec: io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreHearingSpec) : OwnHearingTest

    /** Soundcore's HearID 5 (docs/soundcore/PROTOCOL.md, HearID 5): seven rounds of comparing two curves over the listener's own music. */
    data object SoundcoreHearId5 : OwnHearingTest
}

/** What Soundcore's HearID 5 test needs of the open channel and of the phone's storage. Implemented by the Soundcore driver. */
interface SoundcoreHearId5Host {
    /** What the earlier tests of these earbuds settled, or null for a first test. */
    val profile: io.github.omegadestroyer.pairfree.protocol.soundcore.HearId5Profile?

    /** Plays [curve] on the earbuds while the listener compares; false when it could not be sent. */
    fun preview(curve: List<io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreFilter>): Boolean

    /** Keeps [curve] in the earbuds with HearID on and stores [profile] on the phone; false when it could not be sent. */
    fun keep(curve: List<io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreFilter>, profile: io.github.omegadestroyer.pairfree.protocol.soundcore.HearId5Profile): Boolean

    /** Leaves the test without keeping anything. */
    fun leave()
}

/** What Soundcore's hearing test needs of the open channel. Implemented by the Soundcore driver. */
interface SoundcoreHearingHost {
    val spec: io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreHearingSpec

    /** The earbuds are told the test starts, or that it has ended. */
    fun testing(running: Boolean)

    /** Plays [result] for a moment while the listener compares (HearID 3's music step); false when it could not be sent. */
    fun preview(result: io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreHearingResult): Boolean

    /** Puts back what the earbuds held before the first [preview]; nothing when there was none or a result was saved since. */
    fun restore()

    /** Stores [result] in the earbuds and turns HearID on; false when it could not be sent. */
    fun save(result: io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreHearingResult): Boolean
}

/**
 * What JBL's hearing test needs of the open channel: the messages around each tone, the earbuds' answers it waits for, and the curve's write. Every call goes through the
 * brand's own queue. Implemented by the JBL driver.
 */
interface PersonifiHost {
    /** True on the open-fit models. */
    val openFit: Boolean

    /** False on the models whose wizard tests the nine frequencies only (PersoniFi 2.0). */
    val extraTones: Boolean get() = true

    /** True on the Club One, whose test is PersoniFi 1's: the earbuds' output level is set for each tone and the user answers with buttons. */
    val version1: Boolean get() = false

    /** PersoniFi 1: the earbuds' output level (0 to 1) for the tone in one ear. */
    fun volume(left: Boolean, value: Float) {}

    /** The setup flow starts. */
    fun begin()

    /** The earbuds are told which tone comes next: [left] earbud, [hz]. */
    fun tone(left: Boolean, hz: Int)

    /** The frequency the earbuds say they have ready, or null until they say. */
    val readyHz: Int?

    /** The hearing test's status as the earbuds last reported it: 1 on, 3 and 4 failed (a call, or lost focus). */
    val status: Int?

    /** Puts the curve of the finished test on the earbuds and turns PersoniFi on. False when the model's EQ cannot take it. */
    fun apply(curve: io.github.omegadestroyer.pairfree.protocol.jbl.JblPersonifi.Curve): Boolean

    /** The test is over or left: the flags go back. */
    fun end()
}

/** What a brand's Controls tab is made of. */
enum class Controls {
    /** The driver's rows for the tab, as every newer brand has them. */
    ROWS,

    /** SOUNDPEATS' gestures, from the shared state. */
    SOUNDPEATS,

    /** Soundcore's touch controls, read from the earbuds' state. */
    SOUNDCORE,
}

/** Every brand PairFree controls. A new brand is added here, and nowhere else outside its own file. */
object Brands {
    val ALL: List<BrandSpec> by lazy {
        listOf(
            SoundpeatsSpec, SoundcoreSpec, SamsungSpec, SonySpec, BoseSpec, JblSpec, AppleSpec, NothingSpec, PixelSpec,
            QcySpec, OneMoreSpec, EarfunSpec, CambridgeSpec, OneplusSpec, SennheiserSpec, JabraSpec, SkullcandySpec, HuaweiSpec, BaseusSpec, DellSpec, FairbudsSpec, MoondropSpec,
            YandexSpec, BeyerdynamicSpec,
            TeufelSpec,
            MotorolaSpec,
            KzSpec,
            XiaomiSpec,
            TozoSpec,
            WalkersSpec,
            EposSpec,
            HonorSpec,
            BoatSpec,
            GoboultSpec,
            TechnicsSpec,
            HocoSpec,
            LenovoSpec,
            ShokzSpec,
            PhilipsSpec,
            UgreenSpec,
            EdifierSpec,
            VivoSpec,
            DenonSpec,
        )
    }

    operator fun get(brand: Brand): BrandSpec = ALL.first { it.brand == brand }

}
