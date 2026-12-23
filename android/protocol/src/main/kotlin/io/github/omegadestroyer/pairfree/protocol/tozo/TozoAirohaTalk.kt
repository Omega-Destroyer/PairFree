package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaGesture
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceChip
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.skullcandy.SKULLCANDY_AIROHA_GESTURE_VARIANTS
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The products TOZO's server puts on the Airoha SDK stack (docs/tozo/PROTOCOL.md section 10): earbuds on an AB1562 chip (every one of the 25 of the server's list, `data/tozo/server_products.json`)
 * whose serial service is Airoha's `00000000-0000-0000-0099-AABBCCDDEEFF`. TOZO's app does not give them a protocol of their own: `AirohaBlemanager` takes the unified commands the screens
 * issue and turns the few it supports into Airoha SDK calls (`HeadsetAirohaControl`), and the replies back into the unified answers. This session does the same around a [TozoSession]: the
 * screens, rows and the equalizer's words are the unified session's; what goes over the wire is RACE, built as the SDK's AB1562 stages build it (`libmmi1562`).
 *
 * Supported here, as in the app: the batteries, the noise mode, the custom pattern's strength, the equalizer's ten bands and the touch buttons (`getGestureStatus` and `setGestureStatus`, the key map flow of [JblAirohaGesture]
 * with the tables of Airoha's own SDK, which are the ones TOZO's app carries). Every other read of the unified session is dropped, as the app's manager answers only these.
 */
public class TozoAirohaTalk private constructor(private val model: TozoModel?, private val inner: TozoSession) : SessionTalk<RacePacket>(), BandEq by inner {
    public constructor(model: TozoModel?) : this(model, TozoSession(model))

    override val state: EarbudState get() = inner.state
    override val groups: List<SettingGroup> get() = inner.groups
    override val eq: Any? get() = inner.eq
    override val pacing: Pacing = Pacing(replyMs = 1500, gapMs = 100, startGapMs = 100, resends = 1)

    private val parser = RaceParser()
    private val own = HashSet<RacePacket>()
    private val outbox = ArrayList<RacePacket>()
    private val readBacks = ArrayList<RacePacket>()

    /** The bytes received, for the device report. */
    public var received: Int = 0
        private set

    /** The earbud the phone talks to: the SDK's agent channel (`getDeviceInfo`), true for the right one. */
    private var agentRight = false
    private var rawFilter: Int? = null
    private var ancDb: Int? = null
    private var passDb: Int? = null

    // The touch buttons: the key map flow under way, and what the last read found, by Airoha's gesture id.
    private var flow: JblAirohaGesture? = null
    private var variant: String? = null
    private var keyId: Int? = null
    private val gestures = HashMap<Int, Int>()

    // The equalizer: the flow under way (a write, or a read of what the earbuds hold). Only one flow runs at a time, as the SDK's calls do; the others wait their turn.
    private var eqFlow: JblAirohaEq? = null
    private var eqReading = false
    private val waiting = ArrayDeque<Pair<String, () -> List<RacePacket>>>()

    private val busy: Boolean get() = flow != null || eqFlow != null

    /** Runs [begin] now, or after the flow under way: a read of a kind already waiting or running is dropped (a write's read-back is the write's own result). */
    private fun launch(kind: String, begin: () -> List<RacePacket>): List<RacePacket> {
        // the latest write is the one that counts
        if (kind.startsWith("write")) waiting.removeAll { it.first == kind }
        if (!busy) {
            val first = begin()
            runningKind = if (busy) kind else null
            return first
        }
        if (kind.startsWith("read") && (waiting.any { it.first == kind } || kind == runningKind)) return emptyList()
        waiting += kind to begin
        return emptyList()
    }

    private var runningKind: String? = null

    /** A flow has ended: starts the next one that waits, whose first frames go out through the outbox. */
    private fun next() {
        runningKind = null
        while (!busy) {
            val (kind, begin) = waiting.removeFirstOrNull() ?: return
            runningKind = kind
            val first = begin()
            outbox += first
            if (busy) return
            runningKind = null
        }
    }

    private fun own(p: RacePacket): RacePacket = p.also { own += it }

    // ---- what to send

    override fun start(): List<RacePacket> = buildList {
        add(own(RacePacket.of(JblRace.PUSH_STATUS, 1)))
        // the buttons' key map is read before the equalizer's curve: the flows run one at a time
        addAll(inner.start().sortedBy { if (TozoFrame.cmdOf(it) == TozoCommands.GET_DEVICE_BUTTON_CONFIG) 0 else 1 }.flatMap(::translate))
    }.distinct()

    override fun poll(): List<RacePacket> = translate(TozoFrame.encode(TozoCommands.GET_DEVICE_BATTERY_LEVEL))

    override fun allowed(message: RacePacket): Boolean = message in own

    override fun bytes(message: RacePacket): ByteArray = message.bytes()

    override fun describe(message: RacePacket): String = message.toString()

    override fun answers(sent: RacePacket, got: Any): Boolean = got is RacePacket &&
        if (sent.id == JblRace.RELAY) got.id == JblRace.RELAY
        // the earbuds answer some steps of the equalizer's flow with an indication, which the SDK's stages take as well
        else (got.type == JblRace.TYPE_RESPONSE || got.type == JblRace.TYPE_INDICATION) && got.id == sent.id && (sent.module == -1 || sent.module == got.module)

    override fun takeOutbox(): List<RacePacket> = outbox.toList().also { outbox.clear() }

    override fun takeReadBacks(): List<RacePacket> = readBacks.toList().also { readBacks.clear() }

    /** What the app's manager does with a unified read or write: the SDK calls it supports as RACE, and nothing for the rest. */
    private fun translate(frame: ByteArray): List<RacePacket> {
        if (frame.size < 4) return emptyList()
        val p = frame.copyOfRange(3, frame.size - 1)
        fun on(i: Int) = p.isNotEmpty() && p[i].toInt() != 0
        return when (TozoFrame.cmdOf(frame)) {
            // getBattery: the agent channel (`getDeviceInfo`), then the levels (`getBatteryInfo`)
            TozoCommands.GET_DEVICE_BATTERY_LEVEL -> listOf(own(RacePacket.of(JblRace.AGENT_CHANNEL)), own(RacePacket.of(JblRace.BATTERY, 0)))
            // getAnc: the filter (module 5) and the gain (module 7)
            TozoCommands.GET_DEVICE_ANC_MODE, TozoCommands.GET_DSP_CUSTOM_ANC_LEVEL ->
                listOf(own(RacePacket.mmiGet(MODULE_ANC)), own(RacePacket.mmiGet(MODULE_GAIN)))
            // setAnc, from `HeadsetDataEncoder.encodeForDevice`: the entity's filter and gain
            TozoCommands.SET_DEVICE_ANC_ONOFF -> mode(if (on(0)) 1 else 0, 0)
            TozoCommands.SET_DSP_HT_ONOFF -> mode(if (on(0)) 2 else 0, 0)
            TozoCommands.SET_DSP_REDUCE_WIND_NOISE_ONOFF -> mode(if (on(0)) 3 else 0, 0)
            TozoCommands.SET_DSP_LEISURE_MODE_ONOFF -> mode(if (on(0)) 4 else 0, 0)
            TozoCommands.SET_DSP_CUSTOM_ANC_ONOFF -> mode(5, 0)
            TozoCommands.SET_DSP_CUSTOM_ANC_LEVEL -> if (p.isEmpty()) emptyList() else mode(5, p[0].toInt() / 2)
            TozoCommands.GET_DEVICE_BUTTON_CONFIG -> launch("read-buttons") { readButtons() }
            TozoCommands.SET_DEVICE_BUTTON_CONFIG -> launch("write-buttons") { writeButtons(p) }
            TozoCommands.GET_DSP_EQ_10_BAND_GAIN -> launch("read-eq") { readEq() }
            TozoCommands.SET_DSP_EQ_10_BAND_GAIN_FOR_AIROHA -> if (p.size < 21) emptyList() else launch("write-eq") { writeEq(p) }
            else -> emptyList()
        }
    }

    /** `getGestureStatus(255)`: the key maps of both earbuds, unless a flow is under way (a write's read-back is the write's own result). */
    private fun readButtons(): List<RacePacket> {
        val f = JblAirohaGesture.read(RaceChip.AB1562, null, true, SKULLCANDY_AIROHA_GESTURE_VARIANTS)
        flow = f
        return listOfNotNull(f.start()?.also { own += it })
    }

    /**
     * `setTouch` and `setGestureStatus`: all eight gestures in one list (left 1, 3, 5, 7 from the entity's actions 0, 1, 3, 2, right 2, 4, 6, 8 the same), the actions turned to Airoha's by
     * `DataUtil.getTouchActionIntValue`; the SDK writes each earbud's key map and the other's relayed. Needs the read first, for the key id and the earbuds' own side.
     */
    private fun writeButtons(p: ByteArray): List<RacePacket> {
        val v = variant ?: return emptyList()
        if (p.size < 10) return emptyList()
        val list = ArrayList<Pair<Int, Int>>()
        for (side in 0..1) for ((i, g) in GESTURE_ORDER.withIndex()) list += (g + side) to airohaAction(p[side * 5 + i].toInt() and 0xFF)
        val f = JblAirohaGesture.write(v, true, agentRight, gestures, keyId, list, SKULLCANDY_AIROHA_GESTURE_VARIANTS)
        flow = f
        return listOfNotNull(f.start()?.also { own += it })
    }

    /**
     * `getEq`: `getAllEQSettings` as the SDK reads it for the AB1562 (the PEQ group and its custom curve, [JblAirohaEq.readBack]); what it holds goes to the screens as the ten gains and Qs. A read that
     * finds no custom curve of ten bands shows the zeros the app's own handler shows when the read does not give ten bands.
     */
    private fun readEq(): List<RacePacket> {
        val f = JblAirohaEq.readBack(RaceChip.AB1562, true, null, AirohaPeq.Library.PEQ)
        eqFlow = f
        eqReading = true
        return f.start().onEach { own += it }
    }

    /**
     * `setEq` (`HeadsetAirohaControl`): ten gains of the unified frame (tenths of a dB) on the app's base frequencies and Qs become the custom curve, category 101, written as the SDK writes a PEQ
     * curve; gains that are all 0 are `setEQSetting(1, null)`, the earbuds' first group. The marks 49 and 64 add their own curve to the user's (`EqConvertAdapter.convertSet`).
     */
    private fun writeEq(p: ByteArray): List<RacePacket> {
        val gains = List(10) { p[it].toInt() }
        val f = if (gains.all { it == 0 }) {
            JblAirohaEq.of(RaceChip.AB1562, true, null, 0, emptyList(), 0f, AirohaPeq.Library.PEQ, selectOnly = true)
        } else {
            val extra = TozoEq.stackExtra(model?.mark)
            val bands = List(10) { i ->
                JblEqBand(2, (extra?.hz?.get(i) ?: TozoEq.BASE_HZ[i]).toFloat(), (gains[i] + (extra?.gainTenths?.get(i) ?: 0)) / 10f, (extra?.qTenths?.get(i) ?: TozoEq.BASE_Q_TENTHS[i]) / 10f)
            }
            JblAirohaEq.of(RaceChip.AB1562, true, null, CUSTOM_EQ, bands, 0f, AirohaPeq.Library.PEQ)
        } ?: return emptyList()
        eqFlow = f
        eqReading = false
        return f.start().onEach { own += it }
    }

    /**
     * `setAncSetting(settings, save = false)` on the AB1562 (`AB1562DeviceControl.doSetAncSettings`, `libmmi1562`): off is `0E06 00 0B 01` and a gain of 0; on is `0E06 00 0A <filter> <mode> 01`
     * (pass-through's filters 9 to 11 always with mode 4, the others with the settings' mode 0) and then the gain `0E06 00 0F <low> <high> 01`, in hundredths of a dB. The screens' mode numbers
     * go to the SDK's filters as `HeadsetAirohaControl.setAnc` has them: 1 and 5 to ANC1, 2 to pass-through 1, 3 to ANC3, 4 to ANC2. [level] is the app's `gain` before its Airoha
     * conversion (`AncConvertAdapter.setAirohaGain`: 0 stays 0, else twice the level minus 22 dB); the app never saves these to the earbuds' memory.
     */
    private fun mode(tozo: Int, level: Int): List<RacePacket> {
        val db = if (level == 0) 0 else level * 2 - 22
        val gain = (db * 100).toShort().toInt()
        val gainFrame = own(RacePacket.of(JblRace.ANC, 0, GAIN, gain and 0xFF, (gain shr 8) and 0xFF, 1))
        if (tozo == 0) return listOf(own(RacePacket.of(JblRace.ANC, 0, OFF, 1)), own(RacePacket.of(JblRace.ANC, 0, GAIN, 0, 0, 1)))
        val filter = when (tozo) {
            1, 5 -> 1
            2 -> 9
            3 -> 3
            4 -> 2
            else -> return emptyList()
        }
        val byte = if (filter in 9..11) 4 else 0
        return listOf(own(RacePacket.of(JblRace.ANC, 0, ON, filter, byte, 1)), gainFrame)
    }

    override fun set(command: Command, value: Int): List<RacePacket>? =
        inner.set(command, value)?.let { frames -> collect(frames) }

    override fun change(change: SettingChange): List<RacePacket>? =
        inner.change(change)?.let { frames -> collect(frames) }

    private fun collect(frames: List<ByteArray>): List<RacePacket> {
        val out = frames.flatMap(::translate)
        readBacks += inner.takeReadBacks().flatMap(::translate)
        return out
    }

    // ---- the equalizer: the unified session's bands and presets, written as the SDK writes them

    /** The frames of the unified session's equalizer writes as RACE; what waits for the flow under way goes out later, through the outbox. */
    private fun eqOut(frames: List<ByteArray>?): List<ByteArray>? {
        frames ?: return null
        val out = frames.flatMap(::translate)
        readBacks += inner.takeReadBacks().flatMap(::translate)
        return out.map { it.bytes() }
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? = eqOut(inner.eqPresetFrames(name))

    override fun eqPresetFrames(name: String, preampDb: Int): List<ByteArray>? = eqOut(inner.eqPresetFrames(name, preampDb))

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqOut(inner.eqCustomFrames(gains))

    override fun eqCustomFrames(gains: List<Int>, preampDb: Int): List<ByteArray>? = eqOut(inner.eqCustomFrames(gains, preampDb))

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = eqOut(inner.eqCustomFramesDb(gains, preampDb))

    // ---- what arrives

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = mutableListOf<Any>()
        for (p in parser.feed(bytes)) {
            guarded { if (flows(p)) changed = true }
            guarded { if (apply(p)) changed = true }
            answers += p
        }
        return Fed(changed, answers)
    }

    /** Gives [p] to the flow under way when it answers its step; a finished flow's result goes to the unified session, and the next waiting flow starts. */
    private fun flows(p: RacePacket): Boolean {
        // the noise mode's reads are not the flows' answers (the equalizer's read asks module 0 of the same command)
        if (p.id == JblRace.MMI_GET && (p.module == MODULE_ANC || p.module == MODULE_GAIN)) return false
        var changed = false
        flow?.let { f ->
            if (!f.done && !f.failed && f.receive(p) { own += it; outbox += it }) {
                if (f.failed) {
                    flow = null
                    next()
                } else if (f.done) {
                    flow = null
                    changed = touched(f)
                    next()
                }
            }
            return changed
        }
        eqFlow?.let { f ->
            if (!f.done && !f.failed && f.receive(p) { own += it; outbox += it }) {
                if (f.failed) {
                    eqFlow = null
                    next()
                } else if (f.done) {
                    eqFlow = null
                    changed = if (eqReading) equalizer(f) else false
                    next()
                }
            }
        }
        return changed
    }

    /** A finished key map read: the actions go to the unified session as a reply of the entity's layout. */
    private fun touched(f: JblAirohaGesture): Boolean {
        if (f.gestures.isEmpty()) return false
        variant = f.name
        f.keyId?.let { keyId = it }
        gestures.clear()
        gestures += f.gestures
        // `HeadsetAirohaControl` onRead: the actions by `DataUtil.getTouchActionByteValue`, left from the odd gestures, right from the even
        val reply = ByteArray(10)
        for (side in 0..1) for ((i, g) in GESTURE_ORDER.withIndex()) reply[side * 5 + i] = tozoAction(gestures[g + side] ?: 0).toByte()
        return feedInner(TozoCommands.GET_DEVICE_BUTTON_CONFIG, reply)
    }

    /**
     * A finished equalizer read, as `getEq` hands it over: the custom curve's ten bands, less the extra curve of the marks that add one (`EqConvertAdapter.convertGet`), as gains and Qs in tenths. Where the
     * earbuds hold no ten-band custom curve the app's handler gives zeros.
     */
    private fun equalizer(f: JblAirohaEq): Boolean {
        val held = f.held
        val bands = if (held != null && held.custom && held.bands.size >= 10) held.bands.take(10) else null
        val extra = TozoEq.stackExtra(model?.mark)
        val out = ByteArray(20)
        for (i in 0 until 10) {
            val b = bands?.get(i)
            out[i] = (if (b == null) 0 else (b.gainDb * 10f).roundToInt() - (extra?.gainTenths?.get(i) ?: 0)).coerceIn(-128, 127).toByte()
            out[10 + i] = (if (b == null) 0 else (extra?.qTenths?.get(i) ?: (b.q * 10f).roundToInt())).coerceIn(0, 255).toByte()
        }
        return feedInner(TozoCommands.GET_DSP_EQ_10_BAND_GAIN, out)
    }

    private fun u8(d: ByteArray, at: Int): Int = d[at].toInt() and 0xFF

    private fun apply(p: RacePacket): Boolean {
        if (p.type != JblRace.TYPE_RESPONSE && p.type != JblRace.TYPE_INDICATION) return false
        val d = p.data
        return when (p.id) {
            JblRace.AGENT_CHANNEL -> {
                if (p.status == 0 && d.isNotEmpty()) agentRight = u8(d, 0) == 1
                false
            }
            // the levels of the agent and of its partner, as `getBatteryInfo` gives them (master, then slave)
            JblRace.BATTERY -> {
                if (p.status != 0 || d.size < 2) return false
                val agent = u8(d, 0)
                val partner = u8(d, 1)
                val left = if (agentRight) partner else agent
                val right = if (agentRight) agent else partner
                feedInner(TozoCommands.GET_DEVICE_BATTERY_LEVEL, byteArrayOf(left.toByte(), right.toByte()))
            }
            JblRace.MMI_GET -> if (p.status != 0) false else when (p.module) {
                MODULE_ANC -> {
                    if (d.isEmpty()) return false
                    rawFilter = u8(d, 0)
                    // `MmiStageGetAncStatus`: a reply of 12 bytes carries the gain after the filter; without it the SDK takes 100 as the short, so 1 dB
                    ancDb = if (d.size >= 3) shortAt(d, 1) / 100 else 1
                    mode()
                }
                MODULE_GAIN -> {
                    if (d.size < 2) return false
                    passDb = shortAt(d, 0) / 100
                    mode()
                }
                else -> false
            }
            else -> false
        }
    }

    private fun shortAt(d: ByteArray, at: Int): Int = ((u8(d, at + 1) shl 8) or u8(d, at)).toShort().toInt()

    private fun feedInner(cmd: Int, payload: ByteArray): Boolean = inner.feed(TozoFrame.encode(cmd, payload)).changed

    /**
     * `getAnc` and `AirohaAncStatusMsg` as the app reads them: the SDK turns the raw filter into its filter number (0 off, 1 to 3 ANC1 to ANC3, 4 ANC4, 9 to 11 pass-through 1 to 3 as 4 to 6) and takes
     * the gain of the kind it is; the app then names the mode (ANC1 with a gain of 0 is mode 1, with any other gain 5 the custom pattern; ANC2 is 4, ANC3 is 3, pass-through 1 is 2) and,
     * for the custom pattern, the level from the gain (`AncConvertAdapter.getAirohaGain`).
     */
    private fun mode(): Boolean {
        val raw = rawFilter ?: return false
        val pass = raw in 9..11
        val db = (if (pass) passDb else ancDb) ?: return false
        val tozo = when (raw) {
            0 -> 0
            1 -> if (db != 0) 5 else 1
            2 -> 4
            3 -> 3
            9 -> 2
            else -> return false
        }
        var changed = feedInner(TozoCommands.GET_DEVICE_ANC_MODE, byteArrayOf(tozo.toByte()))
        val level = if (db == 0) 0f else abs(if (db > 0) 22f - db else db + 22f) / 2f
        if (tozo == 5) changed = feedInner(TozoCommands.GET_DSP_CUSTOM_ANC_LEVEL, byteArrayOf((level * 2).roundToInt().toByte())) || changed
        return changed
    }

    private companion object {
        const val MODULE_ANC = 5
        const val MODULE_GAIN = 7
        const val OFF = 0x0B
        const val ON = 0x0A
        const val GAIN = 0x0F

        /** The custom curve's category in Airoha's equalizer (`setEQSetting(101, ...)`). */
        const val CUSTOM_EQ = 101

        /** The gestures of the entity's actions 0 to 3 on the left earbud (the right one's are one more): single, double, long, triple (`setTouch`). */
        val GESTURE_ORDER = intArrayOf(1, 3, 7, 5)

        /** `DataUtil.getTouchActionByteValue`: Airoha's action to the screens' code. */
        fun tozoAction(a: Int): Int = when (a) {
            1 -> 5
            2 -> 6
            3, 5 -> 8
            6 -> 2
            7 -> 3
            8 -> 1
            10 -> 10
            100 -> 7
            160 -> 4
            209 -> 255
            else -> 0
        }

        /** `DataUtil.getTouchActionIntValue`: the screens' code to Airoha's action. */
        fun airohaAction(b: Int): Int = when (b) {
            0 -> 0
            5 -> 1
            6 -> 2
            2 -> 6
            3 -> 7
            1 -> 8
            4 -> 160
            8 -> 3
            7 -> 100
            10 -> 10
            else -> 209
        }
    }
}
