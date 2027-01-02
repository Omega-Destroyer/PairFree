package io.github.omegadestroyer.pairfree.protocol.motorola

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.FitResult
import io.github.omegadestroyer.pairfree.protocol.FitTest
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.roundToInt

/**
 * Motorola's conversation with Moto Buds over their MIPP PDU protocol (docs/motorola/PROTOCOL.md).
 *
 * A frame is the brand's own HEAD ... TAIL bytes. Opening sends the profile version and feature list, then either the
 * list-support request or the app's three read batches, and when the hardware info has answered, the feature-gated reads.
 * All settings are brand rows here, with the app's labels, because the shared screens' noise names do not include
 * Motorola's Adaptive mode; the shared state carries the battery, firmware and fit test result.
 * Not tried on any device.
 */
public class MotorolaSession(public val model: MotorolaModel?) : SessionTalk<ByteArray>(), BandEq, FitTest {
    private var current: EarbudState = EarbudState(fitTest = model?.features?.contains(MotorolaFeatures.FIT_TEST) == true)
    override val state: EarbudState get() = current

    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 20L, startGapMs = 20L, pollMs = 30_000L, showAtStart = true)

    private val decoder = MotorolaCodec.Decoder()
    private val builder = MotorolaBuilder()
    private val outbox: MutableList<ByteArray> = ArrayList()
    private var dirty = false

    // ---- opening handshake ----
    private var profileVersion: Double? = null
    private var profileReceived = false
    private var profileTimedOut = false
    private var featuresReceived = false
    private var feature0Bit11 = false
    private var reportedFeatures: Set<Int>? = null
    private var initDecided = false
    private var listSupportSent = false
    private var bcdQueued = false
    private var configListSeen = false
    private val configSupport: MutableMap<Int, Int> = HashMap()
    private val configState: MutableMap<Int, Int> = HashMap()
    private var ready = false
    private val requested: MutableSet<Int> = HashSet()

    // ---- values read from the earbuds ----
    private var deviceName: String? = null
    private var colorId: Int? = null
    private var channelId: Int? = null
    private var primarySide: Int = 0
    private var hardwareModel: String? = null
    private var hardwareVersion: String? = null
    private var noiseMode: String? = null
    private var adaptState: Int? = null
    private var adaptScheme: Int? = null
    private var dangerState: Int? = null
    private var maxVolumeState: Int? = null
    private var boostVoiceState: Int? = null
    private var conversationState: Int? = null
    private var conversationOwn: Int? = null
    private var conversationOther: Int? = null
    private var spatialState: String? = null
    private var hiResSupport: Int? = null
    private var hiResState: Int? = null
    private var lowLatencyState: Int? = null
    private var volumeBoostState: Int? = null
    private var autoVolumeState: Int? = null
    private var caseRecordingState: Int? = null
    private var bassState: Int? = null
    private var leakageState: Int? = null
    private var inEarState: Int? = null
    private var dualSupport: Int? = null
    private var dualState: Int? = null
    private var leAudioSupport: Int? = null
    private var leAudioState: Int? = null
    private var demoState: Int? = null
    private var findLeft: Boolean = false
    private var findRight: Boolean = false
    private val gestureLeft: IntArray = IntArray(7) { -1 }
    private val gestureRight: IntArray = IntArray(7) { -1 }

    // ---- EQ ----
    private var eqReportValue: BandEqReport? = null
    override val eqReport: BandEqReport? get() = eqReportValue
    override val eq: Any? get() = eqReportValue
    private var eqPresent: Int? = null
    private var eqSets: List<Int>? = null
    private var eqSelectedSet: Int? = null
    private var eqBandCount: Int? = null
    private var eqUserBands: List<EqBandTune>? = null
    private var eqUserGains: List<Double>? = null
    private var eqUserSet: Int? = null

    private fun hasFeature(feature: Int): Boolean = model?.features?.contains(feature) ?: reportedFeatures?.contains(feature) ?: false

    private fun supportsConversation(): Boolean = hasFeature(MotorolaFeatures.CONVERSATION_AWARENESS) || configSupport[26] == 1

    private fun markChanged() { dirty = true }

    private fun put(command: Command, value: Value) {
        if (current.values[command] != value) {
            current = current.copy(values = current.values + (command to value))
            dirty = true
        }
    }

    private fun putBattery(command: Command, percent: Int?) {
        val value = percent?.coerceIn(0, 100)
        val old = current.values[command] as? Value.Number
        if (old?.value != value) {
            current = current.copy(values = current.values + (command to Value.Number(value)))
            dirty = true
        }
    }

    private fun u8(b: Byte): Int = b.toInt() and 0xFF

    // ---- opening ----

    override fun start(): List<ByteArray> = listOf(
        builder.frame(MotorolaCommands.GET_PROFILE_VERSION),
        builder.frame(MotorolaCommands.GET_SUPPORT_FEATURES),
    )

    override fun poll(): List<ByteArray> = listOf(builder.frame(MotorolaCommands.GET_BATTERY_LEVEL))

    override fun bytes(message: ByteArray): ByteArray = message

    private fun decideInit() {
        if (initDecided || !featuresReceived) return
        if (!profileReceived && !profileTimedOut) return
        initDecided = true
        val version = profileVersion ?: 0.0
        if (version >= 1.8 && feature0Bit11) {
            // BudsProxy.j: list support info and configs (profile version >= 1.8 and feature 0 action 11 present).
            listSupportSent = true
            outbox += builder.frame(MotorolaCommands.LIST_SUPPORT_INFO_AND_CONFIGS, byteArrayOf(0xFC.toByte(), 0xFF.toByte(), 0x05, 0x00))
        } else {
            queueBcd(skipConfigList = false)
        }
    }

    private fun queueRead(opcode: Int, payload: ByteArray = ByteArray(0)) {
        if (requested.add(opcode)) outbox += builder.frame(opcode, payload)
    }

    private fun queueBcd(skipConfigList: Boolean) {
        if (bcdQueued) return
        bcdQueued = true
        val info = intArrayOf(
            MotorolaCommands.GET_DEVICE_NAME,
            MotorolaCommands.GET_HARDWARE_INFO,
            MotorolaCommands.GET_BATTERY_LEVEL,
            MotorolaCommands.GET_PRIMARY_EARBUD,
            MotorolaCommands.GET_CHANNEL_ID,
            MotorolaCommands.GET_EARBUDS_COLOR,
        )
        val config = intArrayOf(
            MotorolaCommands.GET_SUPPORT_CONFIGURATIONS,
            MotorolaCommands.GET_TOGGLE_CONFIGS,
            MotorolaCommands.GET_CURRENT_ANC_MODE,
            MotorolaCommands.GET_ADAPTATION_STATUS,
        )
        val eq = intArrayOf(
            MotorolaCommands.GET_EQ_STATE,
            MotorolaCommands.GET_AVAILABLE_EQ_SETS,
            MotorolaCommands.GET_EQ_SET,
            MotorolaCommands.GET_USER_EQ_NUM_OF_BANDS,
        )
        for (op in info) queueRead(op)
        for (op in config) if (!(skipConfigList && op == MotorolaCommands.GET_SUPPORT_CONFIGURATIONS)) queueRead(op)
        for (op in eq) queueRead(op)
    }

    private fun markReady() {
        if (ready) return
        ready = true
        // The app asks the feature-gated settings when their screens need them; PairFree reads every one its model offers.
        if (hasFeature(MotorolaFeatures.DANGER_DETECTION)) queueRead(MotorolaCommands.GET_DANGER_DETECTION_STATE)
        if (hasFeature(MotorolaFeatures.MAX_VOLUME_PROTECTION)) queueRead(MotorolaCommands.GET_MAX_VOLUME_PROTECTION_STATE)
        if (hasFeature(MotorolaFeatures.BOOST_VOICE_STRONGLY)) queueRead(MotorolaCommands.GET_BOOST_VOICE_STRONGLY_STATE)
        if (supportsConversation()) queueRead(MotorolaCommands.GET_CONVERSATION_AWARENESS_STATE)
        if (hasFeature(MotorolaFeatures.SPATIAL_AUDIO)) queueRead(MotorolaCommands.GET_SPATIAL_AUDIO_STATE)
        if (hasFeature(MotorolaFeatures.HI_RES)) queueRead(MotorolaCommands.GET_HI_RES_MODE)
        if (hasFeature(MotorolaFeatures.GAME_MODE)) queueRead(MotorolaCommands.GET_GAME_MODE)
        if (hasFeature(MotorolaFeatures.VOLUME_BOOST) && channelId == 1) queueRead(MotorolaCommands.GET_VOLUME_BOOST_STATE)
        if (hasFeature(MotorolaFeatures.AUTO_VOLUME)) queueRead(MotorolaCommands.GET_AUTO_VOLUME_STATE)
        if (hasFeature(MotorolaFeatures.CASE_RECORDING)) queueRead(MotorolaCommands.GET_CASE_RECORDING_STATE)
        if (hasFeature(MotorolaFeatures.BASS_ENHANCEMENT)) queueRead(MotorolaCommands.GET_BASS_ENHANCEMENT_STATE)
        if (hasFeature(MotorolaFeatures.LEAKAGE_COMPENSATION)) queueRead(MotorolaCommands.GET_LEAKAGE_COMPENSATION_STATE)
        if (hasFeature(MotorolaFeatures.IN_EAR)) queueRead(MotorolaCommands.GET_IN_EAR_DETECTION_STATE)
        if (hasFeature(MotorolaFeatures.DUAL_CONNECTION)) queueRead(MotorolaCommands.GET_DUAL_CONNECTION_STATE)
        if (hasFeature(MotorolaFeatures.LE_AUDIO)) queueRead(MotorolaCommands.GET_LE_AUDIO_STATE)
        queueRead(MotorolaCommands.GET_DEMO_STATE)
    }

    override fun takeOutbox(): List<ByteArray> {
        if (outbox.isEmpty()) return emptyList()
        val out = outbox.toList()
        outbox.clear()
        return out
    }

    override fun unanswered(sent: ByteArray): Boolean {
        val f = MotorolaCodec.parse(sent) ?: return false
        when (f.opcode) {
            MotorolaCommands.GET_PROFILE_VERSION -> {
                profileTimedOut = true
                decideInit()
            }
            MotorolaCommands.GET_SUPPORT_FEATURES -> if (!initDecided) {
                initDecided = true
                queueBcd(skipConfigList = false)
            }
            MotorolaCommands.LIST_SUPPORT_INFO_AND_CONFIGS -> if (listSupportSent && !bcdQueued) queueBcd(skipConfigList = configListSeen)
        }
        return false
    }

    override fun replyMs(message: ByteArray): Long {
        val f = MotorolaCodec.parse(message) ?: return 0L
        return if (f.opcode in READ_WAIT) pacing.replyMs else 0L
    }

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val f = MotorolaCodec.parse(sent) ?: return false
        val g = got as? MotorolaFrame ?: return false
        if (g.type != MotorolaWire.TYPE_RESPONSE_NO_ACK && g.type != MotorolaWire.TYPE_RESPONSE_ACK &&
            g.type != MotorolaWire.TYPE_NOTIFICATION_NO_ACK && g.type != MotorolaWire.TYPE_NOTIFICATION_ACK
        ) return false
        return when (f.opcode) {
            MotorolaCommands.GET_PROFILE_VERSION -> g.opcode == MotorolaCommands.GET_PROFILE_VERSION
            MotorolaCommands.GET_SUPPORT_FEATURES -> g.opcode == MotorolaCommands.GET_SUPPORT_FEATURES
            MotorolaCommands.GET_SUPPORT_CONFIGURATIONS -> g.opcode == MotorolaCommands.GET_SUPPORT_CONFIGURATIONS
            MotorolaCommands.LIST_SUPPORT_INFO_AND_CONFIGS -> g.opcode == MotorolaCommands.LIST_SUPPORT_INFO_AND_CONFIGS || g.opcode == MotorolaCommands.GET_SUPPORT_CONFIGURATIONS
            MotorolaCommands.GET_DEVICE_NAME -> g.opcode == MotorolaCommands.GET_DEVICE_NAME
            MotorolaCommands.GET_HARDWARE_INFO -> g.opcode == MotorolaCommands.GET_HARDWARE_INFO
            MotorolaCommands.GET_BATTERY_LEVEL -> g.opcode == MotorolaCommands.GET_BATTERY_LEVEL || g.opcode == MotorolaCommands.BATTERY_LEVEL_CHANGED
            MotorolaCommands.GET_PRIMARY_EARBUD -> g.opcode == MotorolaCommands.GET_PRIMARY_EARBUD || g.opcode == MotorolaCommands.PRIMARY_EARBUD_CHANGED
            MotorolaCommands.GET_EARBUDS_COLOR -> g.opcode == MotorolaCommands.GET_EARBUDS_COLOR
            MotorolaCommands.GET_CHANNEL_ID -> g.opcode == MotorolaCommands.GET_CHANNEL_ID
            MotorolaCommands.GET_TOGGLE_CONFIGS -> g.opcode == MotorolaCommands.GET_TOGGLE_CONFIGS
            MotorolaCommands.GET_DEMO_STATE -> g.opcode == MotorolaCommands.GET_DEMO_STATE || g.opcode == MotorolaCommands.DEMO_STATE_CHANGED
            MotorolaCommands.GET_CURRENT_ANC_MODE -> g.opcode == MotorolaCommands.GET_CURRENT_ANC_MODE || g.opcode == MotorolaCommands.ANC_MODE_CHANGED
            MotorolaCommands.GET_ADAPTATION_STATUS -> g.opcode == MotorolaCommands.GET_ADAPTATION_STATUS || g.opcode == MotorolaCommands.ADAPTATION_STATUS_CHANGED
            MotorolaCommands.GET_DANGER_DETECTION_STATE -> g.opcode == MotorolaCommands.GET_DANGER_DETECTION_STATE || g.opcode == MotorolaCommands.DANGER_DETECTION_STATE_CHANGED
            MotorolaCommands.GET_MAX_VOLUME_PROTECTION_STATE -> g.opcode == MotorolaCommands.GET_MAX_VOLUME_PROTECTION_STATE || g.opcode == MotorolaCommands.MAX_VOLUME_PROTECTION_STATE_CHANGED
            MotorolaCommands.GET_BOOST_VOICE_STRONGLY_STATE -> g.opcode == MotorolaCommands.GET_BOOST_VOICE_STRONGLY_STATE || g.opcode == MotorolaCommands.BOOST_VOICE_STRONGLY_STATE_CHANGED
            MotorolaCommands.GET_CONVERSATION_AWARENESS_STATE -> g.opcode == MotorolaCommands.GET_CONVERSATION_AWARENESS_STATE || g.opcode == MotorolaCommands.CONVERSATION_AWARENESS_STATE_CHANGED
            MotorolaCommands.GET_EQ_STATE -> g.opcode == MotorolaCommands.GET_EQ_STATE || g.opcode == MotorolaCommands.EQ_STATE_CHANGED
            MotorolaCommands.GET_AVAILABLE_EQ_SETS -> g.opcode == MotorolaCommands.GET_AVAILABLE_EQ_SETS
            MotorolaCommands.GET_EQ_SET -> g.opcode == MotorolaCommands.GET_EQ_SET || g.opcode == MotorolaCommands.EQ_SET_CHANGED
            MotorolaCommands.GET_USER_EQ_NUM_OF_BANDS -> g.opcode == MotorolaCommands.GET_USER_EQ_NUM_OF_BANDS
            MotorolaCommands.GET_USER_SET_CONFIG -> g.opcode == MotorolaCommands.GET_USER_SET_CONFIG || g.opcode == MotorolaCommands.EQ_USER_BANDS_CHANGED
            MotorolaCommands.GET_SPATIAL_AUDIO_STATE -> g.opcode == MotorolaCommands.GET_SPATIAL_AUDIO_STATE || g.opcode == MotorolaCommands.SPATIAL_AUDIO_STATE_CHANGED
            MotorolaCommands.GET_HI_RES_MODE -> g.opcode == MotorolaCommands.GET_HI_RES_MODE || g.opcode == MotorolaCommands.HI_RES_MODE_STATE_CHANGED
            MotorolaCommands.GET_GAME_MODE -> g.opcode == MotorolaCommands.GET_GAME_MODE || g.opcode == MotorolaCommands.GAME_MODE_STATE_CHANGED
            MotorolaCommands.GET_VOLUME_BOOST_STATE -> g.opcode == MotorolaCommands.GET_VOLUME_BOOST_STATE || g.opcode == MotorolaCommands.VOLUME_BOOST_STATE_CHANGED
            MotorolaCommands.GET_AUTO_VOLUME_STATE -> g.opcode == MotorolaCommands.GET_AUTO_VOLUME_STATE || g.opcode == MotorolaCommands.AUTO_VOLUME_STATE_CHANGED
            MotorolaCommands.GET_CASE_RECORDING_STATE -> g.opcode == MotorolaCommands.GET_CASE_RECORDING_STATE || g.opcode == MotorolaCommands.CASE_RECORDING_STATE_CHANGED
            MotorolaCommands.GET_BASS_ENHANCEMENT_STATE -> g.opcode == MotorolaCommands.GET_BASS_ENHANCEMENT_STATE || g.opcode == MotorolaCommands.BASS_ENHANCEMENT_STATE_CHANGED
            MotorolaCommands.GET_LEAKAGE_COMPENSATION_STATE -> g.opcode == MotorolaCommands.GET_LEAKAGE_COMPENSATION_STATE || g.opcode == MotorolaCommands.LEAKAGE_COMPENSATION_STATE_CHANGED
            MotorolaCommands.GET_IN_EAR_DETECTION_STATE -> g.opcode == MotorolaCommands.GET_IN_EAR_DETECTION_STATE || g.opcode == MotorolaCommands.IN_EAR_DETECTION_STATE_NOTIFICATION
            MotorolaCommands.GET_DUAL_CONNECTION_STATE -> g.opcode == MotorolaCommands.GET_DUAL_CONNECTION_STATE || g.opcode == MotorolaCommands.DUAL_CONNECTION_STATE_CHANGED_NOTIFICATION
            MotorolaCommands.GET_LE_AUDIO_STATE -> g.opcode == MotorolaCommands.GET_LE_AUDIO_STATE || g.opcode == MotorolaCommands.LE_AUDIO_STATE_CHANGED_NOTIFICATION
            else -> g.opcode == f.opcode
        }
    }

    // ---- receiving ----

    override fun feed(bytes: ByteArray): Fed {
        val frames = decoder.feed(bytes)
        if (frames.isEmpty()) return Fed(false)
        val answers = ArrayList<Any>()
        for (frame in frames) {
            guarded {
                keep(frame)
                if (frame.type != MotorolaWire.TYPE_RESPONSE_NO_ACK && frame.type != MotorolaWire.TYPE_RESPONSE_ACK &&
                    frame.type != MotorolaWire.TYPE_NOTIFICATION_NO_ACK && frame.type != MotorolaWire.TYPE_NOTIFICATION_ACK
                ) return@guarded
                handle(frame)
                answers += frame
            }
        }
        val changed = dirty
        dirty = false
        return Fed(changed, answers)
    }

    /**
     * The last answer to each read, for the device report: its type, result, length and first bytes. An error answer is kept too (a model
     * that refuses the battery read shows it here, issue #559). The name and the hardware info's serial numbers are left out.
     */
    public val replies: Map<Int, String> get() = kept
    private val kept = linkedMapOf<Int, String>()

    private fun keep(frame: MotorolaFrame) {
        if (frame.opcode !in READ_WAIT && frame.opcode !in setOf(MotorolaCommands.BATTERY_LEVEL_CHANGED)) return
        val p = frame.payload
        val shown = when (frame.opcode) {
            MotorolaCommands.GET_DEVICE_NAME -> ""
            // The model id (bytes 0 to 29) and the versions (87 on); the serial numbers stand between.
            MotorolaCommands.GET_HARDWARE_INFO ->
                p.copyOfRange(0, minOf(30, p.size)).hexLine() + " .. " + p.copyOfRange(minOf(87, p.size), minOf(94, p.size)).hexLine()
            else -> p.copyOfRange(0, minOf(REPORT_BYTES, p.size)).hexLine()
        }
        kept[frame.opcode] = "type ${frame.type} result ${frame.result} length ${p.size}: $shown"
    }

    private fun handle(frame: MotorolaFrame) {
        val p = frame.payload
        when (frame.opcode) {
            MotorolaCommands.GET_PROFILE_VERSION -> {
                if (p.size < 2) return
                val text = "${u8(p[0])}.${u8(p[1])}"
                profileVersion = text.toDoubleOrNull() ?: 0.0
                profileReceived = true
                decideInit()
            }
            MotorolaCommands.GET_SUPPORT_FEATURES -> parseFeatures(p)
            MotorolaCommands.GET_SUPPORT_CONFIGURATIONS, MotorolaCommands.LIST_SUPPORT_INFO_AND_CONFIGS -> {
                val parsed = parseConfigList(p)
                if (parsed) {
                    configListSeen = true
                    if (listSupportSent && !bcdQueued) queueBcd(skipConfigList = true)
                    if (ready && supportsConversation()) queueRead(MotorolaCommands.GET_CONVERSATION_AWARENESS_STATE)
                } else if (frame.opcode == MotorolaCommands.LIST_SUPPORT_INFO_AND_CONFIGS && listSupportSent && !bcdQueued) {
                    queueBcd(skipConfigList = configListSeen)
                }
            }
            MotorolaCommands.GET_DEVICE_NAME -> {
                val name = nulString(p, 0, p.size)
                if (name != null && deviceName != name) { deviceName = name; markChanged() }
            }
            MotorolaCommands.GET_HARDWARE_INFO -> parseHardware(p)
            MotorolaCommands.GET_BATTERY_LEVEL, MotorolaCommands.BATTERY_LEVEL_CHANGED -> {
                if (p.size < 3) return
                fun level(b: Byte): Int? = if (u8(b) == MotorolaWire.BATTERY_ABSENT) null else minOf(u8(b) and 0x7F, 100)
                putBattery(Command.BATTERY_LEFT, level(p[0]))
                putBattery(Command.BATTERY_RIGHT, level(p[1]))
                putBattery(Command.BATTERY_CASE, level(p[2]))
            }
            MotorolaCommands.GET_PRIMARY_EARBUD, MotorolaCommands.PRIMARY_EARBUD_CHANGED -> {
                if (p.isEmpty()) return
                val side = u8(p[0])
                if ((side == 0 || side == 1) && primarySide != side) { primarySide = side; markChanged() }
            }
            MotorolaCommands.GET_EARBUDS_COLOR -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (colorId != v) { colorId = v; markChanged() }
            }
            MotorolaCommands.GET_CHANNEL_ID -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (channelId != v) { channelId = v; markChanged() }
                if (ready && v == 1 && hasFeature(MotorolaFeatures.VOLUME_BOOST)) queueRead(MotorolaCommands.GET_VOLUME_BOOST_STATE)
            }
            MotorolaCommands.GET_TOGGLE_CONFIGS -> parseToggleConfigs(p)
            MotorolaCommands.SET_TOGGLE_CONFIG -> Unit
            MotorolaCommands.TOGGLE_CONFIG_STATUS_CHANGED -> {
                if (p.size < 3) return
                val unit = u8(p[0]); val index = u8(p[1]); val action = u8(p[2])
                if (index !in 0..6) return
                if (unit == 0 && gestureLeft[index] != action) { gestureLeft[index] = action; markChanged() }
                if (unit == 1 && gestureRight[index] != action) { gestureRight[index] = action; markChanged() }
            }
            MotorolaCommands.GET_DEMO_STATE, MotorolaCommands.DEMO_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (demoState != v) { demoState = v; markChanged() }
            }
            MotorolaCommands.GET_CURRENT_ANC_MODE, MotorolaCommands.ANC_MODE_CHANGED -> {
                if (p.size < 2) return
                val token = noiseToken(u8(p[0]), u8(p[1])) ?: return
                if (noiseMode != token) { noiseMode = token; markChanged() }
            }
            MotorolaCommands.GET_ADAPTATION_STATUS, MotorolaCommands.ADAPTATION_STATUS_CHANGED -> {
                if (p.size < 2) return
                val state = u8(p[0]); val scheme = u8(p[1])
                if (adaptState != state || adaptScheme != scheme) {
                    adaptState = state; adaptScheme = scheme; markChanged()
                }
            }
            MotorolaCommands.GET_DANGER_DETECTION_STATE, MotorolaCommands.DANGER_DETECTION_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (dangerState != v) { dangerState = v; markChanged() }
            }
            MotorolaCommands.GET_MAX_VOLUME_PROTECTION_STATE, MotorolaCommands.MAX_VOLUME_PROTECTION_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (maxVolumeState != v) { maxVolumeState = v; markChanged() }
            }
            MotorolaCommands.GET_BOOST_VOICE_STRONGLY_STATE, MotorolaCommands.BOOST_VOICE_STRONGLY_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (boostVoiceState != v) { boostVoiceState = v; markChanged() }
            }
            MotorolaCommands.GET_CONVERSATION_AWARENESS_STATE, MotorolaCommands.CONVERSATION_AWARENESS_STATE_CHANGED -> {
                if (p.isEmpty()) return
                val state = u8(p[0])
                val own = if (p.size >= 2) u8(p[1]) else conversationOwn
                val other = if (p.size >= 3) u8(p[2]) else conversationOther
                if (conversationState != state || conversationOwn != own || conversationOther != other) {
                    conversationState = state; conversationOwn = own; conversationOther = other; markChanged()
                }
            }
            MotorolaCommands.GET_EQ_STATE, MotorolaCommands.EQ_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (eqPresent != v) { eqPresent = v; markChanged() }
            }
            MotorolaCommands.GET_AVAILABLE_EQ_SETS -> {
                if (p.isEmpty()) return
                val count = u8(p[0])
                if (p.size < count + 2) return
                val ids = (0 until minOf(count, p.size - 2)).map { u8(p[it + 2]) }
                eqSets = ids
                if (63 in ids) queueRead(MotorolaCommands.GET_USER_SET_CONFIG, byteArrayOf(63))
                markChanged()
            }
            MotorolaCommands.GET_EQ_SET, MotorolaCommands.EQ_SET_CHANGED -> if (p.isNotEmpty()) {
                val set = u8(p[0])
                if (eqSelectedSet != set) { eqSelectedSet = set; markChanged() }
                updateEqReport()
                if (set == 63 && eqUserBands == null) queueRead(MotorolaCommands.GET_USER_SET_CONFIG, byteArrayOf(63))
            }
            MotorolaCommands.GET_USER_EQ_NUM_OF_BANDS -> if (p.isNotEmpty()) {
                val n = u8(p[0])
                if (eqBandCount != n) { eqBandCount = n; markChanged() }
                markReady()
            }
            MotorolaCommands.GET_USER_SET_CONFIG, MotorolaCommands.SET_USER_SET_CONFIG, MotorolaCommands.EQ_USER_BANDS_CHANGED -> parseUserEq(p)
            MotorolaCommands.SET_EQ_SET -> Unit
            MotorolaCommands.GET_SPATIAL_AUDIO_STATE, MotorolaCommands.SPATIAL_AUDIO_STATE_CHANGED -> {
                if (p.size < 2) return
                val token = spatialToken(u8(p[0]), u8(p[1]))
                if (spatialState != token) { spatialState = token; markChanged() }
            }
            MotorolaCommands.GET_HI_RES_MODE, MotorolaCommands.HI_RES_MODE_STATE_CHANGED -> {
                if (p.size >= 2) {
                    val support = u8(p[0]); val state = u8(p[1])
                    if (hiResSupport != support || hiResState != state) { hiResSupport = support; hiResState = state; markChanged() }
                } else if (p.size == 1) {
                    val state = u8(p[0])
                    if (hiResState != state) { hiResState = state; markChanged() }
                }
            }
            MotorolaCommands.GET_GAME_MODE, MotorolaCommands.GAME_MODE_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (lowLatencyState != v) { lowLatencyState = v; markChanged() }
            }
            MotorolaCommands.GET_VOLUME_BOOST_STATE, MotorolaCommands.VOLUME_BOOST_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (volumeBoostState != v) { volumeBoostState = v; markChanged() }
            }
            MotorolaCommands.GET_AUTO_VOLUME_STATE, MotorolaCommands.AUTO_VOLUME_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (autoVolumeState != v) { autoVolumeState = v; markChanged() }
            }
            MotorolaCommands.GET_CASE_RECORDING_STATE, MotorolaCommands.CASE_RECORDING_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (caseRecordingState != v) { caseRecordingState = v; markChanged() }
            }
            MotorolaCommands.GET_BASS_ENHANCEMENT_STATE, MotorolaCommands.BASS_ENHANCEMENT_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (bassState != v) { bassState = v; markChanged() }
            }
            MotorolaCommands.GET_LEAKAGE_COMPENSATION_STATE, MotorolaCommands.LEAKAGE_COMPENSATION_STATE_CHANGED -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (leakageState != v) { leakageState = v; markChanged() }
            }
            MotorolaCommands.GET_IN_EAR_DETECTION_STATE, MotorolaCommands.IN_EAR_DETECTION_STATE_NOTIFICATION -> if (p.isNotEmpty()) {
                val v = u8(p[0]); if (inEarState != v) { inEarState = v; markChanged() }
            }
            MotorolaCommands.FIT_STATUS_CHANGED -> {
                if (p.size < 2) return
                val left = if (u8(p[0]) == 1) FitResult.Fit.GOOD else FitResult.Fit.NOT_FIT
                val right = if (u8(p[1]) == 1) FitResult.Fit.GOOD else FitResult.Fit.NOT_FIT
                val result = FitResult(left, right)
                if (current.fit != result) { current = current.copy(fit = result); markChanged() }
            }
            MotorolaCommands.FIND_MY_DEVICE_STATE_NOTIFICATION -> {
                if (p.size < 2) return
                val l = u8(p[0]) == 1; val r = u8(p[1]) == 1
                if (findLeft != l || findRight != r) { findLeft = l; findRight = r; markChanged() }
            }
            // The reply and the notification alike are support then state, as the app reads them (BudsProxy, 1030 and 1039). Reading the first byte of the reply
            // as the state showed the switch on whenever the earbuds could do it (issue #482).
            MotorolaCommands.GET_DUAL_CONNECTION_STATE, MotorolaCommands.DUAL_CONNECTION_STATE_CHANGED_NOTIFICATION -> {
                if (p.size < 2) return
                val support = u8(p[0]); val state = u8(p[1])
                if (dualSupport != support || dualState != state) { dualSupport = support; dualState = state; markChanged() }
            }
            MotorolaCommands.GET_LE_AUDIO_STATE, MotorolaCommands.LE_AUDIO_STATE_CHANGED_NOTIFICATION -> {
                if (p.size >= 2) {
                    val support = u8(p[0]); val state = u8(p[1])
                    if (leAudioSupport != support || leAudioState != state) { leAudioSupport = support; leAudioState = state; markChanged() }
                } else if (p.size == 1) {
                    val state = u8(p[0])
                    if (leAudioState != state) { leAudioState = state; markChanged() }
                }
            }
            MotorolaCommands.SET_DEMO_STATE -> Unit
            MotorolaCommands.IN_EAR_STATUS_CHANGED, MotorolaCommands.IN_CASE_STATUS_INDICATION -> Unit
        }
    }

    private fun parseFeatures(p: ByteArray) {
        if (p.isEmpty()) return
        val count = u8(p[0])
        val ids = LinkedHashSet<Int>()
        var bit11 = false
        var at = 1
        for (i in 0 until count) {
            if (at + 4 > p.size) break
            val id = u8(p[at])
            val actions = u8(p[at + 3])
            if (at + 4 + actions > p.size) break
            ids += id
            if (id == 0) {
                val limit = 17
                var mask = 0
                for (k in 0 until minOf(limit, actions)) if (u8(p[at + 4 + k]) == k) mask = mask or (1 shl k)
                bit11 = ((mask ushr 11) and 1) == 1
            }
            at += 4 + actions
        }
        reportedFeatures = ids
        feature0Bit11 = bit11
        featuresReceived = true
        val fit = hasFeature(MotorolaFeatures.FIT_TEST)
        if (current.fitTest != fit) { current = current.copy(fitTest = fit); markChanged() }
        decideInit()
    }

    private fun parseConfigList(p: ByteArray): Boolean {
        if (p.isEmpty()) return false
        val count = u8(p[0])
        if (count > 60 || p.size < 1 + 3 * count) return false
        for (i in 0 until count) {
            val at = 1 + 3 * i
            val type = u8(p[at]); val support = u8(p[at + 1]); val state = u8(p[at + 2])
            configSupport[type] = support
            configState[type] = state
        }
        return true
    }

    private fun parseHardware(p: ByteArray) {
        if (p.size < 4) return
        val modelId = nulString(p, 0, minOf(30, p.size))
        val fm = if (p.size > 87) {
            val end = minOf(91, p.size)
            buildString {
                for (i in 87 until end) {
                    val b = u8(p[i])
                    if (b > 57) append(b - 48) else append(b.toChar())
                }
            }
        } else null
        val hw = if (p.size > 91) nulString(p, 91, minOf(3, p.size - 91)) else null
        if (!modelId.isNullOrEmpty() && hardwareModel != modelId) { hardwareModel = modelId; markChanged() }
        if (hw != null && hardwareVersion != hw) { hardwareVersion = hw; markChanged() }
        if (!fm.isNullOrEmpty()) put(Command.FIRMWARE_VERSION, Value.Text(fm))
        markReady()
    }

    private fun parseToggleConfigs(p: ByteArray) {
        val left = IntArray(7) { -1 }
        val right = IntArray(7) { -1 }
        val half = p.size / 2
        val count = minOf(7, half / 2)
        for (i in 0 until count) {
            val at = 2 * i
            left[i] = u8(p[1 + at])
            right[i] = u8(p[half + 1 + at])
        }
        if (!left.contentEquals(gestureLeft) || !right.contentEquals(gestureRight)) {
            left.copyInto(gestureLeft); right.copyInto(gestureRight); markChanged()
        }
    }

    private fun parseUserEq(p: ByteArray) {
        if (p.size < 13) return
        val set = u8(p[0])
        val leftGain = MotorolaCodec.f32le(p, 1)
        val rightGain = MotorolaCodec.f32le(p, 5)
        val count = MotorolaCodec.i32le(p, 9)
        if (count !in 1..10) return
        if (p.size < 13 + 16 * count) return
        val clamped = count == 5
        val gains = ArrayList<Double>(count)
        val tune = ArrayList<EqBandTune>(count)
        val base = if (count == 5) MotorolaTables.EQ_5_BAND_HZ else MotorolaTables.EQ_10_BAND_HZ
        for (i in 0 until count) {
            val at = 13 + 16 * i
            val gain = MotorolaCodec.f32le(p, at + 4).takeIf { it.isFinite() }?.toDouble() ?: 0.0
            val range = if (clamped) 10.0 else 3.0
            val g = gain.coerceIn(-range, range)
            val freq = MotorolaCodec.f32le(p, at + 8)
            val q = MotorolaCodec.f32le(p, at + 12)
            gains += g
            tune += EqBandTune(
                hz = if (freq.isFinite() && freq > 0f) freq.roundToInt().coerceAtLeast(1) else base.getOrElse(i) { 1000 },
                q = if (q.isFinite() && q > 0f) q.toDouble() else MotorolaWire.EQ_DEFAULT_Q,
            )
        }
        eqUserBands = tune
        eqUserGains = gains
        eqUserSet = set
        if (count == 5 || count == 10) eqBandCount = count
        if (set == 63) {
            if (eqSelectedSet == null) eqSelectedSet = 63
        }
        updateEqReport()
        markChanged()
    }

    /** The presets' names on this model: the Fusion's first one is Warm bass in its app (issue #482). */
    private val presetNames: Map<Int, String> =
        if (model?.internalName == "uke_lite") MotorolaTables.EQ_PRESET_NAMES + (1 to "Warm bass") else MotorolaTables.EQ_PRESET_NAMES

    private fun updateEqReport() {
        val set = eqSelectedSet ?: return
        when (val name = presetNames[set]) {
            null -> if (set == MotorolaWire.EQ_DEFAULT_SET) {
                val gains = eqUserGains ?: return
                eqReportValue = BandEqReport(
                    preset = null,
                    gains = gains.map { it.roundToInt() },
                    gainsDb = gains,
                    tune = eqUserBands,
                )
            }
            else -> eqReportValue = BandEqReport(name, null)
        }
    }

    private fun nulString(p: ByteArray, from: Int, length: Int): String? {
        if (from >= p.size || length <= 0) return null
        val end = minOf(p.size, from + length)
        var stop = end
        for (i in from until end) if (p[i].toInt() == 0) { stop = i; break }
        if (stop <= from) return null
        return p.copyOfRange(from, stop).decodeToString()
    }

    private fun noiseToken(mode: Int, type: Int): String? = when (mode) {
        0 -> "off"
        1 -> if (type == 1) "adaptive" else "anc"
        2 -> "transparency"
        else -> null
    }

    private fun spatialToken(b0: Int, b1: Int): String = when {
        b0 == 1 && b1 == 0 -> "on"
        b0 == 1 && b1 == 1 -> "head_tracking"
        else -> "off"
    }

    // ---- settings rows ----

    override val groups: List<SettingGroup>
        get() {
            val out = ArrayList<SettingGroup>()

            val noise = ArrayList<Setting>()
            if (hasFeature(MotorolaFeatures.ACTIVE_NOISE_CANCELLATION) && noiseMode != null) {
                noise += Setting.Choice("motorola_noise_mode", noiseMode, listOf("off", "transparency", "adaptive", "anc"))
            }
            if (hasFeature(MotorolaFeatures.ADAPTIVE_HEARING) && adaptState != null) {
                noise += Setting.Action("motorola_adaptive_hearing", active = adaptState == 1)
            }
            if (noise.isNotEmpty()) out += SettingGroup("motorola_noise", SettingTab.HOME, noise)

            val sound = ArrayList<Setting>()
            if (hasFeature(MotorolaFeatures.SPATIAL_AUDIO) && spatialState != null) {
                val options = if (hasFeature(MotorolaFeatures.HEAD_TRACKING)) listOf("off", "on", "head_tracking") else listOf("off", "on")
                sound += Setting.Choice("motorola_spatial_audio", spatialState, options)
            }
            if (hasFeature(MotorolaFeatures.HI_RES) && hiResState != null && (hiResSupport == null || hiResSupport == 1)) {
                sound += Setting.Toggle("motorola_hi_res", hiResState == 1)
            }
            if (hasFeature(MotorolaFeatures.GAME_MODE) && lowLatencyState != null) {
                sound += Setting.Toggle("motorola_low_latency", lowLatencyState == 1)
            }
            if (hasFeature(MotorolaFeatures.VOLUME_BOOST) && channelId == 1 && volumeBoostState != null) {
                sound += Setting.Toggle("motorola_volume_boost", volumeBoostState == 1)
            }
            if (hasFeature(MotorolaFeatures.AUTO_VOLUME) && autoVolumeState != null) {
                sound += Setting.Toggle("motorola_auto_volume", autoVolumeState == 1)
            }
            if (hasFeature(MotorolaFeatures.BASS_ENHANCEMENT) && bassState != null) {
                sound += Setting.Toggle("motorola_bass_enhancement", bassState == 1)
            }
            if (hasFeature(MotorolaFeatures.LEAKAGE_COMPENSATION) && leakageState != null) {
                sound += Setting.Toggle("motorola_leakage_compensation", leakageState == 1)
            }
            if (model != null || eqSelectedSet != null || eqPresent != null) {
                sound += Setting.Action("motorola_eq_reset")
            }
            if (sound.isNotEmpty()) out += SettingGroup("motorola_sound", SettingTab.SOUND, sound)

            val device = ArrayList<Setting>()
            deviceName?.let { device += Setting.Text("motorola_device_name", it, 63) }
            if (hasFeature(MotorolaFeatures.DUAL_CONNECTION) && dualState != null) {
                device += Setting.Toggle("motorola_dual_connection", dualState == 1)
            }
            if (hasFeature(MotorolaFeatures.CASE_RECORDING) && caseRecordingState != null) {
                device += Setting.Toggle("motorola_case_recording", caseRecordingState == 1)
            }
            if (hasFeature(MotorolaFeatures.LE_AUDIO) && leAudioState != null) {
                device += Setting.Toggle("motorola_le_audio", leAudioState == 1)
            }
            if (hasFeature(MotorolaFeatures.IN_EAR) && inEarState != null) {
                device += Setting.Toggle("motorola_in_ear_detection", inEarState == 1)
            }
            if (hasFeature(MotorolaFeatures.DANGER_DETECTION) && dangerState != null) {
                device += Setting.Toggle("motorola_sound_recognition", dangerState == 1)
            }
            if (hasFeature(MotorolaFeatures.MAX_VOLUME_PROTECTION) && maxVolumeState != null) {
                device += Setting.Toggle("motorola_max_volume_protection", maxVolumeState == 1)
            }
            if (hasFeature(MotorolaFeatures.BOOST_VOICE_STRONGLY) && boostVoiceState != null) {
                device += Setting.Toggle("motorola_boost_voice", boostVoiceState == 1)
            }
            if (supportsConversation() && conversationState != null) {
                device += Setting.Toggle("motorola_conversation_awareness", conversationState == 1)
                conversationOwn?.let { own ->
                    device += Setting.Level("motorola_conversation_timeout", own.coerceIn(MotorolaWire.CONVERSATION_OWN_TIMEOUT_MIN, MotorolaWire.CONVERSATION_OWN_TIMEOUT_MAX),
                        MotorolaWire.CONVERSATION_OWN_TIMEOUT_MIN, MotorolaWire.CONVERSATION_OWN_TIMEOUT_MAX)
                }
            }
            if (device.isNotEmpty()) out += SettingGroup("motorola_device", SettingTab.DEVICE, device)

            val gestures = ArrayList<Setting>()
            val head = ArrayList<Setting>()
            if (model != null) {
                val variant = model.gestureVariant
                for (type in model.gestureTypes) {
                    when (type) {
                        0, 1, 2, 3 -> {
                            val slot = when (variant) {
                                0 -> type
                                else -> type
                            }
                            if (variant == 0 && slot == 0) continue
                            val suffix = when {
                                variant == 0 -> when (slot) {
                                    1 -> "double_tap"
                                    2 -> "triple_tap"
                                    else -> "long_press"
                                }
                                else -> when (slot) {
                                    0 -> "single_press"
                                    1 -> "double_press"
                                    2 -> "triple_press"
                                    else -> "long_press"
                                }
                            }
                            for ((side, unit) in listOf("left" to 0, "right" to 1)) {
                                val key = "motorola_gesture_${side}_$suffix"
                                val options = slotOptions(slot, side)
                                val action = if (unit == 0) gestureLeft[slot] else gestureRight[slot]
                                val current = actionToken(action, slot, options)
                                // Moto AI needs a Motorola phone (the app offers it on no other): kept only where it is already set (issue #482: it broke a two-device connection).
                                gestures += Setting.Choice(key, current, if (current == "moto_ai") options else options - "moto_ai")
                            }
                        }
                        4, 5 -> {
                            val key = if (type == 4) "motorola_head_up_down" else "motorola_head_side_to_side"
                            val options = slotOptions(type, "left")
                            val action = if (primarySide == 0) gestureLeft[type] else gestureRight[type]
                            head += Setting.Choice(key, actionToken(action, type, options), options)
                        }
                        6 -> {
                            val options = slotOptions(6, "left")
                            val action = if (gestureLeft[6] >= 0) gestureLeft[6] else gestureRight[6]
                            gestures += Setting.Choice("motorola_gesture_both_long", actionToken(action, 6, options), options)
                        }
                    }
                }
                if (gestures.isNotEmpty()) {
                    gestures += Setting.Action("motorola_gesture_tutorial", active = demoState == 1)
                    out += SettingGroup("motorola_gestures", SettingTab.CONTROLS, gestures)
                }
                if (head.isNotEmpty()) {
                    if (model.gestureTypes.contains(4) || model.gestureTypes.contains(5)) {
                        head += Setting.Action("motorola_gesture_reset")
                    }
                    out += SettingGroup("motorola_head_gestures", SettingTab.CONTROLS, head)
                }
            }

            if (hasFeature(MotorolaFeatures.RING_BUDS)) {
                val find = listOf(
                    Setting.Action("motorola_find_left", active = findLeft),
                    Setting.Action("motorola_find_right", active = findRight),
                )
                out += SettingGroup("motorola_find", SettingTab.DEVICE, find)
            }
            return out
        }

    private fun slotOptions(slot: Int, side: String): List<String> = when (slot) {
        4, 5 -> listOf("off", "accept_call", "decline_call")
        6 -> buildList {
            if (hasFeature(MotorolaFeatures.AUDIO_SHARING)) add("audio_share")
            if (hasFeature(MotorolaFeatures.LIVE_TRANSLATION)) add("live_translation")
            add("off")
        }
        3 -> if (model?.deviceType == 1) buildList {
            add("voice_assistant")
            if (hasFeature(MotorolaFeatures.MOTO_AI_TRIGGER)) add("moto_ai")
            add("off")
        } else if (side == "left") buildList {
            add("voice_assistant")
            if (hasFeature(MotorolaFeatures.MOTO_AI_TRIGGER)) add("moto_ai")
            add("off")
        } else listOf("noise_anc_toggle", "noise_transparency_toggle", "noise_anc_transparency", "noise_all", "off")
        else -> buildList {
            addAll(listOf("play_pause", "next", "previous", "volume_up", "volume_down", "off"))
            if (slot == 1 && model?.noneSupported == true) add("none")
        }
    }

    private fun actionToken(action: Int, slot: Int, options: List<String>): String? {
        if (action == -1) return null
        val headSlot = slot == 4 || slot == 5
        val token = when (action) {
            0 -> "off"
            1 -> "play_pause"
            2 -> "previous"
            3 -> "next"
            4 -> "voice_assistant"
            5 -> if (headSlot) "accept_call" else "none"
            6 -> if (headSlot) "decline_call" else "none"
            7 -> "noise_anc_toggle"
            8 -> "noise_transparency_toggle"
            9 -> "noise_anc_transparency"
            10 -> "noise_all"
            11 -> "volume_up"
            12 -> "volume_down"
            13, 14, 16 -> "off"
            15 -> "moto_ai"
            17 -> "audio_share"
            18 -> "live_translation"
            else -> null
        }
        if (token != null && token in options) return token
        return if (action == 0) "off" else null
    }

    // ---- changing settings ----

    override fun change(change: SettingChange): List<ByteArray>? {
        return when (change) {
            is SettingChange.Choice -> changeChoice(change.key, change.option)
            is SettingChange.Toggle -> changeToggle(change.key, change.on)
            is SettingChange.Level -> changeLevel(change.key, change.value)
            is SettingChange.Press -> press(change.key)
            is SettingChange.Remove, is SettingChange.Preset -> null
        }
    }

    private fun changeChoice(key: String, option: String): List<ByteArray>? {
        if (key == "motorola_noise_mode") {
            if (!hasFeature(MotorolaFeatures.ACTIVE_NOISE_CANCELLATION)) return null
            val pair = MotorolaTables.ANC_PAIRS[option] ?: return null
            noiseMode = option
            markChanged()
            return listOf(builder.frame(MotorolaCommands.SET_CURRENT_ANC_MODE, byteArrayOf(pair[0].toByte(), pair[1].toByte())))
        }
        if (key == "motorola_spatial_audio") {
            if (!hasFeature(MotorolaFeatures.SPATIAL_AUDIO)) return null
            if (option == "head_tracking" && !hasFeature(MotorolaFeatures.HEAD_TRACKING)) return null
            val pair = MotorolaTables.SPATIAL_PAIRS[option] ?: return null
            spatialState = option
            markChanged()
            return listOf(builder.frame(MotorolaCommands.SET_SPATIAL_AUDIO_STATE, byteArrayOf(pair[0].toByte(), pair[1].toByte())))
        }
        if (key == "motorola_device_name") {
            val text = option.trim()
            if (text.isEmpty() || text.length > 63) return null
            val bytes = text.encodeToByteArray()
            if (bytes.size > 63 || bytes.any { it == 0.toByte() }) return null
            deviceName = text
            markChanged()
            return listOf(builder.frame(MotorolaCommands.SET_DEVICE_NAME, bytes))
        }
        if (model == null) return null
        val gesture = parseGestureKey(key) ?: return null
        val action = when (option) {
            "accept_call" -> 5
            else -> MotorolaTables.GESTURE_ACTIONS[option] ?: return null
        }
        val options = slotOptions(gesture.slot, gesture.side)
        if (option !in options) return null
        val frames = ArrayList<ByteArray>()
        when {
            gesture.slot == 6 -> {
                frames += builder.frame(MotorolaCommands.SET_TOGGLE_CONFIG, byteArrayOf(0, gesture.slot.toByte(), action.toByte()))
                frames += builder.frame(MotorolaCommands.SET_TOGGLE_CONFIG, byteArrayOf(1, gesture.slot.toByte(), action.toByte()))
                gestureLeft[6] = action; gestureRight[6] = action
            }
            gesture.slot == 4 || gesture.slot == 5 -> {
                val unit = primarySide
                frames += builder.frame(MotorolaCommands.SET_TOGGLE_CONFIG, byteArrayOf(unit.toByte(), gesture.slot.toByte(), action.toByte()))
                if (unit == 0) gestureLeft[gesture.slot] = action else gestureRight[gesture.slot] = action
            }
            else -> {
                val unit = if (gesture.side == "left") 0 else 1
                frames += builder.frame(MotorolaCommands.SET_TOGGLE_CONFIG, byteArrayOf(unit.toByte(), gesture.slot.toByte(), action.toByte()))
                if (unit == 0) gestureLeft[gesture.slot] = action else gestureRight[gesture.slot] = action
            }
        }
        markChanged()
        return frames
    }

    private data class GestureKey(val slot: Int, val side: String)

    private fun parseGestureKey(key: String): GestureKey? {
        if (key == "motorola_gesture_both_long") return GestureKey(6, "both")
        if (key == "motorola_head_up_down") return GestureKey(4, "head")
        if (key == "motorola_head_side_to_side") return GestureKey(5, "head")
        val match = Regex("^motorola_gesture_(left|right)_(.+)$").matchEntire(key) ?: return null
        val side = match.groupValues[1]
        val slot = when (match.groupValues[2]) {
            "single_tap", "single_press" -> 0
            "double_tap", "double_press" -> 1
            "triple_tap", "triple_press" -> 2
            "long_press" -> 3
            else -> return null
        }
        return GestureKey(slot, side)
    }

    private fun changeToggle(key: String, on: Boolean): List<ByteArray>? {
        val value = if (on) 1 else 0
        return when (key) {
            "motorola_hi_res" -> {
                if (!hasFeature(MotorolaFeatures.HI_RES)) return null
                val frames = ArrayList<ByteArray>()
                if (on && lowLatencyState == 1) {
                    frames += builder.frame(MotorolaCommands.SET_GAME_MODE, byteArrayOf(0))
                    lowLatencyState = 0
                }
                frames += builder.frame(MotorolaCommands.SET_HI_RES_MODE, byteArrayOf(value.toByte()))
                hiResState = value
                markChanged()
                frames
            }
            "motorola_low_latency" -> {
                if (!hasFeature(MotorolaFeatures.GAME_MODE)) return null
                val frames = ArrayList<ByteArray>()
                if (on && hiResState == 1) {
                    frames += builder.frame(MotorolaCommands.SET_HI_RES_MODE, byteArrayOf(0))
                    hiResState = 0
                }
                frames += builder.frame(MotorolaCommands.SET_GAME_MODE, byteArrayOf(value.toByte()))
                lowLatencyState = value
                markChanged()
                frames
            }
            "motorola_volume_boost" -> {
                if (!hasFeature(MotorolaFeatures.VOLUME_BOOST)) return null
                volumeBoostState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_VOLUME_BOOST_STATE, byteArrayOf(value.toByte())))
            }
            "motorola_auto_volume" -> {
                if (!hasFeature(MotorolaFeatures.AUTO_VOLUME)) return null
                autoVolumeState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_AUTO_VOLUME_STATE, byteArrayOf(value.toByte())))
            }
            "motorola_bass_enhancement" -> {
                if (!hasFeature(MotorolaFeatures.BASS_ENHANCEMENT)) return null
                bassState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_BASS_ENHANCEMENT_STATE, byteArrayOf(value.toByte())))
            }
            "motorola_leakage_compensation" -> {
                if (!hasFeature(MotorolaFeatures.LEAKAGE_COMPENSATION)) return null
                leakageState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_LEAKAGE_COMPENSATION_STATE, byteArrayOf(value.toByte())))
            }
            "motorola_dual_connection" -> {
                if (!hasFeature(MotorolaFeatures.DUAL_CONNECTION)) return null
                val frames = ArrayList<ByteArray>()
                if (on) {
                    if (caseRecordingState == 1) {
                        frames += builder.frame(MotorolaCommands.SET_CASE_RECORDING_STATE, byteArrayOf(0))
                        caseRecordingState = 0
                    }
                    if (leAudioState == 1) {
                        frames += builder.frame(MotorolaCommands.SET_LE_AUDIO_STATE, byteArrayOf(0))
                        leAudioState = 0
                    }
                }
                frames += builder.frame(MotorolaCommands.SET_DUAL_CONNECTION_STATE, byteArrayOf((dualSupport ?: 1).toByte(), value.toByte()))
                dualState = value
                markChanged()
                frames
            }
            "motorola_case_recording" -> {
                if (!hasFeature(MotorolaFeatures.CASE_RECORDING)) return null
                val frames = ArrayList<ByteArray>()
                if (on && dualState == 1) {
                    frames += builder.frame(MotorolaCommands.SET_DUAL_CONNECTION_STATE, byteArrayOf((dualSupport ?: 1).toByte(), 0))
                    dualState = 0
                }
                frames += builder.frame(MotorolaCommands.SET_CASE_RECORDING_STATE, byteArrayOf(value.toByte()))
                caseRecordingState = value
                markChanged()
                frames
            }
            "motorola_le_audio" -> {
                if (!hasFeature(MotorolaFeatures.LE_AUDIO)) return null
                val frames = ArrayList<ByteArray>()
                if (on && dualState == 1) {
                    frames += builder.frame(MotorolaCommands.SET_DUAL_CONNECTION_STATE, byteArrayOf((dualSupport ?: 1).toByte(), 0))
                    dualState = 0
                }
                frames += builder.frame(MotorolaCommands.SET_LE_AUDIO_STATE, byteArrayOf(value.toByte()))
                leAudioState = value
                markChanged()
                frames
            }
            "motorola_in_ear_detection" -> {
                if (!hasFeature(MotorolaFeatures.IN_EAR)) return null
                inEarState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_IN_EAR_DETECTION_STATE, byteArrayOf(value.toByte())))
            }
            "motorola_sound_recognition" -> {
                if (!hasFeature(MotorolaFeatures.DANGER_DETECTION)) return null
                dangerState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_DANGER_DETECTION_STATE, byteArrayOf(value.toByte())))
            }
            "motorola_max_volume_protection" -> {
                if (!hasFeature(MotorolaFeatures.MAX_VOLUME_PROTECTION)) return null
                maxVolumeState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_MAX_VOLUME_PROTECTION_STATE, byteArrayOf(value.toByte())))
            }
            "motorola_boost_voice" -> {
                if (!hasFeature(MotorolaFeatures.BOOST_VOICE_STRONGLY)) return null
                boostVoiceState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_BOOST_VOICE_STRONGLY_STATE, byteArrayOf(value.toByte())))
            }
            "motorola_conversation_awareness" -> {
                if (!supportsConversation()) return null
                conversationState = value
                markChanged()
                listOf(builder.frame(MotorolaCommands.SET_CONVERSATION_AWARENESS_STATE, conversationPayload(value)))
            }
            else -> null
        }
    }

    private fun changeLevel(key: String, value: Int): List<ByteArray>? {
        if (key != "motorola_conversation_timeout" || !supportsConversation()) return null
        if (value < MotorolaWire.CONVERSATION_OWN_TIMEOUT_MIN || value > MotorolaWire.CONVERSATION_OWN_TIMEOUT_MAX) return null
        conversationOwn = value
        markChanged()
        val state = conversationState ?: 0
        return listOf(builder.frame(MotorolaCommands.SET_CONVERSATION_AWARENESS_STATE, conversationPayload(state)))
    }

    private fun conversationPayload(state: Int): ByteArray {
        val own = conversationOwn ?: 0
        val other = conversationOther ?: 0
        return when {
            own <= 0 -> byteArrayOf(state.toByte())
            other <= 0 -> byteArrayOf(state.toByte(), own.toByte())
            else -> byteArrayOf(state.toByte(), own.toByte(), other.toByte())
        }
    }

    private fun press(key: String): List<ByteArray>? = when (key) {
        "motorola_adaptive_hearing" -> {
            if (!hasFeature(MotorolaFeatures.ADAPTIVE_HEARING)) return null
            val next = if (adaptState == 1) 0 else 1
            adaptState = next
            markChanged()
            listOf(builder.frame(MotorolaCommands.SET_ADAPTATION_STATUS, byteArrayOf(next.toByte())))
        }
        "motorola_eq_reset" -> resetEqualizer()
        "motorola_gesture_tutorial" -> {
            if (model == null) return null
            val next = if (demoState == 1) 0 else 1
            demoState = next
            markChanged()
            listOf(builder.frame(MotorolaCommands.SET_DEMO_STATE, byteArrayOf(next.toByte())))
        }
        "motorola_gesture_reset" -> {
            if (model == null || (!model.gestureTypes.contains(4) && !model.gestureTypes.contains(5))) return null
            val payload = byteArrayOf(253.toByte(), 4, 253.toByte())
            listOf(
                builder.frame(MotorolaCommands.SET_TOGGLE_CONFIG, payload),
                builder.frame(MotorolaCommands.SET_TOGGLE_CONFIG, payload),
            )
        }
        "motorola_find_left" -> {
            if (!hasFeature(MotorolaFeatures.RING_BUDS)) return null
            val next = !findLeft
            findLeft = next
            markChanged()
            listOf(builder.frame(MotorolaCommands.FIND_MY_DEVICE, byteArrayOf((if (next) 1 else 0).toByte(), (if (findRight) 1 else 0).toByte())))
        }
        "motorola_find_right" -> {
            if (!hasFeature(MotorolaFeatures.RING_BUDS)) return null
            val next = !findRight
            findRight = next
            markChanged()
            listOf(builder.frame(MotorolaCommands.FIND_MY_DEVICE, byteArrayOf((if (findLeft) 1 else 0).toByte(), (if (next) 1 else 0).toByte())))
        }
        else -> null
    }

    override fun set(command: Command, value: Int): List<ByteArray>? = when (command) {
        Command.ANC_MODE -> when (value) {
            0 -> changeChoice("motorola_noise_mode", "off")
            1 -> changeChoice("motorola_noise_mode", "anc")
            2 -> changeChoice("motorola_noise_mode", "transparency")
            3 -> changeChoice("motorola_noise_mode", "adaptive")
            else -> null
        }
        Command.GAME_MODE -> changeToggle("motorola_low_latency", value == 1)
        Command.MULTIPOINT -> changeToggle("motorola_dual_connection", value == 1)
        Command.LE_AUDIO -> changeToggle("motorola_le_audio", value == 1)
        Command.IN_EAR_DETECTION -> changeToggle("motorola_in_ear_detection", value == 1)
        Command.SPATIAL_AUDIO -> changeChoice("motorola_spatial_audio", if (value == 0) "off" else "on")
        else -> null
    }

    // ---- fit test ----

    override val fitTest: FitTest? get() = if (hasFeature(MotorolaFeatures.FIT_TEST)) this else null

    override fun startFitTest(): List<ByteArray>? {
        if (!hasFeature(MotorolaFeatures.FIT_TEST)) return null
        current = current.copy(fit = null)
        markChanged()
        return listOf(builder.frame(MotorolaCommands.SET_FIT_STATE, byteArrayOf(1)))
    }

    // ---- BandEq ----

    private val fiveBand: Boolean
        get() {
            eqBandCount?.let { if (it == 5) return true; if (it == 10) return false }
            if (model?.fiveBand == true) return true
            val hw = hardwareModel
            if (hw != null && (hw.equals("XT2645-1", ignoreCase = true) || hw.contains("violin", ignoreCase = true))) return true
            return model?.internalName?.equals("violin", ignoreCase = true) == true ||
                !deviceName.isNullOrEmpty() && deviceName!!.contains("violin", ignoreCase = true)
        }

    private fun bandsHz(): List<Int> = if (fiveBand) MotorolaTables.EQ_5_BAND_HZ else MotorolaTables.EQ_10_BAND_HZ

    override val eqBandsHz: List<Int> get() = bandsHz()
    override val eqRangeDb: Int get() = if (fiveBand) 10 else 3
    override val eqGainStepDb: Double get() = 1.0
    override val eqTuning: EqTuning? get() = EqTuning()
    override val eqWritesBands: Boolean get() = true
    override val eqBaseBands: List<EqBand> get() = bandsHz().map { EqBand(it, MotorolaWire.EQ_DEFAULT_Q, 0.0) }
    override val eqPresetNames: List<String> get() = presetNames.entries.sortedBy { it.key }.map { it.value }
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = true
    override val eqReportsCustom: Boolean get() = true
    override val eqReportsState: Boolean get() = true

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val id = presetNames.entries.associate { it.value to it.key }[name] ?: return null
        eqSelectedSet = id
        eqReportValue = BandEqReport(name, null)
        markChanged()
        return listOf(builder.frame(MotorolaCommands.SET_EQ_SET, byteArrayOf(id.toByte())))
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqCustomFramesDb(gains.map { it.toDouble() }, 0)

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? =
        eqTunedFrames(gains, eqBaseBands.map { EqBandTune(it.hz, it.q) }, preampDb)

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? {
        val n = tune.size
        if (gains.size != n || n != 5 && n != 10) return null
        val range = if (n == 5) 10.0 else 3.0
        val clamped = gains.map { it.coerceIn(-range, range) }
        val payload = ByteArray(13 + 16 * n)
        payload[0] = MotorolaWire.EQ_DEFAULT_SET.toByte()
        MotorolaCodec.writeF32le(payload, 1, MotorolaWire.EQ_DEFAULT_LEFT_GAIN.toFloat())
        MotorolaCodec.writeF32le(payload, 5, MotorolaWire.EQ_DEFAULT_RIGHT_GAIN.toFloat())
        MotorolaCodec.writeI32le(payload, 9, n)
        for (i in 0 until n) {
            val at = 13 + 16 * i
            MotorolaCodec.writeI32le(payload, at, MotorolaWire.EQ_DEFAULT_TYPE)
            MotorolaCodec.writeF32le(payload, at + 4, clamped[i].toFloat())
            MotorolaCodec.writeF32le(payload, at + 8, tune[i].hz.toFloat())
            MotorolaCodec.writeF32le(payload, at + 12, tune[i].q.toFloat())
        }
        eqSelectedSet = MotorolaWire.EQ_DEFAULT_SET
        eqUserBands = tune
        eqUserGains = clamped
        eqBandCount = n
        eqReportValue = BandEqReport(
            preset = null,
            gains = clamped.map { it.roundToInt() },
            gainsDb = clamped,
            tune = tune,
        )
        markChanged()
        return listOf(builder.frame(MotorolaCommands.SET_USER_SET_CONFIG, payload))
    }

    private fun resetEqualizer(): List<ByteArray>? {
        val hz = bandsHz()
        val n = hz.size
        val payload = ByteArray(13 + 16 * n)
        payload[0] = MotorolaWire.EQ_DEFAULT_SET.toByte()
        MotorolaCodec.writeF32le(payload, 1, MotorolaWire.EQ_DEFAULT_LEFT_GAIN.toFloat())
        MotorolaCodec.writeF32le(payload, 5, MotorolaWire.EQ_DEFAULT_RIGHT_GAIN.toFloat())
        MotorolaCodec.writeI32le(payload, 9, n)
        for (i in 0 until n) {
            val at = 13 + 16 * i
            MotorolaCodec.writeI32le(payload, at, MotorolaWire.EQ_DEFAULT_TYPE)
            MotorolaCodec.writeF32le(payload, at + 4, 0f)
            MotorolaCodec.writeF32le(payload, at + 8, hz[i].toFloat())
            MotorolaCodec.writeF32le(payload, at + 12, MotorolaWire.EQ_DEFAULT_Q.toFloat())
        }
        val frames = listOf(
            builder.frame(MotorolaCommands.SET_EQ_SET, byteArrayOf(MotorolaWire.EQ_PRESET_BALANCED.toByte())),
            builder.frame(MotorolaCommands.SET_USER_SET_CONFIG, payload),
        )
        eqSelectedSet = MotorolaWire.EQ_PRESET_BALANCED
        eqUserBands = hz.map { EqBandTune(it, MotorolaWire.EQ_DEFAULT_Q) }
        eqUserGains = List(n) { 0.0 }
        eqReportValue = BandEqReport(presetNames[MotorolaWire.EQ_PRESET_BALANCED], null)
        markChanged()
        return frames
    }

    // ---- allowed list ----

    override fun allowed(message: ByteArray): Boolean {
        val f = MotorolaCodec.parse(message) ?: return false
        if (f.type != MotorolaWire.TYPE_COMMAND_ACK || f.result != 0) return false
        val p = f.payload
        if (f.opcode == MotorolaCommands.LIST_SUPPORT_INFO_AND_CONFIGS) {
            return p.contentEquals(byteArrayOf(0xFC.toByte(), 0xFF.toByte(), 0x05, 0x00))
        }
        if (f.opcode == MotorolaCommands.GET_USER_SET_CONFIG) {
            return p.contentEquals(byteArrayOf(MotorolaWire.EQ_DEFAULT_SET.toByte()))
        }
        return when (f.opcode) {
            in READ_WAIT -> p.isEmpty()
            MotorolaCommands.SET_DEVICE_NAME -> p.isNotEmpty() && p.size <= 63 && p.none { it == 0.toByte() }
            MotorolaCommands.SET_CURRENT_ANC_MODE -> p.size == 2 && MotorolaTables.ANC_PAIRS.values.any { it[0] == u8(p[0]) && it[1] == u8(p[1]) }
            MotorolaCommands.SET_ADAPTATION_STATUS,
            MotorolaCommands.SET_DANGER_DETECTION_STATE,
            MotorolaCommands.SET_MAX_VOLUME_PROTECTION_STATE,
            MotorolaCommands.SET_BOOST_VOICE_STRONGLY_STATE,
            MotorolaCommands.SET_HI_RES_MODE,
            MotorolaCommands.SET_GAME_MODE,
            MotorolaCommands.SET_VOLUME_BOOST_STATE,
            MotorolaCommands.SET_AUTO_VOLUME_STATE,
            MotorolaCommands.SET_CASE_RECORDING_STATE,
            MotorolaCommands.SET_BASS_ENHANCEMENT_STATE,
            MotorolaCommands.SET_LEAKAGE_COMPENSATION_STATE,
            MotorolaCommands.SET_FIT_STATE,
            MotorolaCommands.SET_IN_EAR_DETECTION_STATE,
            MotorolaCommands.SET_DEMO_STATE,
            MotorolaCommands.SET_LE_AUDIO_STATE -> p.size == 1 && u8(p[0]) in 0..1
            MotorolaCommands.SET_TOGGLE_CONFIG -> {
                if (p.size != 3) return false
                val unit = u8(p[0]); val index = u8(p[1]); val action = u8(p[2])
                if (unit == MotorolaWire.GESTURE_RESET_UNIT) {
                    index == MotorolaWire.GESTURE_RESET_SLOT && action == MotorolaWire.GESTURE_RESET_UNIT
                } else {
                    unit in 0..1 && index in 0..6 && action in MotorolaTables.GESTURE_ACTIONS.values
                }
            }
            MotorolaCommands.SET_CONVERSATION_AWARENESS_STATE -> p.size in 1..3 && u8(p[0]) in 0..1
            MotorolaCommands.SET_EQ_SET -> p.size == 1 && (u8(p[0]) in MotorolaTables.EQ_PRESET_IDS.values || u8(p[0]) == MotorolaWire.EQ_DEFAULT_SET)
            MotorolaCommands.SET_USER_SET_CONFIG -> validUserEq(p)
            MotorolaCommands.SET_SPATIAL_AUDIO_STATE -> p.size == 2 && MotorolaTables.SPATIAL_PAIRS.values.any { it[0] == u8(p[0]) && it[1] == u8(p[1]) }
            MotorolaCommands.FIND_MY_DEVICE -> p.size == 2 && u8(p[0]) in 0..1 && u8(p[1]) in 0..1
            MotorolaCommands.SET_DUAL_CONNECTION_STATE -> p.size == 2 && u8(p[0]) in 0..1 && u8(p[1]) in 0..1
            else -> false
        }
    }

    private fun validUserEq(p: ByteArray): Boolean {
        if (p.size < 13 || u8(p[0]) != MotorolaWire.EQ_DEFAULT_SET) return false
        val count = MotorolaCodec.i32le(p, 9)
        if (count != 5 && count != 10) return false
        if (p.size != 13 + 16 * count) return false
        val left = MotorolaCodec.f32le(p, 1); val right = MotorolaCodec.f32le(p, 5)
        if (!left.isFinite() || !right.isFinite()) return false
        for (i in 0 until count) {
            val at = 13 + 16 * i
            if (MotorolaCodec.i32le(p, at) != MotorolaWire.EQ_DEFAULT_TYPE) return false
            val gain = MotorolaCodec.f32le(p, at + 4); val freq = MotorolaCodec.f32le(p, at + 8); val q = MotorolaCodec.f32le(p, at + 12)
            if (!gain.isFinite() || !freq.isFinite() || !q.isFinite()) return false
            if (freq <= 0f || q <= 0f) return false
        }
        return true
    }

    override fun describe(message: ByteArray): String? {
        val f = MotorolaCodec.parse(message) ?: return null
        return "motorola opcode ${f.opcode} payload ${f.payload.hexLine()}"
    }

    private companion object {
        const val REPORT_BYTES = 16
        val READ_WAIT: Set<Int> = setOf(
            MotorolaCommands.GET_PROFILE_VERSION,
            MotorolaCommands.GET_SUPPORT_FEATURES,
            MotorolaCommands.GET_SUPPORT_CONFIGURATIONS,
            MotorolaCommands.GET_DEVICE_NAME,
            MotorolaCommands.GET_HARDWARE_INFO,
            MotorolaCommands.GET_BATTERY_LEVEL,
            MotorolaCommands.GET_PRIMARY_EARBUD,
            MotorolaCommands.GET_EARBUDS_COLOR,
            MotorolaCommands.LIST_SUPPORT_INFO_AND_CONFIGS,
            MotorolaCommands.GET_CHANNEL_ID,
            MotorolaCommands.GET_TOGGLE_CONFIGS,
            MotorolaCommands.GET_DEMO_STATE,
            MotorolaCommands.GET_CURRENT_ANC_MODE,
            MotorolaCommands.GET_ADAPTATION_STATUS,
            MotorolaCommands.GET_DANGER_DETECTION_STATE,
            MotorolaCommands.GET_MAX_VOLUME_PROTECTION_STATE,
            MotorolaCommands.GET_BOOST_VOICE_STRONGLY_STATE,
            MotorolaCommands.GET_CONVERSATION_AWARENESS_STATE,
            MotorolaCommands.GET_EQ_STATE,
            MotorolaCommands.GET_AVAILABLE_EQ_SETS,
            MotorolaCommands.GET_EQ_SET,
            MotorolaCommands.GET_USER_EQ_NUM_OF_BANDS,
            MotorolaCommands.GET_USER_SET_CONFIG,
            MotorolaCommands.GET_SPATIAL_AUDIO_STATE,
            MotorolaCommands.GET_HI_RES_MODE,
            MotorolaCommands.GET_GAME_MODE,
            MotorolaCommands.GET_VOLUME_BOOST_STATE,
            MotorolaCommands.GET_AUTO_VOLUME_STATE,
            MotorolaCommands.GET_CASE_RECORDING_STATE,
            MotorolaCommands.GET_BASS_ENHANCEMENT_STATE,
            MotorolaCommands.GET_LEAKAGE_COMPENSATION_STATE,
            MotorolaCommands.GET_IN_EAR_DETECTION_STATE,
            MotorolaCommands.GET_DUAL_CONNECTION_STATE,
            MotorolaCommands.GET_LE_AUDIO_STATE,
        )
    }
}
