package io.github.omegadestroyer.pairfree.protocol.philips

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * Philips Headphones' own "Philips API Command" frame (docs/philips/PROTOCOL.md; data/philips/commands.json):
 * `FF 01 LEN 04 71 CMD_HI CMD_LO [data...] XOR`, LEN the whole frame's length including the checksum byte, XOR
 * the running exclusive-or of every byte before it (com.tpvison.headphone.blesdk.SdkApi.SendCommand). A command a
 * model does not support never answers, so a row is offered once its GET has answered, as SOUNDPEATS' session
 * treats it (docs/soundpeats/PROTOCOL.md section 2); there is no separate read-back here beyond asking the GET
 * again right after a SET, since Philips' own app does the same (`HeadPhoneSdkController`'s setters, each paired
 * with the matching getter in `SdkApi.mParamMap`).
 */
/** Every name Philips' named presets can show (SET_EQUALIZER_STATUS_VALUE); a given model offers whichever subset its own GET_CUSTOMIZATION_EQ_SUPPORT_LIST answers ([PhilipsSession.eqPresetNames]). For the Sound tab's translation table (VendorNamesTest). */
public val PHILIPS_NAMED_PRESETS: List<String> = listOf("Bass", "Voice", "Powerful", "Treble")

public class PhilipsSession(public val model: PhilipsModel?) : SessionTalk<ByteArray>(), BandEq {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 30L, pollMs = 30_000L)

    private val reader = PhilipsFrameReader()
    private val isHeadphones: Boolean get() = model?.kind == "headphones"

    // The ANC mode choice and the toggles the shared screens do not render (Command.TOUCH_DISABLED, MULTIPOINT
    // and LDAC are the only shared commands the device screens draw generically; everything else is a brand row).
    private var ancSupport: Set<Int> = emptySet()
    private var ancMode: Int? = null
    // Models with the "smart ANC" bit: noise cancelling is a switch and awareness a level (GET_8053, GET_8055).
    private var hwAnc: Boolean? = null
    private var hwAwareness: Int? = null
    /** The awareness level last seen above 0, which choosing awareness writes again. */
    private var awarenessLevel = DEFAULT_AWARENESS
    private var sideTone: Boolean? = null
    private var lowLatency: Boolean? = null
    private var dynamicBass: Boolean? = null
    private var spatialAudio: Boolean? = null
    private var boneMic: Boolean? = null
    private var autoPowerOffSupported = false
    private var autoPowerOff: Boolean? = null
    private var voiceAssistantSupported = false
    private var voiceAssistant: Boolean? = null
    private var earDetection: Boolean? = null
    private var enhanceVoice: Boolean? = null
    private var chipsetVendor: String? = null
    private var eqBandValues: List<Int>? = null
    private var eqBandValuesPlus: List<Int>? = null
    private var eqSupported = false
    private var eqRange: Int? = null
    /** GET_80A0 byte 0, bits 0-5 (com.tpvison.headphone.model.support.CustomizationEqSupport's B_BRAND0..5_SUPPORT): which of Bass(0)/Voice(1)/Powerful(2)/Treble(3)/Custom(4)/Custom Plus(5) this model answers it has. */
    private var eqSlotSupport: Set<Int> = emptySet()
    /** GET_80A0 byte 1 bit 0 (CustomizationEqSupport.CustomEqPlusSupport): the nine-band "Custom Plus" curve alongside the six-band one. */
    private var customPlusSupported = false
    /** GET_8091's active mode byte (1 Bass, 2 Voice, 3 Powerful, 4 Treble, 0x3F Custom, 0x4F Custom Plus, 0 off; ui.home.MyHome's setEQEffectOn/setCustomPlusEQEffect/setEQEffectOff). */
    private var eqActiveMode: Int? = null
    private var chargingLeft: Boolean? = null
    private var chargingRight: Boolean? = null
    /** GET_81E3 (GET_PSAP_PRESET_VALUE): 0 Natural, 1 Balance, 2 Vocals, 3 Brightness, 4 "My Hearing" (choice.AwarenessDlgT6908's onClick). Only the
     * first four are offered (PSAP_OPTIONS): "My Hearing" needs a completed on-phone hearing test and the per-band/volume/noise/beam-forming tuning
     * PsapPresetActivity sends through com.realsil.sdk.audioconnect.hearingaid.HearingAidParamGenerator, whose byte layout is native code
     * (librtk-hearing-aid.so) this pass did not finish reading (philips-psap-fine-tuning in data/completeness.json). */
    private var psapPreset: Int? = null
    /** GET_8001's 4-byte bitmask (com.tpvison.headphone.model.support.DeviceSupport): byte 0 bit 4 is CustEqSupport, checked below. */
    private var deviceFeatureConfig: ByteArray? = null

    // Airoha-chip models (Philips Fidelio L4/T1/T2 and the TAT/TAH85-86/06 names) run their equalizer through the
    // chip's own NV-key path (com.tpvison.headphone.blesdk.EQDeviceFactory -> Airoha156xEQDevice), not these
    // generic commands; PairFree does not send the generic customisation-EQ reads/writes to them (philips-airoha-eq
    // in data/completeness.json).
    private val isAirohaEq: Boolean get() = model?.chip == "Airoha" || chipsetVendor?.contains("airoha", ignoreCase = true) == true

    /** False only once GET_8001 has said this model has no custom-EQ bit at all; true while unknown or set, so the GET_80A0/80A1 answers still decide in the usual case. */
    private val customEqBitSet: Boolean get() = deviceFeatureConfig?.getOrNull(0)?.let { (it.toInt() shr 4) and 1 == 1 } ?: true

    // ---- BandEq: the generic equalizer (GET_80A0/GET_80A1/SET_80A2, plus GET_80A7/SET_80A8 for the nine-band
    // "Custom Plus" curve and GET_8091/SET_8092 for the four named presets, the Custom curve and the Custom Plus
    // curve). The wire carries no frequency at all for either curve (sign-magnitude gain bytes only:
    // com.tpvison.headphone.ui.home.MyHome's genre_seek_bar1..6 and NewSoundEffectFragment's custom_plus_seek_bar1..9),
    // so the bands drawn use brand-neutral frequency sets, for labelling only; nothing on the wire depends on them.
    // SET_8092 (SET_EQUALIZER_STATUS_VALUE) picks which curve is live and is the same fixed table on every screen
    // (MyHome's setEQEffectOn/setCustomPlusEQEffect/setEQEffectOff, shared by SoundEffectFragment and
    // NewSoundEffectFragment): 1 Bass, 2 Voice, 3 Powerful, 4 Treble, 0x3F Custom, 0x4F Custom Plus, 0 off.
    // EqualizerSupport's 20 named-preset booleans play no part in this: confirmed unused outside that class itself.
    override val eqBandsHz: List<Int> get() = when {
        !eqSupported || isAirohaEq -> emptyList()
        customPlusSupported -> STANDARD_HZ_PLUS
        customEqBitSet -> STANDARD_HZ
        else -> emptyList()
    }
    /** GET_80A3's single byte, the gain range in dB; 12 (the generic default dB range PairFree uses elsewhere for a gain-only slider) until it has answered. */
    override val eqRangeDb: Int get() = eqRange ?: 12
    override val eqPresetNames: List<String> get() {
        if (!eqSupported || isAirohaEq) return emptyList()
        return PRESET_CODES.keys.filter { name -> (PRESET_CODES.getValue(name) - 1) in eqSlotSupport }
    }
    override fun eqPresetFrames(name: String): List<ByteArray>? {
        if (!eqSupported || isAirohaEq) return null
        val code = PRESET_CODES[name] ?: return null
        if ((code - 1) !in eqSlotSupport) return null
        return listOf(frame(SET_8092, byteArrayOf(code.toByte())), frame(GET_8091))
    }
    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        if (!eqSupported || isAirohaEq || gains.any { it !in -eqRangeDb..eqRangeDb }) return null
        return when (gains.size) {
            6 -> {
                if (customPlusSupported) return null
                val bytes = gains.map { it.toSignedGainByte() }.toByteArray()
                listOf(frame(SET_8092, byteArrayOf(0x3F)), frame(SET_80A2, bytes), frame(GET_80A1), frame(GET_8091))
            }
            9 -> {
                if (!customPlusSupported) return null
                val bytes = gains.map { it.toSignedGainByte() }.toByteArray()
                listOf(frame(SET_8092, byteArrayOf(0x4F)), frame(SET_80A8, bytes), frame(GET_80A7), frame(GET_8091))
            }
            else -> null
        }
    }
    override val eqReport: BandEqReport? get() {
        val presetName = eqActiveMode?.let { mode -> PRESET_CODES.entries.firstOrNull { it.value == mode }?.key }
        val gains = if (customPlusSupported) eqBandValuesPlus ?: eqBandValues else eqBandValues
        if (presetName == null && gains == null) return null
        return BandEqReport(presetName, gains)
    }

    /** What the earbuds said they support and which noise mode is on, by command, for the device report. No name, address or serial is among them. */
    public val replies: Map<Int, String> get() = kept
    private val kept = linkedMapOf<Int, String>()

    override fun start(): List<ByteArray> = buildList {
        add(frame(GET_8001))
        add(frame(GET_8010))
        add(frame(GET_8012))
        add(frame(GET_80E2))
        if (!isHeadphones) {
            add(frame(GET_80E1))
            add(frame(GET_80E3))
        }
        add(frame(GET_8020))
        add(frame(GET_8021))
        add(frame(GET_8023))
        add(frame(GET_8053))
        add(frame(GET_8055))
        add(frame(GET_80A0))
        add(frame(GET_80A1))
        add(frame(GET_80A3))
        add(frame(GET_80A7))
        add(frame(GET_8091))
        add(frame(GET_80E0))
        add(frame(GET_81E3))
        add(frame(GET_8110))
        add(frame(GET_8111))
        add(frame(GET_8115))
        add(frame(GET_8117))
        add(frame(GET_8160))
        add(frame(GET_8161))
        add(frame(GET_816D))
        add(frame(GET_8169))
        add(frame(GET_8166))
        add(frame(GET_8170))
        add(frame(GET_8178))
        add(frame(GET_80EB))
        add(frame(GET_80EC))
        add(frame(GET_8100))
        add(frame(GET_8102))
        add(frame(GET_80D0))
        add(frame(GET_8025))
    }

    override fun poll(): List<ByteArray> = buildList {
        add(frame(GET_80E2))
        add(frame(GET_80E0))
        if (!isHeadphones) {
            add(frame(GET_80E1))
            add(frame(GET_80E3))
        }
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun feed(bytes: ByteArray): Fed {
        val before = current
        val oldGroups = groups
        val oldEq = eqReport
        val answers = mutableListOf<Any>()
        for (f in reader.feed(bytes)) {
            if (f.size < 8) continue
            val command = (f[5].u8() shl 8) or f[6].u8()
            val payload = f.copyOfRange(7, f.size - 1)
            answers.add(command)
            if (command in REPORTED) kept[command] = payload.joinToString(" ") { it.u8().toString(16).padStart(2, '0') }
            read(command, payload)
        }
        return Fed(current != before || groups != oldGroups || eqReport != oldEq, answers)
    }

    private fun read(command: Int, p: ByteArray) {
        when (command) {
            GET_8001 -> if (p.size >= 4) deviceFeatureConfig = p
            GET_8010 -> chipsetVendor = p.philipsText()
            GET_8012 -> p.philipsText()?.let { publish(Command.FIRMWARE_VERSION, Value.Text(it)) }
            GET_80E2 -> batteryPercent(p)?.let { publish(Command.BATTERY_LEFT, Value.Number(it)) }
            GET_80E1 -> batteryPercent(p)?.let { publish(Command.BATTERY_RIGHT, Value.Number(it)) }
            GET_80E3 -> batteryPercent(p)?.let { publish(Command.BATTERY_CASE, Value.Number(it)) }
            GET_8020 -> if (p.isNotEmpty()) {
                val b0 = p[0].u8()
                ancSupport = (0..5).filter { bit -> (b0 shr bit) and 1 == 1 }.toMutableSet().also { modes ->
                    if (p.size >= 2 && (p[1].u8() and 1) == 1) modes.add(6)
                }
            }
            GET_8021 -> p.getOrNull(0)?.u8()?.takeIf { it in 0..6 }?.let { ancMode = it }
            GET_8023 -> p.getOrNull(0)?.u8()?.takeIf { it > 0 }?.let { awarenessLevel = it }
            GET_8053 -> p.getOrNull(0)?.u8()?.let { hwAnc = (it and 3) != 0 }
            GET_8055 -> p.getOrNull(0)?.u8()?.let { level ->
                hwAwareness = level
                if (level > 0) awarenessLevel = level
            }
            GET_80A0 -> {
                eqSupported = true
                p.getOrNull(0)?.u8()?.let { b0 -> eqSlotSupport = (0..5).filter { bit -> (b0 shr bit) and 1 == 1 }.toSet() }
                customPlusSupported = p.getOrNull(1)?.u8()?.let { (it and 1) == 1 } ?: false
            }
            GET_80A1 -> if (p.size == 6) eqBandValues = p.map { it.signedGain() }
            GET_80A7 -> if (p.size == 9) eqBandValuesPlus = p.map { it.signedGain() }
            GET_8091 -> p.getOrNull(0)?.u8()?.let { eqActiveMode = it }
            GET_80A3 -> p.getOrNull(0)?.u8()?.takeIf { it in 1..127 }?.let { eqRange = it }
            GET_80E0 -> p.getOrNull(0)?.u8()?.let { v ->
                chargingLeft = (v and 1) == 1
                chargingRight = (v and 0b110) != 0
            }
            GET_8110 -> Unit // MISC1_SUPPORT_LIST's touch-lock/side-tone/low-latency support bits; PairFree follows the GET-answered convention for these rows instead (SOUNDPEATS' convention, docs/philips/PROTOCOL.md).
            GET_8111 -> p.getOrNull(0)?.u8()?.let { publish(Command.TOUCH_DISABLED, Value.Switch((it and 1) == 1)) }
            GET_8115 -> p.getOrNull(0)?.u8()?.let { sideTone = (it and 1) == 1 }
            GET_8117 -> p.getOrNull(0)?.u8()?.let { lowLatency = (it and 1) == 1 }
            GET_8160 -> Unit // MISC2_SUPPORT_LIST's LDAC/bone-mic/spatial-audio/dynamic-bass support bits; same GET-answered convention applies to those rows.
            GET_8161 -> p.getOrNull(0)?.u8()?.let { publish(Command.LDAC, Value.Switch((it and 1) == 1)) }
            GET_816D -> p.getOrNull(0)?.u8()?.let { dynamicBass = (it and 1) == 1 }
            GET_8169 -> p.getOrNull(0)?.u8()?.let { spatialAudio = (it and 1) == 1 }
            GET_8166 -> p.getOrNull(0)?.u8()?.let { boneMic = (it and 1) == 1 }
            GET_8170 -> p.getOrNull(0)?.u8()?.let { publish(Command.MULTIPOINT, Value.Switch((it and 1) == 1)) }
            GET_8178 -> Unit // gates the multipoint row on the official app's own screen; PairFree shows it once GET_8170 answers.
            GET_80EB -> autoPowerOffSupported = p.getOrNull(0)?.u8()?.let { (it and 1) == 1 } == true
            GET_80EC -> p.getOrNull(0)?.u8()?.let { autoPowerOff = (it and 1) == 1 }
            GET_8100 -> voiceAssistantSupported = p.isNotEmpty()
            GET_8102 -> p.getOrNull(0)?.u8()?.let { voiceAssistant = (it and 1) == 1 }
            GET_80D0 -> p.getOrNull(0)?.u8()?.let { earDetection = (it and 1) == 1 }
            GET_8025 -> p.getOrNull(0)?.u8()?.let { enhanceVoice = (it and 1) == 1 }
            GET_81E3 -> p.getOrNull(0)?.u8()?.takeIf { it in 0..4 }?.let { psapPreset = it }
        }
    }

    /**
     * The byte counts in tens (ui.home.MyHome.updateBatIcon caps it at 10 and shows it times ten; issue #581). TAA6219 alone
     * sends a percentage, as a second byte (blesdk.SdkApi.Get_LeftEar_Battery_Level_Value); with one byte it counts in tens too.
     */
    private fun batteryPercent(p: ByteArray): Int? {
        if (model?.name == "Philips TAA6219" && p.size >= 2) return p[1].u8().takeIf { it <= 100 }
        return p.getOrNull(0)?.u8()?.takeIf { it <= 100 }?.let { minOf(it * 10, 100) }
    }

    private fun publish(command: Command, value: Value) {
        current = current.copy(values = current.values + (command to value))
    }

    override val groups: List<SettingGroup> get() = buildList {
        val sound = buildList<Setting> {
            sideTone?.let { add(Setting.Toggle("philips_side_tone", it)) }
            lowLatency?.let { add(Setting.Toggle("philips_low_latency", it)) }
            dynamicBass?.let { add(Setting.Toggle("philips_dynamic_bass", it)) }
            spatialAudio?.let { add(Setting.Toggle("philips_spatial_audio", it)) }
            boneMic?.let { add(Setting.Toggle("philips_bone_mic", it)) }
            enhanceVoice?.let { add(Setting.Toggle("philips_enhance_voice", it)) }
            noiseChoice()?.let { add(it) }
            psapPreset?.let { add(Setting.Choice("philips_psap_preset", PSAP_OPTIONS.getOrNull(it), PSAP_OPTIONS)) }
        }
        if (sound.isNotEmpty()) add(SettingGroup("philips_sound", SettingTab.SOUND, sound))
        val device = buildList<Setting> {
            if (autoPowerOffSupported) autoPowerOff?.let { add(Setting.Toggle("philips_auto_power_off", it)) }
            if (voiceAssistantSupported) voiceAssistant?.let { add(Setting.Toggle("philips_voice_assistant", it)) }
            earDetection?.let { add(Setting.Toggle("philips_ear_detection", it)) }
            if (chargingLeft == true) add(Setting.Information("philips_charging_left", "charging"))
            if (chargingRight == true) add(Setting.Information("philips_charging_right", "charging"))
        }
        if (device.isNotEmpty()) add(SettingGroup("philips_device", SettingTab.DEVICE, device))
    }

    private fun ancOptionKeys(): List<String> = MODE_KEYS.filterIndexed { i, _ -> i in ancSupport }

    /** GET_8001 byte 0: bit 1 a list of noise modes (AncModeUISupport), bit 2 noise cancelling and awareness switched apart (SmartAncUISupport). */
    private fun featureBit(bit: Int): Boolean = deviceFeatureConfig?.getOrNull(0)?.let { (it.toInt() shr bit) and 1 == 1 } ?: false
    private val modeList: Boolean get() = featureBit(1)
    private val smartAnc: Boolean get() = !modeList && featureBit(2)

    private fun noiseChoice(): Setting.Choice? {
        if (smartAnc) {
            val anc = hwAnc ?: return null
            val current = if ((hwAwareness ?: 0) > 0) "awareness" else if (anc) "high" else "off"
            return Setting.Choice("philips_noise_control", current, SMART_MODES)
        }
        val mode = ancMode ?: return null
        val options = ancOptionKeys()
        return if (options.isEmpty()) null else Setting.Choice("philips_noise_control", MODE_KEYS[mode], options)
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command !in current.values) return null
        val (setId, getId) = when (command) {
            Command.TOUCH_DISABLED -> SET_8112 to GET_8111
            Command.MULTIPOINT -> SET_8171 to GET_8170
            Command.LDAC -> SET_8162 to GET_8161
            else -> return null
        }
        return listOf(frame(setId, byteArrayOf(value.toByte())), frame(getId))
    }

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Toggle -> toggleFrames(change.key, change.on)
        is SettingChange.Choice -> when (change.key) {
            "philips_noise_control" -> noiseFrames(change.option)
            "philips_psap_preset" -> psapFrames(change.option)
            else -> null
        }
        else -> null
    }

    private fun toggleFrames(key: String, on: Boolean): List<ByteArray>? {
        val v = byteArrayOf(if (on) 1 else 0)
        return when (key) {
            "philips_side_tone" -> if (sideTone != null) listOf(frame(SET_8116, v), frame(GET_8115)) else null
            "philips_low_latency" -> if (lowLatency != null) listOf(frame(SET_8118, v), frame(GET_8117)) else null
            "philips_dynamic_bass" -> if (dynamicBass != null) listOf(frame(SET_816E, v), frame(GET_816D)) else null
            "philips_spatial_audio" -> if (spatialAudio != null) listOf(frame(SET_816A, v), frame(GET_8169)) else null
            "philips_bone_mic" -> if (boneMic != null) listOf(frame(SET_8167, v), frame(GET_8166)) else null
            "philips_enhance_voice" -> if (enhanceVoice != null) listOf(frame(SET_8026, v), frame(GET_8025)) else null
            "philips_auto_power_off" -> if (autoPowerOffSupported && autoPowerOff != null) listOf(frame(SET_80ED, v), frame(GET_80EC)) else null
            "philips_voice_assistant" -> if (voiceAssistantSupported && voiceAssistant != null) listOf(frame(SET_8103, v), frame(GET_8102)) else null
            "philips_ear_detection" -> if (earDetection != null) listOf(frame(SET_80D1, v), frame(GET_80D0)) else null
            else -> null
        }
    }

    private fun noiseFrames(option: String): List<ByteArray>? {
        val mode = MODE_KEYS.indexOf(option)
        if (smartAnc) return smartNoiseFrames(option)
        if (mode < 0 || mode !in ancSupport) return null
        // A mode-list model's awareness is a level write of its own (HeadPhoneSdkController.setAwareness), not mode 5.
        if (modeList && option == "awareness") return listOf(frame(SET_8024, byteArrayOf(awarenessLevel.toByte(), 0)), frame(GET_8021))
        return listOf(frame(SET_8022, byteArrayOf(mode.toByte())), frame(GET_8021))
    }

    private fun smartNoiseFrames(option: String): List<ByteArray>? {
        val reads = listOf(frame(GET_8053), frame(GET_8055))
        val awarenessOff = if ((hwAwareness ?: 0) > 0) listOf(frame(SET_8056, byteArrayOf(0, 0))) else emptyList()
        return when (option) {
            "off" -> awarenessOff + frame(SET_8054, byteArrayOf(0)) + reads
            "high" -> awarenessOff + frame(SET_8054, byteArrayOf(1)) + reads
            "awareness" -> listOf(frame(SET_8056, byteArrayOf(awarenessLevel.toByte(), 0))) + reads
            else -> null
        }
    }

    /** choice.AwarenessDlgT6908's onClick: SetPsapEnterHaMode (0 for Natural, 1 for every other preset) then SetPsapPresetValue, in that order. */
    private fun psapFrames(option: String): List<ByteArray>? {
        if (psapPreset == null) return null
        val code = PSAP_OPTIONS.indexOf(option)
        if (code < 0) return null
        return listOf(frame(SET_81EF, byteArrayOf(if (code == 0) 0 else 1)), frame(SET_81E4, byteArrayOf(code.toByte())), frame(GET_81E3))
    }

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 8 || message[0].u8() != 0xFF || message[1].u8() != 0x01 ||
            message[3].u8() != 0x04 || message[4].u8() != 0x71) return false
        if ((start() + poll()).any { it.contentEquals(message) }) return true
        val command = (message[5].u8() shl 8) or message[6].u8()
        if (command == SET_80A2 && eqSupported && !isAirohaEq) {
            val payload = message.copyOfRange(7, message.size - 1)
            if (payload.size == 6 && payload.all { it.signedGain() in -eqRangeDb..eqRangeDb }) return true
        }
        if (command == SET_80A8 && eqSupported && !isAirohaEq && customPlusSupported) {
            val payload = message.copyOfRange(7, message.size - 1)
            if (payload.size == 9 && payload.all { it.signedGain() in -eqRangeDb..eqRangeDb }) return true
        }
        if (command == SET_8092 && eqSupported && !isAirohaEq) {
            val payload = message.copyOfRange(7, message.size - 1)
            val b = payload.getOrNull(0)?.u8()
            if (b != null && (b in PRESET_CODES.values || b == 0x3F || b == 0x4F || b == 0)) return true
        }
        listOf(Command.TOUCH_DISABLED, Command.MULTIPOINT, Command.LDAC).forEach { c ->
            if (listOf(0, 1).any { v -> set(c, v)?.any(message::contentEquals) == true }) return true
        }
        return groups.flatMap { it.settings }.any { setting ->
            val changes = when (setting) {
                is Setting.Toggle -> listOf(true, false).map { SettingChange.Toggle(setting.key, it) }
                is Setting.Choice -> setting.options.map { SettingChange.Choice(setting.key, it) }
                else -> emptyList()
            }
            changes.any { change(it)?.any(message::contentEquals) == true }
        }
    }

    private fun frame(command: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val head = byteArrayOf(0xFF.toByte(), 0x01, 0x00, 0x04, 0x71, (command shr 8).toByte(), command.toByte())
        val core = head + data
        val total = core.size + 1
        core[2] = total.toByte()
        var x = 0
        for (b in core) x = x xor b.u8()
        return core + x.toByte()
    }

    private fun Byte.u8(): Int = toInt() and 0xFF

    /** The sign-magnitude byte (bit 7 the sign, bits 0-6 the magnitude) the generic equalizer's gains use, matching the app's own decode and encode (SdkApi.Get_Customization_Eq_Brand_Current_Value, MyHome's `StrictMath.abs(x) + 128`). */
    private fun Byte.signedGain(): Int { val raw = toInt(); return if (raw < 0) -raw - 128 else raw }

    /** The inverse of [Byte.signedGain]: a whole-dB gain encoded as the app's sign-magnitude byte. */
    private fun Int.toSignedGainByte(): Byte = (if (this < 0) -this + 128 else this).toByte()

    private fun ByteArray.philipsText(): String? {
        if (isEmpty()) return null
        val text = decodeToString().trim { it.code <= 0x20 }
        return text.takeIf { it.isNotEmpty() }
    }

    private companion object {
        val STANDARD_HZ = listOf(62, 250, 1000, 4000, 8000, 16000)
        /** Brand-neutral labels for the nine-band Custom Plus curve; the wire carries no frequency for it either (NewSoundEffectFragment's custom_plus_seek_bar1..9). */
        val STANDARD_HZ_PLUS = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000)
        /** Index is the AMB_STATUS wire value (choice.NoiseControlDlg, choice.NoiseControlDlgT3508; 7 is PSAP, not offered). */
        val MODE_KEYS = listOf("off", "high", "low", "adaptive", "wind", "awareness", "custom")
        val REPORTED = setOf(GET_8001, GET_8020, GET_8021, GET_8023, GET_8053, GET_8055, GET_8110, GET_8160)
        val SMART_MODES = listOf("off", "high", "awareness")
        /** The level the app writes on a fresh switch to awareness (MyHome: `{20, 1}`), until the earbuds tell theirs. */
        const val DEFAULT_AWARENESS = 20
        /** Index is SET_PSAP_PRESET_VALUE's byte (choice.AwarenessDlgT6908's onClick); "My Hearing" (byte 4) is left out, since it needs a completed
         * on-phone hearing test and PsapPresetActivity's native-coded fine tuning that this pass could not finish reading (philips-psap-fine-tuning). */
        val PSAP_OPTIONS = listOf("natural", "balance", "vocals", "brightness")
        /** SET_8092's named-preset bytes, and GET_80A0 byte 0's matching slot bits (slot = code - 1): MyHome's setEQEffectOn. */
        val PRESET_CODES = PHILIPS_NAMED_PRESETS.mapIndexed { i, name -> name to (i + 1) }.toMap()

        const val GET_8001 = 0x8001
        const val GET_8010 = 0x8010
        const val GET_8012 = 0x8012
        const val GET_80E2 = 0x80E2
        const val GET_80E1 = 0x80E1
        const val GET_80E3 = 0x80E3
        const val GET_8020 = 0x8020
        const val GET_8021 = 0x8021
        const val SET_8022 = 0x8022
        const val GET_8023 = 0x8023
        const val SET_8024 = 0x8024
        const val GET_8053 = 0x8053
        const val SET_8054 = 0x8054
        const val GET_8055 = 0x8055
        const val SET_8056 = 0x8056
        const val GET_80A0 = 0x80A0
        const val GET_80A1 = 0x80A1
        const val SET_80A2 = 0x80A2
        const val GET_80A3 = 0x80A3
        const val GET_80A7 = 0x80A7
        const val SET_80A8 = 0x80A8
        const val GET_8091 = 0x8091
        const val SET_8092 = 0x8092
        const val GET_80E0 = 0x80E0
        const val GET_8110 = 0x8110
        const val GET_8111 = 0x8111
        const val SET_8112 = 0x8112
        const val GET_8115 = 0x8115
        const val SET_8116 = 0x8116
        const val GET_8117 = 0x8117
        const val SET_8118 = 0x8118
        const val GET_8160 = 0x8160
        const val GET_8161 = 0x8161
        const val SET_8162 = 0x8162
        const val GET_816D = 0x816D
        const val SET_816E = 0x816E
        const val GET_8169 = 0x8169
        const val SET_816A = 0x816A
        const val GET_8166 = 0x8166
        const val SET_8167 = 0x8167
        const val GET_8170 = 0x8170
        const val SET_8171 = 0x8171
        const val GET_8178 = 0x8178
        const val GET_80EB = 0x80EB
        const val GET_80EC = 0x80EC
        const val SET_80ED = 0x80ED
        const val GET_8100 = 0x8100
        const val GET_8102 = 0x8102
        const val SET_8103 = 0x8103
        const val GET_80D0 = 0x80D0
        const val SET_80D1 = 0x80D1
        const val GET_8025 = 0x8025
        const val SET_8026 = 0x8026
        const val GET_81E3 = 0x81E3
        const val SET_81E4 = 0x81E4
        const val SET_81EF = 0x81EF
    }
}

/** Reassembles Philips API Command frames from the raw channel, buffering across reads (the app's own `BleService.parseCmd` only splits what one read already holds whole). */
internal class PhilipsFrameReader {
    private var buf = ByteArray(0)

    fun feed(bytes: ByteArray): List<ByteArray> {
        buf += bytes
        val out = mutableListOf<ByteArray>()
        while (true) {
            val start = headerAt(buf) ?: break
            if (start > 0) buf = buf.copyOfRange(start, buf.size)
            if (buf.size < 3) break
            val len = buf[2].toInt() and 0xFF
            if (len < 8) {
                buf = buf.copyOfRange(1, buf.size)
                continue
            }
            if (buf.size < len) break
            out += buf.copyOfRange(0, len)
            buf = buf.copyOfRange(len, buf.size)
        }
        return out
    }

    private fun headerAt(b: ByteArray): Int? {
        for (i in b.indices) {
            if ((b[i].toInt() and 0xFF) == 0xFF && i + 1 < b.size && (b[i + 1].toInt() and 0xFF) == 0x01) return i
        }
        return null
    }
}
