package io.github.omegadestroyer.pairfree.protocol.tozo

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaGesture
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
 * Supported here, as in the app: the batteries, the noise mode, the custom pattern's strength and the touch buttons (`getGestureStatus` and `setGestureStatus`, the key map flow of [JblAirohaGesture]
 * with the tables of Airoha's own SDK, which are the ones TOZO's app carries). Every other read of the unified session is dropped, as the app's manager answers only these.
 */
public class TozoAirohaTalk(model: TozoModel?) : SessionTalk<RacePacket>() {
    private val inner = TozoSession(model)

    override val state: EarbudState get() = inner.state
    override val groups: List<SettingGroup> get() = inner.groups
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

    private fun own(p: RacePacket): RacePacket = p.also { own += it }

    // ---- what to send

    override fun start(): List<RacePacket> = buildList {
        add(own(RacePacket.of(JblRace.PUSH_STATUS, 1)))
        addAll(inner.start().flatMap(::translate))
    }.distinct()

    override fun poll(): List<RacePacket> = translate(TozoFrame.encode(TozoCommands.GET_DEVICE_BATTERY_LEVEL))

    override fun allowed(message: RacePacket): Boolean = message in own

    override fun bytes(message: RacePacket): ByteArray = message.bytes()

    override fun describe(message: RacePacket): String = message.toString()

    override fun answers(sent: RacePacket, got: Any): Boolean = got is RacePacket &&
        if (sent.id == JblRace.RELAY) got.id == JblRace.RELAY
        else got.type == JblRace.TYPE_RESPONSE && got.id == sent.id && (sent.module == -1 || sent.module == got.module)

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
            TozoCommands.GET_DEVICE_BUTTON_CONFIG -> readButtons()
            TozoCommands.SET_DEVICE_BUTTON_CONFIG -> writeButtons(p)
            else -> emptyList()
        }
    }

    /** `getGestureStatus(255)`: the key maps of both earbuds, unless a flow is under way (a write's read-back is the write's own result). */
    private fun readButtons(): List<RacePacket> {
        if (flow != null) return emptyList()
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
        if (flow != null || p.size < 10) return emptyList()
        val list = ArrayList<Pair<Int, Int>>()
        for (side in 0..1) for ((i, g) in GESTURE_ORDER.withIndex()) list += (g + side) to airohaAction(p[side * 5 + i].toInt() and 0xFF)
        val f = JblAirohaGesture.write(v, true, agentRight, gestures, keyId, list, SKULLCANDY_AIROHA_GESTURE_VARIANTS)
        flow = f
        return listOfNotNull(f.start()?.also { own += it })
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

    // ---- what arrives

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val answers = mutableListOf<Any>()
        for (p in parser.feed(bytes)) {
            guarded { if (buttons(p)) changed = true }
            guarded { if (apply(p)) changed = true }
            answers += p
        }
        return Fed(changed, answers)
    }

    /** Gives [p] to the key map flow when it answers its step; at the end of a read the buttons go to the unified session as a reply of the entity's layout. */
    private fun buttons(p: RacePacket): Boolean {
        val f = flow ?: return false
        if (f.done || f.failed) return false
        if (!f.receive(p) { own += it; outbox += it }) return false
        if (f.failed) {
            flow = null
            return false
        }
        if (!f.done) return false
        flow = null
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
