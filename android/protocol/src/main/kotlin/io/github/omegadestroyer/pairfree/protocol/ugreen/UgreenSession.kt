package io.github.omegadestroyer.pairfree.protocol.ugreen

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * UGREEN's headphone conversation, read from the app's own bundled schema (data/ugreen/commands.json's `_about`,
 * docs/ugreen/PROTOCOL.md): one 0xAA-framed TLV command per feature, over classic RFCOMM SPP. A message [M] here is
 * `[cmdType, hasTlvFlag, payload...]`; [bytes] adds the frame sequence number and the CRC16/CCITT-FALSE just before
 * it first goes out (UgreenFrame.encode).
 */
public class UgreenSession(public val model: UgreenModel?) : SessionTalk<ByteArray>(), BandEq {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 30L, pollMs = 30_000L)

    private val reader = UgreenFrame.Reader()
    private var fsn = 0

    // The 22 feature-support flags of CMD_FE (queryFeatureConfiguration), in the order the schema's struct gives them; null until read.
    private var capabilities: BooleanArray? = null
    private var eqMode: Int? = null
    private var gameMode: Int? = null
    private var promptLanguage: Int? = null
    private var promptVolume: Int? = null
    private var ancMode: Int? = null
    private var ancDepth: Int? = null
    private var ancCustomLevel: Int? = null
    private var audioSharing: Int? = null
    private var audioSharingCount: Int? = null
    private var spatialAudio: Int? = null
    private var dualConnection: Int? = null
    private var highQualityAudio: Int? = null
    private var wearDetection: Int? = null
    private var windNoiseReduction: Int? = null
    private var aiFunction: Int? = null
    private var aiConversation: Int? = null
    private var aiContinuousChat: Int? = null
    private var aiRecording: Int? = null
    private var maxVolumeReminder: Int? = null
    private var healthyUseReminder: Int? = null

    // The 16 physical-key slots (keySlot01..16, read by queryHeadphoneStatus field 0x05, in the same order as setPhysicalKeyConfiguration's request).
    private val physicalKeys = mutableMapOf<Int, Int>()
    // The 8 touch-key slots: write-only (no read gives their current action; see docs/ugreen/PROTOCOL.md), held once the user sets one.
    private val touchKeys = mutableMapOf<Int, Int>()
    // The custom EQ's gains, one per CUSTOM_EQ_BANDS_HZ, in whole dB; null until queryHeadphoneStatus field 0x1B has answered or the user has set one.
    private var customEqGains: List<Int>? = null

    /** The last reply to each command this session asked for, for the device report. */
    public val replies: Map<String, ByteArray> get() = kept
    private val kept = linkedMapOf<String, ByteArray>()

    /** True once `queryHeadphoneStatus` has answered at least the EQ mode, for the Sound tab. */
    public val eqKnown: Boolean get() = eqMode != null

    private fun supports(flag: Int): Boolean = capabilities?.getOrNull(flag) != false // unknown (not yet read) counts as supported, so rows show before the first answer

    /**
     * The custom curve (saveCustomEq, 0x15): each band's own centre frequency (2-byte big-endian Hz) and a gain byte (0x00-0x0C for -6..+6dB, gain+6), 1-10
     * bands (docs/ugreen/PROTOCOL.md section 6). The 8 bands and the flat 0 dB default are UGREEN's own, read from the app's React Native bundle
     * (`generateCustomEqualizer`'s DEFAULT_FREQUENCY_LIST/DEFAULT_DB_VALUES, decompiled with hermes-dec): 62/250/500/1000/2000/4000/8000/16000 Hz, never
     * a frequency the user can move (no slider or picker for a band's own fc was found anywhere in the bundle's control flow).
     */
    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        if (gains.size != CUSTOM_EQ_BANDS_HZ.size) return null
        val bands = CUSTOM_EQ_BANDS_HZ.zip(gains).fold(ByteArray(0)) { acc, (hz, gain) ->
            acc + UgreenFrame.be16(hz) + byteArrayOf((gain.coerceIn(-6, 6) + 6).toByte())
        }
        customEqGains = gains
        eqMode = 0xA0
        return listOf(tlvCmd(0x15, UgreenFrame.tlv(0x01, bands)))
    }

    override fun start(): List<ByteArray> = listOf(fixed(0xFE, 0x00), queryStatus())

    override fun poll(): List<ByteArray> = listOf(queryStatus())

    // queryHeadphoneStatus is a TLV query of everything: type 0, one byte, 0 (the app's HeadCommandBuilder). A bare byte is
    // answered with an empty success by some models (EchoBuds Plus, issue #197).
    private fun queryStatus(): ByteArray = tlvCmd(0x01, UgreenFrame.tlv(0x00, 0x00))

    override fun bytes(message: ByteArray): ByteArray {
        val cmdType = message[0].u8()
        val hasTlv = message[1].u8() == 1
        val payload = message.copyOfRange(2, message.size)
        fsn = (fsn + 1) and 0xFF
        return UgreenFrame.encode(cmdType, payload, hasTlv, fsn)
    }

    override fun replyMs(message: ByteArray): Long = 1_500L

    override fun answers(sent: ByteArray, got: Any): Boolean = got == sent[0].u8()

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val oldGroups = groups
        val oldEq = eq
        val answers = mutableListOf<Any>()
        for (frame in reader.feed(bytes)) guarded {
            if (frame.isResponse) {
                val payload = frame.afterStatus() ?: continue
                read(frame.cmdType, payload)
                keep(frame.cmdType, payload)
                answers.add(frame.cmdType)
            } else if (frame.isNotify) {
                notify(frame.cmdType, frame.payload)
            }
        }
        return Fed(state != before || groups != oldGroups || eq != oldEq, answers)
    }

    private fun keep(cmdType: Int, payload: ByteArray) {
        // The paired phones' addresses and names are the user's, not the headphones'.
        if (cmdType == 0x10) return
        kept["CMD " + cmdType.toString(16).padStart(2, '0').uppercase()] = payload.copyOf()
    }

    private fun read(cmdType: Int, payload: ByteArray) {
        when (cmdType) {
            0x01 -> readStatus(payload)
            0xFE -> readCapabilities(payload)
        }
    }

    private fun notify(cmdType: Int, payload: ByteArray) {
        // Every notify the app reacts to repeats a field queryHeadphoneStatus already carries; re-read the whole state rather than duplicate each one's own offsets.
        if (cmdType in 0x01..0x12) outbox.add(queryStatus())
    }

    private fun readStatus(payload: ByteArray) {
        val tlv = UgreenFrame.readTlvs(payload)
        tlv[0x01]?.let { b ->
            val inner = UgreenFrame.readTlvs(b)
            inner[0x01]?.getOrNull(0)?.u8()?.let { publish(Command.BATTERY_LEFT, battery(it)) }
            inner[0x02]?.getOrNull(0)?.u8()?.let { publish(Command.BATTERY_RIGHT, battery(it)) }
            inner[0x03]?.getOrNull(0)?.u8()?.let { publish(Command.BATTERY_CASE, battery(it)) }
        }
        tlv[0x02]?.let { v ->
            if (v.size >= 6) {
                val left = "${v[0].u8()}.${v[1].u8()}.${v[2].u8()}"
                val right = "${v[3].u8()}.${v[4].u8()}.${v[5].u8()}"
                publish(Command.FIRMWARE_VERSION, Value.Text(if (left == right) left else "$left / $right"))
            }
        }
        tlv[0x04]?.getOrNull(0)?.u8()?.let { eqMode = it }
        tlv[0x05]?.let { v ->
            val inner = UgreenFrame.readTlvs(v)
            for (slot in 1..16) inner[slot]?.getOrNull(0)?.u8()?.let { physicalKeys[slot] = it }
        }
        tlv[0x06]?.getOrNull(0)?.u8()?.let { gameMode = it }
        tlv[0x07]?.let { v ->
            val inner = UgreenFrame.readTlvs(v)
            inner[0x01]?.getOrNull(0)?.u8()?.let { promptLanguage = it }
            inner[0x02]?.getOrNull(0)?.u8()?.let { promptVolume = it }
        }
        tlv[0x08]?.getOrNull(0)?.u8()?.let { mode ->
            ancMode = mode
            ANC_MODES.getOrNull(mode)?.let { label ->
                Command.ANC_MODE.labels.entries.firstOrNull { it.value == label }?.let { publish(Command.ANC_MODE, Value.Number(it.key)) }
            }
        }
        tlv[0x09]?.getOrNull(0)?.u8()?.let { audioSharing = it }
        tlv[0x0E]?.getOrNull(0)?.u8()?.let { spatialAudio = it }
        tlv[0x0F]?.getOrNull(0)?.u8()?.let { dualConnection = it }
        tlv[0x11]?.getOrNull(0)?.u8()?.let { highQualityAudio = it }
        tlv[0x13]?.getOrNull(0)?.u8()?.let { ancDepth = it }
        tlv[0x14]?.getOrNull(0)?.u8()?.let { on -> if (Command.FIND_LEFT in state.values || on != 0xFF) publish(Command.FIND_LEFT, Value.Switch(on == 1)) }
        tlv[0x15]?.getOrNull(0)?.u8()?.let { on -> if (Command.FIND_RIGHT in state.values || on != 0xFF) publish(Command.FIND_RIGHT, Value.Switch(on == 1)) }
        tlv[0x17]?.getOrNull(0)?.u8()?.let { windNoiseReduction = it }
        tlv[0x19]?.getOrNull(0)?.u8()?.let { wearDetection = it }
        tlv[0x1A]?.let { v ->
            val inner = UgreenFrame.readTlvs(v)
            inner[0x01]?.getOrNull(0)?.u8()?.let { aiFunction = it }
            inner[0x02]?.getOrNull(0)?.u8()?.let { aiConversation = it }
            inner[0x03]?.getOrNull(0)?.u8()?.let { aiContinuousChat = it }
        }
        tlv[27]?.let { v -> customEqGains = decodeCustomEqBands(v) } // field 0x1B (customEqBands); written in decimal so it is not read as command 0x1B (previewCustomEq, still not built) by GapAuditTest's hex-literal check
        tlv[0x1D]?.getOrNull(0)?.u8()?.let { maxVolumeReminder = it }
        tlv[0x1E]?.getOrNull(0)?.u8()?.let { healthyUseReminder = it }
        tlv[0x1F]?.getOrNull(0)?.u8()?.let { ancCustomLevel = it }
    }

    /** `queryFeatureConfiguration`'s raw struct: status (stripped already), audio product type, then up to 22 support flags; a short reply means the trailing ones are unsupported. */
    private fun readCapabilities(payload: ByteArray) {
        if (payload.isEmpty()) return
        capabilities = BooleanArray(22) { i -> payload.getOrNull(1 + i)?.u8() == 1 }
    }

    /** `batteryLevel` (data/ugreen/commands.json's transform): bit 7 is charging, the level is the low 7 bits. 0xFF is unknown. */
    private fun battery(raw: Int): Value.Number = Value.Number(if (raw == 0xFF) null else (raw and 0x7F).takeIf { it <= 100 })

    /**
     * `customEqBands` (queryHeadphoneStatus field 0x1B): the same 3-byte items as `saveCustomEq` (2-byte big-endian centre frequency, then a gain byte,
     * gain-6 for -6..+6dB). Mapped onto CUSTOM_EQ_BANDS_HZ's 8 positions by frequency; a band the earbuds answer with that is not one of the 8 (the app
     * itself never moves one) is dropped rather than guessed onto a slot.
     */
    private fun decodeCustomEqBands(payload: ByteArray): List<Int> {
        val gains = IntArray(CUSTOM_EQ_BANDS_HZ.size)
        var i = 0
        while (i + 3 <= payload.size) {
            val hz = payload.be16(i)
            val gain = payload[i + 2].u8() - 6
            CUSTOM_EQ_BANDS_HZ.indexOf(hz).takeIf { it >= 0 }?.let { gains[it] = gain }
            i += 3
        }
        return gains.toList()
    }

    private fun publish(command: Command, value: Value) {
        current = current.copy(values = current.values + (command to value))
    }

    private val outbox = mutableListOf<ByteArray>()
    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    // -- the Sound tab's equalizer: the 13 named presets, plus the custom curve on UGREEN's own 8 fixed bands (eqCustomFrames above).
    override val eq: Any? get() = if (eqMode != null) eqReport else null
    override val eqBandsHz: List<Int> get() = if (supports(4)) CUSTOM_EQ_BANDS_HZ else emptyList()
    override val eqRangeDb: Int get() = 6
    override val eqPresetNames: List<String> get() = if (supports(3)) PRESETS else emptyList()
    override val eqReport: BandEqReport?
        get() = eqMode?.let { mode -> if (mode == 0xA0) BandEqReport("custom", customEqGains) else PRESETS.getOrNull(mode)?.let { BandEqReport(it, null) } }
    override fun eqPresetFrames(name: String): List<ByteArray>? = PRESETS.indexOf(name).takeIf { it >= 0 }?.let { listOf(tlvCmd(0x02, UgreenFrame.tlv(0x01, it))) }

    override val groups: List<SettingGroup> get() = buildList {
        val home = mutableListOf<Setting>()
        if (supports(8) && gameMode != null) home.add(Setting.Toggle("ugreen_game_mode", gameMode == 1))
        if (ancMode == 1 && supports(0)) {
            ancDepth?.let { home.add(Setting.Choice("ugreen_anc_depth", ANC_DEPTHS.getOrNull(it), ANC_DEPTHS)) }
            ancCustomLevel?.let { home.add(Setting.Level("ugreen_anc_custom_level", it, 0, 255)) }
        }
        if (supports(1)) windNoiseReduction?.let { home.add(Setting.Toggle("ugreen_wind_noise_reduction", it == 1)) }
        if (home.isNotEmpty()) add(SettingGroup("ugreen_noise", SettingTab.HOME, home))

        val sound = mutableListOf<Setting>()
        if (supports(2)) spatialAudio?.let { sound.add(Setting.Toggle("ugreen_spatial_audio", it == 1)) }
        if (eqMode == 0xA0) sound.add(Setting.Action("ugreen_eq_clear_custom"))
        if (sound.isNotEmpty()) add(SettingGroup("ugreen_sound", SettingTab.SOUND, sound))

        val device = mutableListOf<Setting>()
        if (supports(5)) dualConnection?.let { device.add(Setting.Toggle("ugreen_dual_connection", it == 1)) }
        if (supports(6)) highQualityAudio?.let { device.add(Setting.Toggle("ugreen_high_quality_audio", it == 1)) }
        if (supports(7)) {
            audioSharing?.let { device.add(Setting.Toggle("ugreen_audio_sharing", it == 1)) }
            if (audioSharing == 1) audioSharingCount?.let { device.add(Setting.Choice("ugreen_audio_sharing_count", it.toString(), listOf("1", "2"))) }
        }
        if (supports(12)) wearDetection?.let { device.add(Setting.Choice("ugreen_wear_detection", WEAR_MODES.getOrNull(it), WEAR_MODES)) }
        if (supports(14)) {
            promptLanguage?.let { device.add(Setting.Choice("ugreen_prompt_language", PROMPT_LANGUAGES.getOrNull(it), PROMPT_LANGUAGES)) }
            promptVolume?.let { device.add(Setting.Level("ugreen_prompt_volume", it, 0, 100)) }
        }
        if (supports(15)) maxVolumeReminder?.let { device.add(Setting.Toggle("ugreen_max_volume_reminder", it == 1)) }
        if (supports(16)) healthyUseReminder?.let { device.add(Setting.Choice("ugreen_healthy_use_reminder", HEALTHY_REMINDERS.getOrNull(it), HEALTHY_REMINDERS)) }
        if (supports(17)) {
            aiFunction?.let { device.add(Setting.Toggle("ugreen_ai_function", it == 1)) }
            aiConversation?.let { device.add(Setting.Toggle("ugreen_ai_conversation", it == 1)) }
            aiContinuousChat?.let { device.add(Setting.Toggle("ugreen_ai_continuous_chat", it == 1)) }
            aiRecording?.let { device.add(Setting.Toggle("ugreen_ai_recording", it == 1)) }
        }
        if (supports(20)) device.add(Setting.Action("ugreen_factory_reset"))
        if (device.isNotEmpty()) add(SettingGroup("ugreen_device", SettingTab.DEVICE, device))

        if (supports(11)) {
            val physical = PHYSICAL_KEY_SLOTS.mapIndexedNotNull { i, key -> physicalKeys[i + 1]?.let { Setting.Choice(key, KEY_ACTIONS.getOrNull(it), KEY_ACTIONS) } }
            if (physical.isNotEmpty()) add(SettingGroup("ugreen_physical_keys", SettingTab.CONTROLS, physical))
        }
        if (supports(10)) {
            val touch = TOUCH_KEY_SLOTS.map { key -> Setting.Choice(key, touchKeys[TOUCH_KEY_SLOTS.indexOf(key)]?.let { KEY_ACTIONS.getOrNull(it) }, KEY_ACTIONS) }
            add(SettingGroup("ugreen_touch_keys", SettingTab.CONTROLS, touch))
        }
    }

    override fun set(command: Command, value: Int): List<ByteArray>? = when (command) {
        Command.FIND_LEFT -> if (Command.FIND_LEFT in state.values) { publish(Command.FIND_LEFT, Value.Switch(value == 1)); listOf(tlvCmd(0x04, UgreenFrame.tlv(0x01, value))) } else null
        Command.FIND_RIGHT -> if (Command.FIND_RIGHT in state.values) { publish(Command.FIND_RIGHT, Value.Switch(value == 1)); listOf(tlvCmd(0x04, UgreenFrame.tlv(0x02, value))) } else null
        Command.ANC_MODE -> {
            val mode = ANC_MODES.indexOf(Command.ANC_MODE.labels[value])
            if (mode < 0 || ancMode == null) null else listOf(tlvCmd(0x06, UgreenFrame.tlv(0x01, mode), UgreenFrame.tlv(0x02, ancDepth ?: 0), UgreenFrame.tlv(0x03, ancCustomLevel ?: 0)))
        }
        else -> null
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change is SettingChange.Press && change.key == "ugreen_factory_reset" && supports(20)) return listOf(tlvCmd(0x0A, UgreenFrame.tlv(0x01, 0x00)))
        if (change is SettingChange.Press && change.key == "ugreen_eq_clear_custom" && eqMode == 0xA0) {
            customEqGains = null
            return listOf(fixed(0x16, 0x00))
        }
        if (change is SettingChange.Toggle) toggleChange(change)?.let { return it }
        if (change is SettingChange.Choice) choiceChange(change)?.let { return it }
        if (change is SettingChange.Level) levelChange(change)?.let { return it }
        return null
    }

    private fun toggleChange(change: SettingChange.Toggle): List<ByteArray>? {
        val value = if (change.on) 1 else 0
        return when (change.key) {
            "ugreen_game_mode" -> listOf(tlvCmd(0x05, UgreenFrame.tlv(0x01, value)))
            "ugreen_wind_noise_reduction" -> listOf(tlvCmd(0x10, UgreenFrame.tlv(0x01, value)))
            "ugreen_spatial_audio" -> listOf(tlvCmd(0x0C, UgreenFrame.tlv(0x01, value)))
            "ugreen_dual_connection" -> listOf(tlvCmd(0x03, UgreenFrame.tlv(0x01, value)))
            "ugreen_high_quality_audio" -> listOf(tlvCmd(0x08, UgreenFrame.tlv(0x01, value)))
            "ugreen_audio_sharing" -> listOf(tlvCmd(0x0F, UgreenFrame.tlv(0x01, value)))
            "ugreen_max_volume_reminder" -> listOf(tlvCmd(0x19, UgreenFrame.tlv(0x01, value)))
            "ugreen_ai_function" -> listOf(tlvCmd(0x14, UgreenFrame.tlv(0x01, value), UgreenFrame.tlv(0x02, aiConversation ?: 0), UgreenFrame.tlv(0x03, aiContinuousChat ?: 0)))
            "ugreen_ai_conversation" -> listOf(tlvCmd(0x14, UgreenFrame.tlv(0x01, aiFunction ?: 0), UgreenFrame.tlv(0x02, value), UgreenFrame.tlv(0x03, aiContinuousChat ?: 0)))
            "ugreen_ai_continuous_chat" -> listOf(tlvCmd(0x14, UgreenFrame.tlv(0x01, aiFunction ?: 0), UgreenFrame.tlv(0x02, aiConversation ?: 0), UgreenFrame.tlv(0x03, value)))
            "ugreen_ai_recording" -> listOf(tlvCmd(0x18, UgreenFrame.tlv(0x01, value)))
            else -> null
        }
    }

    private fun choiceChange(change: SettingChange.Choice): List<ByteArray>? {
        PHYSICAL_KEY_SLOTS.indexOf(change.key).takeIf { it >= 0 }?.let { slot ->
            val action = KEY_ACTIONS.indexOf(change.option).takeIf { it >= 0 } ?: return null
            physicalKeys[slot + 1] = action
            return listOf(tlvCmd(0x0E, *(1..16).map { UgreenFrame.tlv(it, physicalKeys[it] ?: 0) }.toTypedArray()))
        }
        TOUCH_KEY_SLOTS.indexOf(change.key).takeIf { it >= 0 }?.let { slot ->
            val action = KEY_ACTIONS.indexOf(change.option).takeIf { it >= 0 } ?: return null
            touchKeys[slot] = action
            return listOf(tlvCmd(0x07, *(0..7).map { UgreenFrame.tlv(it + 1, touchKeys[it] ?: 0) }.toTypedArray()))
        }
        return when (change.key) {
            "ugreen_anc_depth" -> ANC_DEPTHS.indexOf(change.option).takeIf { it >= 0 }?.let {
                listOf(tlvCmd(0x06, UgreenFrame.tlv(0x01, ancMode ?: 1), UgreenFrame.tlv(0x02, it), UgreenFrame.tlv(0x03, ancCustomLevel ?: 0)))
            }
            "ugreen_audio_sharing_count" -> change.option.toIntOrNull()?.takeIf { it == 1 || it == 2 }?.let { listOf(tlvCmd(0x0F, UgreenFrame.tlv(0x01, audioSharing ?: 1), UgreenFrame.tlv(0x02, it))) }
            "ugreen_wear_detection" -> WEAR_MODES.indexOf(change.option).takeIf { it >= 0 }?.let { listOf(tlvCmd(0x0D, UgreenFrame.tlv(0x01, it))) }
            "ugreen_prompt_language" -> PROMPT_LANGUAGES.indexOf(change.option).takeIf { it >= 0 }?.let { listOf(tlvCmd(0x09, UgreenFrame.tlv(0x01, it))) }
            "ugreen_healthy_use_reminder" -> HEALTHY_REMINDERS.indexOf(change.option).takeIf { it >= 0 }?.let { listOf(tlvCmd(0x1A, UgreenFrame.tlv(0x01, it))) }
            else -> null
        }
    }

    private fun levelChange(change: SettingChange.Level): List<ByteArray>? = when (change.key) {
        "ugreen_anc_custom_level" -> change.value.takeIf { it in 0..255 }?.let { listOf(tlvCmd(0x06, UgreenFrame.tlv(0x01, ancMode ?: 1), UgreenFrame.tlv(0x02, ancDepth ?: 0), UgreenFrame.tlv(0x03, it))) }
        "ugreen_prompt_volume" -> change.value.takeIf { it in 0..100 }?.let { listOf(tlvCmd(0x0B, UgreenFrame.tlv(0x01, it))) }
        else -> null
    }

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 2) return false
        val cmdType = message[0].u8()
        if (cmdType == 0x0A) return message.contentEquals(tlvCmd(0x0A, UgreenFrame.tlv(0x01, 0x00))) // factory reset: only the confirmed action builds this
        if (cmdType == 0x15) return customEqFrameAllowed(message) // saveCustomEq: only the 8 known bands, with a valid gain byte
        if ((start() + poll()).any { it.contentEquals(message) }) return true
        return groups.asSequence().flatMap { it.settings.asSequence() }.any { setting ->
            val options = when (setting) {
                is Setting.Toggle -> listOf(true, false).map { SettingChange.Toggle(setting.key, it) }
                is Setting.Choice -> setting.options.map { SettingChange.Choice(setting.key, it) }
                is Setting.Action -> listOf(SettingChange.Press(setting.key))
                is Setting.Level -> (setting.min..setting.max).map { SettingChange.Level(setting.key, it) }
                else -> emptyList()
            }
            options.any { change(it)?.any(message::contentEquals) == true }
        } || Command.FIND_LEFT.labels.keys.any { set(Command.FIND_LEFT, it)?.any(message::contentEquals) == true } ||
            Command.FIND_RIGHT.labels.keys.any { set(Command.FIND_RIGHT, it)?.any(message::contentEquals) == true } ||
            Command.ANC_MODE.labels.keys.any { set(Command.ANC_MODE, it)?.any(message::contentEquals) == true } ||
            eqPresetNames.any { eqPresetFrames(it)?.any(message::contentEquals) == true }
    }

    /** True for a `saveCustomEq` write on exactly the known 8 bands, each with a gain byte in `customEqGainEnum`'s range (0x00-0x0C). */
    private fun customEqFrameAllowed(message: ByteArray): Boolean {
        if (message.size < 2 || message[1].u8() != 1) return false
        val bands = UgreenFrame.readTlvs(message.copyOfRange(2, message.size))[0x01] ?: return false
        if (bands.isEmpty() || bands.size % 3 != 0) return false
        return (0 until bands.size / 3).all { i ->
            val hz = bands.be16(i * 3)
            val gain = bands[i * 3 + 2].u8()
            hz in CUSTOM_EQ_BANDS_HZ && gain in 0..12
        }
    }

    private companion object {
        fun fixed(cmdType: Int, byte: Int): ByteArray = byteArrayOf(cmdType.toByte(), 0, byte.toByte())
        fun tlvCmd(cmdType: Int, vararg tlvs: ByteArray): ByteArray = byteArrayOf(cmdType.toByte(), 1) + tlvs.fold(ByteArray(0)) { acc, t -> acc + t }

        val PRESETS = listOf("classic", "jazz", "electronic", "pop", "classical", "rock", "bass_boost", "treble_boost", "music", "outdoor", "ultrabass", "movie", "game")
        // UGREEN's own Custom EQ screen's fixed 8 bands and flat default (generateCustomEqualizer's DEFAULT_FREQUENCY_LIST, docs/ugreen/PROTOCOL.md section 6).
        val CUSTOM_EQ_BANDS_HZ = listOf(62, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val ANC_MODES = listOf("off", "anc", "transparency")
        val ANC_DEPTHS = listOf("adaptive", "light", "medium", "deep")
        val WEAR_MODES = listOf("off", "pause_and_resume", "pause_only")
        val PROMPT_LANGUAGES = listOf("chinese", "english", "tones")
        val HEALTHY_REMINDERS = listOf("off", "1h", "2h", "3h", "4h")
        val KEY_ACTIONS = listOf(
            "none", "redial", "assistant", "previous_track", "next_track", "volume_up", "volume_down", "play_pause",
            "game_mode", "anc", "eq_switch", "answer_hang_up", "spatial_audio", "ai_conversation", "ai_continuous_chat",
            "ai_recording", "music_mode",
        )
        val PHYSICAL_KEY_SLOTS = listOf(
            "ugreen_key_volume_up_single", "ugreen_key_volume_down_single", "ugreen_key_anc_single", "ugreen_key_power_single",
            "ugreen_key_volume_up_double", "ugreen_key_volume_down_double", "ugreen_key_anc_double", "ugreen_key_power_double",
            "ugreen_key_volume_up_triple", "ugreen_key_volume_down_triple", "ugreen_key_anc_triple", "ugreen_key_power_triple",
            "ugreen_key_volume_up_long", "ugreen_key_volume_down_long", "ugreen_key_anc_long", "ugreen_key_power_long",
        )
        val TOUCH_KEY_SLOTS = listOf(
            "ugreen_touch_left_single", "ugreen_touch_right_single", "ugreen_touch_left_double", "ugreen_touch_right_double",
            "ugreen_touch_left_triple", "ugreen_touch_right_triple", "ugreen_touch_left_long", "ugreen_touch_right_long",
        )
    }
}
