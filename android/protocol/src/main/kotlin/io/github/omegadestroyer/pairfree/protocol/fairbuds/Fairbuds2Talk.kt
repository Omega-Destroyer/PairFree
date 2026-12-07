package io.github.omegadestroyer.pairfree.protocol.fairbuds

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblEqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceChip
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceParser
import io.github.omegadestroyer.pairfree.protocol.jbl.hex
import kotlin.math.roundToInt

/** Fairbuds 2 uses Airoha's MMI, ANC and PEQ stages over RACE. */
public class Fairbuds2Talk : SessionTalk<ByteArray>(), BandEq {
    private val parser = RaceParser()
    private var agentRight: Boolean? = null
    private val battery = mutableMapOf<Int, Int>()
    private var ancFilter: Int? = null
    private var previousAncFilter = 1
    private var previousTransparencyFilter = 5
    private var ancGain = 0
    private var transparencyGain = 0
    private var syncAnc = false
    private var wind: Boolean? = null
    private val detectionLog = ArrayDeque<String>()

    /** The last replies to the wind and environment reads and writes, as `type status data`, for the device report (issue #138). */
    public val detectionReplies: List<String> get() = detectionLog.toList()
    private var environment: Boolean? = null

    /** The selector (0 wind, 3 environment) and state of a write whose response is still to come. */
    private var pendingDetection: Pair<Int, Int>? = null
    private var ring: Int? = null
    private var expectedRing: Int? = null
    private var chip: RaceChip? = null
    private var transfer: JblAirohaEq? = null
    private var readBack = false
    private var pendingEq: (() -> JblAirohaEq?)? = null
    private var transferFrame: RacePacket? = null
    private val outbox = mutableListOf<RacePacket>()

    override var state: EarbudState = EarbudState()
        private set
    override var eqReport: BandEqReport? = null
        private set
    override val eq: Any? get() = eqReport
    override val pacing: Pacing = Pacing(replyMs = 1000, gapMs = 65)
    override val eqBandsHz: List<Int> get() = UI_BANDS
    override val eqRangeDb: Int = 12
    override val eqPresetNames: List<String> get() = PRESETS.keys.toList()
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = false

    override val groups: List<SettingGroup>
        get() = buildList {
            val settings = buildList {
                when (ancFilter ?: -1) {
                    in ANC_FILTERS -> add(Setting.Level(ANC_LEVEL, ancGain.coerceIn(-20, 0), -20, 0))
                    in TRANSPARENCY_FILTERS -> add(Setting.Level(PT_LEVEL, transparencyGain.coerceIn(-20, 0), -20, 0))
                    else -> Unit
                }
                wind?.let { add(Setting.Toggle(WIND, it)) }
                environment?.let { add(Setting.Toggle(ENVIRONMENT, it)) }
            }
            if (settings.isNotEmpty()) add(SettingGroup("noise", SettingTab.HOME, settings))
            // RACE find state is cached by the official app's SDK. Only start after a device reply,
            // and only from an explicit row press. All three rows stop the current tone if active.
            if (agentRight != null) {
                add(SettingGroup("find", SettingTab.DEVICE, listOf(
                    Setting.Action(FIND_LEFT, ring == LEFT),
                    Setting.Action(FIND_RIGHT, ring == RIGHT),
                    Setting.Action(FIND_BOTH, ring == BOTH),
                )))
            }
        }

    override fun start(): List<ByteArray> = (listOf(
        RacePacket.of(JblRace.AGENT_CHANNEL),
        RacePacket.of(JblRace.FIRMWARE, 0),
        RacePacket.of(CAPABILITIES, 0, 1, 0, 0, 0, 0),
        RacePacket.nvRead(JblRace.NV_CHIP_NAME, 64),
        RacePacket.of(DETECTION, WIND_SELECTOR, DETECTION_QUERY),
        RacePacket.of(DETECTION, ENVIRONMENT_SELECTOR, DETECTION_QUERY),
    ) + batteryReads()).map(RacePacket::bytes)

    override fun poll(): List<ByteArray> = if (transfer != null) emptyList() else batteryReads().map(RacePacket::bytes)

    private fun batteryReads(): List<RacePacket> = listOf(
        RacePacket.of(JblRace.BATTERY, 0),
        RacePacket.of(JblRace.BATTERY, 1),
        RacePacket.of(CASE_BATTERY),
        RacePacket.mmiGet(JblRace.MMI_ANC),
        RacePacket.mmiGet(TRANSPARENCY_GAIN),
    )

    override fun bytes(message: ByteArray): ByteArray = message

    override fun allowed(message: ByteArray): Boolean {
        val packet = decode(message) ?: return false
        val data = packet.payload
        if (packet.type != JblRace.TYPE_COMMAND) return false
        if (transfer?.sent?.contains(packet) == true) return true
        return when (packet.id) {
            JblRace.AGENT_CHANNEL, CASE_BATTERY -> data.isEmpty()
            JblRace.FIRMWARE, JblRace.BATTERY -> data.size == 1 && data[0].u8() in 0..1
            JblRace.NV_READ -> packet == RacePacket.nvRead(JblRace.NV_CHIP_NAME, 64)
            JblRace.MMI_GET -> data.size == 2 && packet.module in setOf(JblRace.MMI_ANC, TRANSPARENCY_GAIN)
            CAPABILITIES -> data.contentEquals(byteArrayOf(0, 1, 0, 0, 0, 0))
            // Selector and state, or the query value 2, for wind (0) and environment (3), as Airoha's SDK sends them
            // (AncStageGet/SetWindDetectionStatus, AncStageGet/SetEnvironmentDetectionStatus).
            DETECTION -> data.size == 2 && data[0].u8() in setOf(WIND_SELECTOR, ENVIRONMENT_SELECTOR) && data[1].u8() in 0..DETECTION_QUERY
            JblRace.ANC -> data.size in 2..5 && data[0].u8() == 0 && data[1].u8() in setOf(10, 11, 15)
            FIND_ME -> data.size == 3 && data[0].u8() in 0..1 && data[1].u8() == 0 && data[2].u8() in 0..2
            else -> false
        }
    }

    override fun replyMs(message: ByteArray): Long =
        if (decode(message)?.id == JblRace.PEQ_SYNC_UI) 0 else pacing.replyMs

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val request = decode(sent) ?: return false
        val response = got as? RacePacket ?: return false
        if (request.id != response.id) return false
        if (request.id == JblRace.RELAY_DST) return response.type == JblRace.TYPE_RESPONSE || response.type == JblRace.TYPE_INDICATION
        if (request.id == JblRace.RELAY || request.id == JblRace.BATTERY) return response.type == JblRace.TYPE_INDICATION
        return response.type == JblRace.TYPE_RESPONSE && (request.id != JblRace.MMI_GET || request.module == response.module)
    }

    override fun unanswered(sent: ByteArray): Boolean {
        val request = decode(sent) ?: return false
        if (request == transferFrame) {
            transfer = null
            transferFrame = null
            pendingEq = null
        }
        if (request.id == FIND_ME) expectedRing = null
        if (request.id == DETECTION && request.payload.getOrNull(1)?.u8() != DETECTION_QUERY) pendingDetection = null
        return false
    }

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val eqBefore = eqReport
        val rowsBefore = groups
        val packets = parser.feed(bytes).filter { it.type == JblRace.TYPE_RESPONSE || it.type == JblRace.TYPE_INDICATION }
        for (packet in packets) guarded { receive(packet) }
        return Fed(before != state || eqBefore != eqReport || rowsBefore != groups, packets)
    }

    override fun takeOutbox(): List<ByteArray> =
        outbox.map(RacePacket::bytes).also { outbox.clear() }

    private fun receive(packet: RacePacket) {
        val active = transfer
        val current = transferFrame
        if (active != null && current != null && (current.id != JblRace.MMI_GET || current.module == packet.module) && active.receive(packet) { next -> transferFrame = next; outbox += next }) {
            if (active.done || active.failed) {
                active.held?.let { held ->
                    val preset = PRESETS.entries.firstOrNull { it.value == held.category }?.key
                    eqReport = if (held.custom && held.category == CUSTOM) {
                        // The stored bands come in the order written, so the screen's five are known by their places.
                        held.bands.takeIf { it.size == DSP_BANDS.size }?.let { all ->
                            val shown = UI_BANDS.map { all[DSP_BANDS.indexOf(it)] }
                            BandEqReport(
                                null, shown.map { it.gainDb.roundToInt() },
                                tune = shown.map { EqBandTune(it.hz.roundToInt(), (it.q * 10).roundToInt() / 10.0) },
                            )
                        }
                    } else preset?.let { BandEqReport(it, null) }
                }
                val verify = active.done && !readBack
                finishEq()
                if (verify && transfer == null) startEqRead()
            }
            return
        }
        val data = packet.data
        when (packet.id) {
            CASE_BATTERY -> packet.payload.firstOrNull()?.let { level ->
                setValue(Command.BATTERY_CASE, Value.Number(level.u8().takeIf { it <= 100 }))
            }
            JblRace.AGENT_CHANNEL -> if (packet.status == 0 && data.size == 1 && data[0].u8() in 0..1) {
                agentRight = data[0].u8() == 1
                publishBatteries()
            }
            JblRace.BATTERY -> if (packet.status == 0 && data.size >= 2 && data[0].u8() in 0..1) {
                battery[data[0].u8()] = data[1].u8()
                publishBatteries()
            }
            JblRace.FIRMWARE -> if (packet.status == 0 && data.size >= 2 && data[0].u8() == 0 && data[1].u8() <= data.size - 2) {
                val version = data.copyOfRange(2, 2 + data[1].u8()).decodeToString().trim { it <= ' ' }
                if (version.matches(Regex("[vV]?\\d+(\\.\\d+){1,3}"))) setValue(Command.FIRMWARE_VERSION, Value.Text(version))
            }
            JblRace.NV_READ -> if (chip == null) {
                // The chip-name query is the only NV read before a verified chip enables PEQ.
                val name = data.decodeToString().trim { it <= ' ' }.uppercase()
                if (name.startsWith("AB158") || name.startsWith("AB157") || name.startsWith("MT283") ||
                    name.startsWith("AB1568") || name.startsWith("AB1565")) {
                    chip = RaceChip.of(name)
                    startEqRead()
                }
            }
            CAPABILITIES -> if (packet.status == 0 && data.size >= 9) syncAnc = data[8].u8() == 2
            JblRace.MMI_GET -> if (packet.status == 0) {
                when (packet.module) {
                    JblRace.MMI_ANC -> receiveAnc(data)
                    TRANSPARENCY_GAIN -> if (data.size >= 2) transparencyGain = (data.s16() / 100.0).roundToInt()
                }
            }
            DETECTION -> {
                // Whatever the earbuds answer to the wind and environment reads and writes, for the device report (issue #138).
                detectionLog.addLast((listOf(packet.type, packet.status) + data.map { it.u8() }).joinToString(" ") { it.toString(16).padStart(2, '0') })
                if (detectionLog.size > DETECTION_LOG) detectionLog.removeFirst()
                // Payload: status, selector, state. As the SDK does: a read or an unasked indication counts only with status 0;
                // the response to a write means the state written when its status is 0, else the state the earbuds name.
                val selector = data.getOrNull(0)?.u8()
                val reported = data.getOrNull(1)?.u8()
                val pending = pendingDetection
                val value = if (packet.type == JblRace.TYPE_RESPONSE && pending != null && pending.first == selector) {
                    pendingDetection = null
                    if (packet.status == 0) pending.second else reported
                } else if (packet.status == 0) reported else null
                if (value != null && value in 0..1) {
                    when (selector) {
                        WIND_SELECTOR -> wind = value == 1
                        ENVIRONMENT_SELECTOR -> environment = value == 1
                    }
                }
            }
            FIND_ME -> {
                if (packet.status == 0) ring = expectedRing
                expectedRing = null
            }
        }
    }

    private fun publishBatteries() {
        val right = agentRight ?: return
        battery[0]?.let { setValue(if (right) Command.BATTERY_RIGHT else Command.BATTERY_LEFT, Value.Number(it.takeIf { it <= 100 })) }
        battery[1]?.let { setValue(if (right) Command.BATTERY_LEFT else Command.BATTERY_RIGHT, Value.Number(it.takeIf { it <= 100 })) }
    }

    private fun receiveAnc(data: ByteArray) {
        val filter = data.firstOrNull()?.u8() ?: return
        val gain = if (data.size >= 3) (data.s16(1) / 100.0).roundToInt() else null
        val label = when (filter) {
            0 -> "off"
            in ANC_FILTERS -> {
                previousAncFilter = filter
                if (gain != null) ancGain = gain
                "anc"
            }
            in TRANSPARENCY_FILTERS -> {
                previousTransparencyFilter = filter
                "transparency"
            }
            else -> return
        }
        ancFilter = filter
        setValue(Command.ANC_MODE, Value.Number(Command.ANC_MODE.labels.entries.first { it.value == label }.key))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || ancFilter == null) return null
        return when (command.labels[value]) {
            "off" -> ancWrite(0, 0)
            "anc" -> ancWrite(previousAncFilter, ancGain)
            "transparency" -> ancWrite(previousTransparencyFilter, transparencyGain)
            else -> null
        }
    }

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Level -> when {
            change.key == ANC_LEVEL && (ancFilter ?: -1) in ANC_FILTERS -> ancFilter?.let { ancWrite(it, change.value) }
            change.key == PT_LEVEL && (ancFilter ?: -1) in TRANSPARENCY_FILTERS -> ancFilter?.let { ancWrite(it, change.value) }
            else -> null
        }
        is SettingChange.Toggle -> {
            val value = if (change.on) 1 else 0
            when {
                change.key == WIND && wind != null -> detectionWrite(WIND_SELECTOR, value)
                change.key == ENVIRONMENT && environment != null -> detectionWrite(ENVIRONMENT_SELECTOR, value)
                else -> null
            }
        }
        is SettingChange.Press -> ring(change.key)
        else -> null
    }

    private fun detectionWrite(selector: Int, value: Int): List<ByteArray> {
        pendingDetection = selector to value
        return listOf(RacePacket.of(DETECTION, selector, value), RacePacket.of(DETECTION, selector, DETECTION_QUERY)).map(RacePacket::bytes)
    }

    private fun ancWrite(filter: Int, gain: Int): List<ByteArray> {
        val value = gain.coerceIn(-20, 0) * 100
        val sync = if (syncAnc) intArrayOf(2) else intArrayOf()
        val on = when (filter) {
            in 1..3 -> 0
            in 5..7 -> 4
            in 9..11 -> 6
            else -> 9
        }
        return buildList {
            if (filter == 0) add(RacePacket.of(JblRace.ANC, 0, 11, *sync))
            else {
                add(RacePacket.of(JblRace.ANC, 0, 10, filter, on, *sync))
                add(RacePacket.of(JblRace.ANC, 0, 15, value, value shr 8, *sync))
            }
            add(RacePacket.mmiGet(JblRace.MMI_ANC))
            add(RacePacket.mmiGet(TRANSPARENCY_GAIN))
        }.map(RacePacket::bytes)
    }

    private fun ring(key: String): List<ByteArray>? {
        if (agentRight == null || expectedRing != null) return null
        val side = when (key) {
            FIND_LEFT -> LEFT
            FIND_RIGHT -> RIGHT
            FIND_BOTH -> BOTH
            else -> return null
        }
        val stop = ring != null && ring != STOPPED
        expectedRing = if (stop) STOPPED else side
        return listOf(RacePacket.of(FIND_ME, if (stop) 0 else 1, 0, if (stop) BOTH else side).bytes())
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val category = PRESETS[name] ?: return null
        val modelChip = chip ?: return null
        return queueEq { JblAirohaEq.of(modelChip, true, null, category - 1, emptyList(), 0f, AirohaPeq.Library.SERIALIZE, selectOnly = true) }
    }

    override val eqBaseBands: List<EqBand> get() = UI_BANDS.map { EqBand(it, DEFAULT_Q, 0.0) }
    override val eqTuning: EqTuning get() = EqTuning()

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = curve(gains.map(Int::toDouble), null)

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? =
        if (preampDb != 0 || tune.size != UI_BANDS.size || tune.any { it.hz !in 20..20_000 || it.q !in 0.1..10.0 }) null
        else curve(gains, tune)

    private fun curve(gains: List<Double>, tune: List<EqBandTune>?): List<ByteArray>? {
        val modelChip = chip ?: return null
        if (gains.size != UI_BANDS.size) return null
        // Ten bands in the order Fairphone's app writes them; the screen's five keep their places whatever frequency the user gives them.
        val bands = DSP_BANDS.map { hz ->
            val shown = UI_BANDS.indexOf(hz)
            val own = if (shown < 0) null else tune?.get(shown)
            val gain = if (shown < 0) 0.0 else gains[shown].coerceIn(-eqRangeDb.toDouble(), eqRangeDb.toDouble())
            JblEqBand(2, (own?.hz ?: hz).toFloat(), gain.toFloat(), (own?.q ?: DEFAULT_Q).toFloat())
        }
        return queueEq {
            JblAirohaEq.of(modelChip, true, null, CUSTOM, bands, -12f, AirohaPeq.Library.SERIALIZE, uiFields = CUSTOM_UI_FIELDS)
        }
    }

    private fun queueEq(make: () -> JblAirohaEq?): List<ByteArray>? {
        if (transfer != null) {
            pendingEq = make
            return emptyList()
        }
        return beginEq(make() ?: return null, reading = false).map(RacePacket::bytes)
    }

    private fun beginEq(next: JblAirohaEq, reading: Boolean): List<RacePacket> {
        transfer = next
        readBack = reading
        val frames = next.start()
        transferFrame = frames.lastOrNull()
        if (frames.isEmpty()) transfer = null
        return frames
    }

    private fun startEqRead() {
        val modelChip = chip ?: return
        outbox += beginEq(JblAirohaEq.readBack(modelChip, true, null), reading = true)
    }

    private fun finishEq() {
        transfer = null
        transferFrame = null
        // Keep the next queued write for a read callback so that Conversation drains the outbox.
        pendingEq?.let { queued ->
            pendingEq = null
            queued()?.let { outbox += beginEq(it, reading = false) }
        }
    }

    private fun setValue(command: Command, value: Value) {
        state = state.copy(values = state.values + (command to value))
    }

    public companion object {
        public const val SPP: String = "00000000-0000-0000-0099-aabbccddeeff"

        /** The vendor's GATT byte stream uses at most 512 bytes per value, within the negotiated ATT limit. */
        public fun gattWrites(frame: ByteArray, mtu: Int): List<ByteArray> {
            val limit = (mtu.coerceAtLeast(23) - 3).coerceAtMost(512)
            if (frame.size <= limit) return listOf(frame)
            return (frame.indices step limit).map { frame.copyOfRange(it, minOf(it + limit, frame.size)) }
        }

        private const val CASE_BATTERY = 0x0015
        private const val CAPABILITIES = 0x0E30
        private const val DETECTION = 0x0E17
        private const val DETECTION_LOG = 6
        private const val WIND_SELECTOR = 0
        private const val ENVIRONMENT_SELECTOR = 3
        private const val DETECTION_QUERY = 2
        private const val FIND_ME = 0x2C01
        private const val TRANSPARENCY_GAIN = 7
        private const val LEFT = 0
        private const val RIGHT = 1
        private const val BOTH = 2
        private const val STOPPED = -1
        private const val CUSTOM = 101
        private const val DEFAULT_Q = 1.0
        private val CUSTOM_UI_FIELDS = JblAirohaEq.UiFields(payloadId = CUSTOM, ratesMask = 0x66, autoRescale = false)
        private val UI_BANDS = listOf(200, 550, 2000, 4000, 16000)
        private const val ANC_LEVEL = "anc_level"
        private const val PT_LEVEL = "ambient_volume"
        private const val WIND = "wind_detection"
        private const val ENVIRONMENT = "fairbuds_environment"
        private const val FIND_LEFT = "sh_find_left"
        private const val FIND_RIGHT = "sh_find_right"
        private const val FIND_BOTH = "fairbuds_find_both"
        private val ANC_FILTERS = 1..3
        private val TRANSPARENCY_FILTERS = (5..7).toSet() + (9..14).toSet()
        private val DSP_BANDS = listOf(200, 280, 400, 550, 770, 1000, 2000, 4000, 8000, 16000)
        private val PRESETS = linkedMapOf("Default" to 1, "Balanced" to 2, "Bass Boost" to 3, "Treble Boost" to 4, "Voice" to 5)

        private fun decode(bytes: ByteArray): RacePacket? =
            RaceParser().feed(bytes).singleOrNull()?.takeIf { it.bytes().contentEquals(bytes) }

        private fun ByteArray.s16(offset: Int = 0): Int =
            (this[offset].u8() or (this[offset + 1].u8() shl 8)).toShort().toInt()
    }
}
