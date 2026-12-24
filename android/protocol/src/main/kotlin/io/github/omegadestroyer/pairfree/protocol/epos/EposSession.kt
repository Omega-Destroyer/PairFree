package io.github.omegadestroyer.pairfree.protocol.epos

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

/** A read: what it asks ([key] with [params]), the id its answer is kept under, the model features that ask it and how many numbers the answer holds. */
internal class EposRead(val id: String, val key: Int, val features: List<String>, val words: Int, val params: IntArray)

/** One battery the level-and-state answer lists: the kind of thing it is, the state the app reads as charging and the level. */
internal class EposBattery(val type: Int, val state: Int, val percent: Int?)

/**
 * EPOS' headsets and earbuds as EPOS Connect 2.5.0 talks to them (docs/epos/PROTOCOL.md): one command at a time over the serial port, the answer carrying the
 * header of the request. A row shows once the headset has answered the read behind it. [model] is the product from the app's list, whose features say what is
 * read; a product the list does not hold is asked everything. [allowed] is a closed list: the reads, and each write with the values the app writes. The app's
 * factory reset, pairing list, firmware update and serial number commands are never built. Not tried on any device.
 */
public class EposSession(public val model: EposModel?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 1_500L, gapMs = 40L)

    private val parser = EposParser()
    private val features: Set<String> = model?.features ?: GENERIC
    private val reads: List<EposRead> = READS.filter { r -> r.features.any { it in features } }

    /** The last answer to each read, as the numbers it held. */
    private val values: MutableMap<String, IntArray> = LinkedHashMap()

    /** The last answer to each read as bytes, for the device report. */
    public val answered: MutableMap<String, ByteArray> = LinkedHashMap()

    /** How many bytes came in. */
    public var received: Int = 0
        private set

    public var firmware: String? = null
        private set

    /** The read that is out now, so two reads of one command (the call settings) can be told apart. */
    private var pending: EposRead? = null
    private val readBacks = ArrayList<ByteArray>()

    private fun has(feature: String) = feature in features

    private fun frame(read: EposRead) = EposFrame.of(read.key, *read.params)

    override fun start(): List<ByteArray> = reads.map { frame(it) }

    /** The battery, and what a headset's own switch or buttons can change. */
    override fun poll(): List<ByteArray> = reads.filter { it.id in POLLED && (it.id in BATTERY || values.containsKey(it.id)) }.map { frame(it) }

    override fun bytes(message: ByteArray): ByteArray {
        pending = READS.firstOrNull { frame(it).contentEquals(message) }
        return message
    }

    private fun sent(message: ByteArray): Pair<Int, ByteArray>? {
        val body = EposParser().feed(message).singleOrNull() ?: return null
        return EposFrame.split(body, ALLOWED.keys)
    }

    override fun allowed(message: ByteArray): Boolean {
        val (key, payload) = sent(message) ?: return false
        if (payload.size % 2 != 0 || key in EposNeverSend.KEYS) return false
        return ALLOWED.getValue(key)(EposFrame.words(payload))
    }

    override fun answers(sent: ByteArray, got: Any): Boolean = sent(sent)?.first == got

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        var changed = false
        val keys = mutableListOf<Any>()
        for (body in parser.feed(bytes)) guarded {
            val (key, payload) = EposFrame.split(body, ALLOWED.keys) ?: return@guarded
            keys.add(key)
            val out = pending
            val read = if (out != null && out.key == key) out else READS.filter { it.key == key }.singleOrNull()
            // A write's acknowledgement, or a message no read asked for, carries nothing to keep: the read after the write says what holds.
            if (read == null) return@guarded
            val words = EposFrame.words(payload)
            if (words.size < read.words) return@guarded
            if (out === read) pending = null
            answered[read.id] = payload
            if (values[read.id]?.contentEquals(words) != true) {
                values[read.id] = words
                refresh()
                changed = true
            }
        }
        return Fed(changed, keys)
    }

    private fun value(id: String, at: Int = 0): Int? = values[id]?.getOrNull(at)

    private fun number(command: Command, value: Int) {
        current = current.copy(values = current.values + (command to Value.Number(value)))
    }

    private fun refresh() {
        value("percent")?.takeIf { it in 0..100 }?.let { number(Command.BATTERY_LEFT, it) }
        for (unit in batteries()) {
            val percent = unit.percent ?: continue
            val command = when (unit.type) {
                UNIT_HEADSET, UNIT_LEFT -> Command.BATTERY_LEFT
                UNIT_RIGHT -> Command.BATTERY_RIGHT
                UNIT_CASE -> Command.BATTERY_CASE
                else -> continue
            }
            number(command, percent)
        }
        values["firmware"]?.let { v ->
            firmware = v.take(3).joinToString(".")
            current = current.copy(values = current.values + (Command.FIRMWARE_VERSION to Value.Text("${model?.identifier ?: "EPOS"}_$firmware")))
        }
        if (has("anc_modes")) value("mode")?.takeIf { it in 0..2 }?.let { number(Command.ANC_MODE, it) }
        if (has("noise_switch")) value("noise")?.let { number(Command.ANC_MODE, if (it == 0) 0 else 1) }
        val modes = when {
            has("anc_modes") && value("mode") != null -> listOf(0, 1, 2)
            has("noise_switch") && value("noise") != null -> listOf(0, 1)
            else -> null
        }
        current = current.copy(noiseModeValues = modes)
    }

    /** The level-and-state answer: a count, then four batteries of four numbers each (type, state, level, one the app does not use). */
    internal fun batteries(): List<EposBattery> {
        val v = values["units"] ?: return emptyList()
        if (v.size < 17) return emptyList()
        return (0 until 4).map { i -> EposBattery(v[1 + i * 4], v[2 + i * 4], v[3 + i * 4].takeIf { it in 0..100 }) }.filter { it.type != 0 }
    }

    /** "charging", "full" or "no"; null while the headset has not said. */
    private fun charging(): String? {
        value("charging")?.let { s ->
            return when (s) {
                1, 2, 3, 6, 7 -> "charging"
                5 -> "full"
                0 -> "no"
                else -> null
            }
        }
        val units = batteries()
        if (units.isEmpty()) return null
        return when {
            units.any { it.state in CHARGING_STATES } -> "charging"
            units.all { it.state == STATE_FULL } -> "full"
            else -> "no"
        }
    }

    // Rows -----------------------------------------------------------------------------------------------------------------------------------

    private fun toggle(id: String, key: String, on: Int = 1): Setting.Toggle? = value(id)?.let { Setting.Toggle(key, it == on) }

    private fun choice(key: String, raw: Int?, options: List<Pair<Int, String>>): Setting.Choice? {
        if (raw == null) return null
        return Setting.Choice(key, options.firstOrNull { it.first == raw }?.second, options.map { it.second })
    }

    private fun promptOptions(): List<Pair<Int, String>> = when {
        has("prompts_dnd") -> PROMPTS_DND
        has("prompts_voice_tone") -> PROMPTS_VOICE_TONE
        else -> PROMPTS_FULL
    }

    private fun languageOptions(): List<Pair<Int, String>> = if (has("language_more")) LANGUAGES else LANGUAGES.take(3)

    private fun autoOffRow(): Setting? {
        val status = value("auto_off") ?: return null
        val shown = if (status == 0) 0 else value("auto_off_minutes") ?: return null
        val options = if (shown == 30) listOf(0, 30, 60, 120, 360) else listOf(0, 60, 120, 360)
        return choice(KEY_AUTO_OFF, shown, options.map { it to (if (it == 0) "off" else "m$it") })
    }

    private fun noiseRows(): List<Setting> = buildList {
        if (has("noise_state")) {
            value("noise")?.let { v -> NOISE_STATES.firstOrNull { it.first == v }?.let { add(Setting.Information(KEY_NOISE_STATE, it.second)) } }
        }
        if (has("noise_state") || has("noise_switch")) {
            value("noise_level")?.let { add(Setting.Level(KEY_NOISE_LEVEL, it.coerceIn(0, NOISE_LEVEL_MAX), 0, NOISE_LEVEL_MAX, enabled = value("noise") == ADAPTIVE)) }
        }
        // As the app's screen: the level and the adaptive switch while noise cancelling is on (the level only with adaptive off), the TalkThrough rows in TalkThrough.
        val mode = value("mode")
        if (has("anc_level") && (mode == null || mode == MODE_ANC)) {
            toggle("adaptive", KEY_ADAPTIVE)?.let { add(it) }
            if (value("adaptive") != 1) choice(KEY_ANC_LEVEL, value("anc_level"), LEVELS)?.let { add(it) }
        }
        if (mode == null || mode == MODE_TALKTHROUGH) {
            if (has("ht_level")) choice(KEY_HT_LEVEL, value("ht_level"), LEVELS)?.let { add(it) }
            if (has("ht_in_call")) value("ht_in_call")?.takeIf { it == 0 || it == 1 }?.let { add(Setting.Toggle(KEY_HT_IN_CALL, it == 1)) }
        }
    }

    private fun soundRows(): List<Setting> = buildList {
        if (has("preset")) choice(KEY_PRESET, value("preset"), PRESETS)?.let { add(it) }
        if (has("preset_e1")) choice(KEY_PRESET_E1, value("preset"), PRESETS_E1)?.let { add(it) }
        // The director preset has four more settings; the app shows them on its adjustments page.
        if (has("director") && value("preset") == PRESET_DIRECTOR) {
            choice(KEY_BOOST, value("boost"), BOOSTS)?.let { add(it) }
            choice(KEY_SPATIAL, value("spatial"), SPATIAL)?.let { add(it) }
            choice(KEY_REVERB, value("reverb"), REVERB)?.let { add(it) }
            toggle("dlc", KEY_DLC)?.let { add(it) }
        }
        // 32768: the app greys the slider ("voice feedback in ambient mode cannot be adjusted") and shows it full.
        value("sidetone")?.let { raw ->
            add(Setting.Level(KEY_SIDETONE, if (raw == SIDETONE_FIXED) 100 else percentOf(raw), 0, 100, enabled = raw != SIDETONE_FIXED))
        }
        toggle("call_enhancement", KEY_CALL_ENHANCEMENT)?.let { add(it) }
        toggle("speech_clarity", KEY_SPEECH_CLARITY)?.let { add(it) }
        toggle("normalizer", KEY_NORMALIZER)?.let { add(it) }
        // The limiter's read holds two numbers; the second is the mode.
        choice(KEY_LIMITER, value("limiter", 1), LIMITERS)?.let { add(it) }
        choice(KEY_MEDIA_MODE, value("media_mode"), MEDIA_MODES)?.let { add(it) }
    }

    private fun promptRows(): List<Setting> = buildList {
        choice(KEY_PROMPTS, value("prompts"), promptOptions())?.let { add(it) }
        choice(KEY_LANGUAGE, value("language"), languageOptions())?.let { add(it) }
        // "No prompts during calls" is on when the headset says it plays none (0).
        toggle("sounds_in_calls", KEY_NO_PROMPTS_IN_CALLS, on = 0)?.let { add(it) }
        toggle("range_warning", KEY_RANGE_WARNING)?.let { add(it) }
        toggle("talk_muted", KEY_TALK_MUTED)?.let { add(it) }
        choice(KEY_BUSY_LIGHT, value("busy_light"), BUSY_LIGHT)?.let { add(it) }
    }

    private fun controlRows(): List<Setting> = buildList {
        toggle("answer_boom", KEY_ANSWER_BOOM)?.let { add(it) }
        toggle("mute_boom", KEY_MUTE_BOOM)?.let { add(it) }
        toggle("answer_wear", KEY_ANSWER_WEAR)?.let { add(it) }
        toggle("mute_wear", KEY_MUTE_WEAR)?.let { add(it) }
        toggle("smart_pause", KEY_SMART_PAUSE)?.let { add(it) }
    }

    private fun deviceRows(): List<Setting> = buildList {
        charging()?.let { add(Setting.Information(KEY_CHARGING, it)) }
        autoOffRow()?.let { add(it) }
        toggle("multipoint", KEY_MULTIPOINT)?.let { add(it) }
        toggle("assistant", KEY_ASSISTANT, on = ASSISTANT_ON)?.let { add(it) }
        choice(KEY_BOOM_SIDE, value("boom_side"), BOOM_SIDES)?.let { add(it) }
        value("device_state")?.takeIf { it in 1 until DEVICE_STATES.size }?.let { add(Setting.Information(KEY_DEVICE_STATE, DEVICE_STATES[it])) }
    }

    override val groups: List<SettingGroup>
        get() = buildList {
            fun group(key: String, tab: SettingTab, rows: List<Setting>) {
                if (rows.isNotEmpty()) add(SettingGroup(key, tab, rows))
            }
            group(GROUP_NOISE, SettingTab.HOME, noiseRows())
            group(GROUP_SOUND, SettingTab.SOUND, soundRows())
            group(GROUP_CALLS, SettingTab.CONTROLS, controlRows())
            group(GROUP_PROMPTS, SettingTab.DEVICE, promptRows())
            group(GROUP_DEVICE, SettingTab.DEVICE, deviceRows())
        }

    // Changes --------------------------------------------------------------------------------------------------------------------------------

    /** The write, then the read that says what holds; [kept] is what the screens show until then. */
    private fun write(id: String, kept: IntArray, key: Int, vararg params: Int): List<ByteArray> {
        values[id] = kept
        refresh()
        READS.firstOrNull { it.id == id }?.let { readBacks.add(frame(it)) }
        return listOf(EposFrame.of(key, *params))
    }

    private fun single(id: String, key: Int, v: Int): List<ByteArray>? = if (values[id] == null) null else write(id, intArrayOf(v), key, v)

    override fun takeReadBacks(): List<ByteArray> = readBacks.toList().also { readBacks.clear() }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE) return null
        if (has("anc_modes") && values["mode"] != null && value in 0..2) return write("mode", intArrayOf(value), EposCommands.ANC_SET_MODE_EX, value)
        if (has("noise_switch") && values["noise"] != null && value in 0..1) return write("noise", intArrayOf(value), EposCommands.SET_ADAPTIVE_NOISE_CANCELATION_STATE, value)
        return null
    }

    override fun change(change: SettingChange): List<ByteArray>? = when (change) {
        is SettingChange.Toggle -> toggleChange(change.key, change.on)
        is SettingChange.Choice -> choiceChange(change.key, change.option)
        is SettingChange.Level -> levelChange(change.key, change.value)
        else -> null
    }

    private fun flag(on: Boolean) = if (on) 1 else 0

    private fun toggleChange(key: String, on: Boolean): List<ByteArray>? = when (key) {
        KEY_ADAPTIVE -> single("adaptive", EposCommands.ENABLE_DISABLE_ADAPTIVE_ANC, flag(on))
        KEY_HT_IN_CALL -> single("ht_in_call", EposCommands.DISABLE_HEAR_THROUGH_IN_CALL, flag(on))
        KEY_DLC -> if (values["dlc"] == null || value("preset") != PRESET_DIRECTOR) null else write("dlc", intArrayOf(flag(on)), EposCommands.SET_DLC, DIRECTOR_INDEX, flag(on))
        KEY_CALL_ENHANCEMENT -> single("call_enhancement", EposCommands.SET_EXTERNALISATION, flag(on))
        KEY_SPEECH_CLARITY -> single("speech_clarity", EposCommands.SET_SPEECH_ENHANCEMENT, flag(on))
        KEY_NORMALIZER -> single("normalizer", EposCommands.ENABLE_DISABLE_NORMALIZER, flag(on))
        KEY_NO_PROMPTS_IN_CALLS -> single("sounds_in_calls", EposCommands.ENABLE_DISABLE_PRODUCT_SOUNDS_DURING_CALL, flag(!on))
        KEY_RANGE_WARNING -> single("range_warning", EposCommands.SET_PRE_LINKLOSS_NOTIFICATION_SUPPORT, flag(on))
        KEY_TALK_MUTED -> single("talk_muted", EposCommands.SET_TALK_WHILE_MUTE_LED_INDICATION, flag(on))
        KEY_ANSWER_BOOM -> call("answer_boom", EposCommands.CONFIGURE_BOOM_ARM_MMI_ACTION, BOOM_ANSWER, on)
        KEY_MUTE_BOOM -> call("mute_boom", EposCommands.CONFIGURE_BOOM_ARM_MMI_ACTION, BOOM_MUTE, on)
        KEY_ANSWER_WEAR -> call("answer_wear", EposCommands.CONFIGURE_MMI, WEAR_ANSWER, on)
        KEY_MUTE_WEAR -> call("mute_wear", EposCommands.CONFIGURE_MMI, WEAR_MUTE, on)
        KEY_SMART_PAUSE -> call("smart_pause", EposCommands.CONFIGURE_MMI, WEAR_MUSIC, on)
        KEY_MULTIPOINT -> single("multipoint", EposCommands.SET_MULTIPOINT_CONNECTION_IN_SCO, flag(on))
        KEY_ASSISTANT -> single("assistant", EposCommands.SET_VOICE_ASSISTANT_MODE, if (on) ASSISTANT_ON else 0)
        else -> null
    }

    /** A call or wear switch: the app writes its kind and on or off. */
    private fun call(id: String, key: Int, kind: Int, on: Boolean): List<ByteArray>? = if (values[id] == null) null else write(id, intArrayOf(flag(on)), key, kind, flag(on))

    private fun choiceChange(key: String, option: String): List<ByteArray>? {
        fun from(options: List<Pair<Int, String>>): Int? = options.firstOrNull { it.second == option }?.first
        fun pick(id: String, command: Int, options: List<Pair<Int, String>>): List<ByteArray>? = from(options)?.let { single(id, command, it) }
        fun director(id: String, command: Int, options: List<Pair<Int, String>>): List<ByteArray>? {
            val v = from(options) ?: return null
            if (values[id] == null || value("preset") != PRESET_DIRECTOR) return null
            return write(id, intArrayOf(v), command, DIRECTOR_INDEX, v)
        }
        return when (key) {
            KEY_ANC_LEVEL -> pick("anc_level", EposCommands.ANC_SET_ADJUSTABLE_ANC_LEVEL, LEVELS)
            KEY_HT_LEVEL -> pick("ht_level", EposCommands.SET_ADJUSTABLE_HEAR_THROUGH_LEVEL, LEVELS)
            KEY_PRESET -> pick("preset", EposCommands.SET_PRESET, PRESETS)
            KEY_PRESET_E1 -> pick("preset", EposCommands.SET_PRESET, PRESETS_E1)
            KEY_BOOST -> director("boost", EposCommands.SET_EQ_MODE, BOOSTS)
            KEY_SPATIAL -> director("spatial", EposCommands.SET_VIRTUAL_SPEAKER_POSITION, SPATIAL)
            KEY_REVERB -> director("reverb", EposCommands.SET_REVERB, REVERB)
            KEY_LIMITER -> {
                val v = from(LIMITERS) ?: return null
                val first = value("limiter", 0) ?: return null
                write("limiter", intArrayOf(first, v), EposCommands.SET_VOLUME_LIMITER, v)
            }
            KEY_MEDIA_MODE -> pick("media_mode", EposCommands.SET_INTERRUPT_MUSIC_STATE, MEDIA_MODES)
            KEY_PROMPTS -> pick("prompts", EposCommands.SET_AUDIO_PROMPTS_MODE, promptOptions())
            KEY_LANGUAGE -> pick("language", EposCommands.SET_VP_LANGUAGE, languageOptions())
            KEY_BUSY_LIGHT -> pick("busy_light", EposCommands.OUTPUT_SET_BUSY_LIGHT_CONTROL, BUSY_LIGHT)
            KEY_BOOM_SIDE -> pick("boom_side", EposCommands.SET_BOOM_ARM_PLACEMENT, BOOM_SIDES)
            KEY_AUTO_OFF -> autoOff(option)
            else -> null
        }
    }

    private fun autoOff(option: String): List<ByteArray>? {
        if (values["auto_off"] == null) return null
        if (option == "off") return write("auto_off", intArrayOf(0), EposCommands.ENABLE_DISABLE_AUTO_POWER_OFF_TIMER, 0)
        val minutes = option.removePrefix("m").toIntOrNull()?.takeIf { it in AUTO_OFF_MINUTES } ?: return null
        // The app turns the timer on, then writes its length.
        val on = write("auto_off", intArrayOf(1), EposCommands.ENABLE_DISABLE_AUTO_POWER_OFF_TIMER, 1)
        return on + write("auto_off_minutes", intArrayOf(minutes), EposCommands.SET_AUTO_POWER_OFF_TIMER_VALUE, minutes)
    }

    private fun levelChange(key: String, level: Int): List<ByteArray>? = when (key) {
        KEY_NOISE_LEVEL -> if (value("noise") != ADAPTIVE) null else single("noise_level", EposCommands.SET_ADAPTIVE_NOISE_CANCELATION_LEVEL, level.coerceIn(0, NOISE_LEVEL_MAX))
        KEY_SIDETONE -> {
            val raw = value("sidetone")
            if (raw == null || raw == SIDETONE_FIXED) null else write("sidetone", intArrayOf(rawOf(level)), EposCommands.SET_SIDE_TONE_GAIN, rawOf(level))
        }
        else -> null
    }

    public companion object {
        /** The app's gain for a slider at [percent]: `percent * 256 / 100`, 255 at the top. */
        internal fun rawOf(percent: Int): Int = if (percent >= 100) SIDETONE_MAX else percent.coerceAtLeast(0) * 256 / 100

        /** The slider's percent for a gain: the app's `raw * 100 / 256`, rounded so the slider stays where it was put. */
        internal fun percentOf(raw: Int): Int = if (raw >= SIDETONE_MAX) 100 else (raw.coerceAtLeast(0) * 100 + 128) / 256

        public const val GROUP_NOISE: String = "epos_noise"
        public const val GROUP_SOUND: String = "epos_sound"
        public const val GROUP_CALLS: String = "epos_calls"
        public const val GROUP_PROMPTS: String = "epos_alerts"
        public const val GROUP_DEVICE: String = "epos_device"

        public const val KEY_NOISE_STATE: String = "epos_noise_state"
        public const val KEY_NOISE_LEVEL: String = "epos_noise_level"
        public const val KEY_ADAPTIVE: String = "epos_adaptive"
        public const val KEY_ANC_LEVEL: String = "epos_anc_level"
        public const val KEY_HT_LEVEL: String = "epos_ht_level"
        public const val KEY_HT_IN_CALL: String = "epos_ht_in_call"
        public const val KEY_PRESET: String = "epos_preset"
        public const val KEY_PRESET_E1: String = "epos_preset_e1"
        public const val KEY_BOOST: String = "epos_boost"
        public const val KEY_SPATIAL: String = "epos_spatial"
        public const val KEY_REVERB: String = "epos_reverb"
        public const val KEY_DLC: String = "epos_dlc"
        public const val KEY_SIDETONE: String = "epos_sidetone"
        public const val KEY_CALL_ENHANCEMENT: String = "epos_call_enhancement"
        public const val KEY_SPEECH_CLARITY: String = "epos_speech_clarity"
        public const val KEY_NORMALIZER: String = "epos_normalizer"
        public const val KEY_LIMITER: String = "epos_limiter"
        public const val KEY_MEDIA_MODE: String = "epos_media_mode"
        public const val KEY_PROMPTS: String = "epos_prompts"
        public const val KEY_LANGUAGE: String = "epos_language"
        public const val KEY_NO_PROMPTS_IN_CALLS: String = "epos_no_prompts_in_calls"
        public const val KEY_RANGE_WARNING: String = "epos_range_warning"
        public const val KEY_TALK_MUTED: String = "epos_talk_muted"
        public const val KEY_BUSY_LIGHT: String = "epos_busy_light"
        public const val KEY_ANSWER_BOOM: String = "epos_answer_boom"
        public const val KEY_MUTE_BOOM: String = "epos_mute_boom"
        public const val KEY_ANSWER_WEAR: String = "epos_answer_wear"
        public const val KEY_MUTE_WEAR: String = "epos_mute_wear"
        public const val KEY_SMART_PAUSE: String = "epos_smart_pause"
        public const val KEY_CHARGING: String = "epos_charging"
        public const val KEY_AUTO_OFF: String = "epos_auto_off"
        public const val KEY_MULTIPOINT: String = "epos_multipoint"
        public const val KEY_ASSISTANT: String = "epos_assistant"
        public const val KEY_BOOM_SIDE: String = "epos_boom_side"
        public const val KEY_DEVICE_STATE: String = "epos_device_state"

        private const val ADAPTIVE = 2
        private const val MODE_ANC = 1
        private const val MODE_TALKTHROUGH = 2
        private const val NOISE_LEVEL_MAX = 7
        private const val PRESET_DIRECTOR = 4

        /** The number the app sends before a director setting's value. */
        private const val DIRECTOR_INDEX = 4
        private const val SIDETONE_MAX = 255
        private const val SIDETONE_FIXED = 32768
        private const val ASSISTANT_ON = 3
        private const val BOOM_ANSWER = 0
        private const val BOOM_MUTE = 1
        private const val WEAR_MUTE = 0
        private const val WEAR_ANSWER = 1
        private const val WEAR_MUSIC = 2

        /** The call and wear reads' second number: the app's "state" query. */
        private const val MMI_QUERY = 2

        private const val UNIT_HEADSET = 1
        private const val UNIT_LEFT = 2
        private const val UNIT_RIGHT = 3
        private const val UNIT_CASE = 4
        private const val STATE_FULL = 2
        private val CHARGING_STATES = setOf(3, 259, 515, 4099, 2051)

        private val AUTO_OFF_MINUTES = listOf(30, 60, 120, 360)

        private val NOISE_STATES = listOf(0 to "off", 1 to "on", 2 to "adaptive")
        private val LEVELS = listOf(0 to "low", 1 to "medium", 2 to "high")
        private val PRESETS = listOf(0 to "neutral", 1 to "club", 2 to "movie", 3 to "speech", 4 to "director")
        private val PRESETS_E1 = listOf(0 to "signature", 1 to "voice", 2 to "bass", 3 to "treble", 4 to "bass_treble")
        private val BOOSTS = listOf(0 to "off", 1 to "thump", 2 to "rumble", 3 to "voice_boost")
        private val SPATIAL = listOf(0 to "off", 1 to "near", 2 to "medium", 3 to "far")
        private val REVERB = listOf(0 to "off", 1 to "low", 2 to "medium", 3 to "high")
        private val LIMITERS = listOf(0 to "off", 1 to "eu", 2 to "au")
        private val MEDIA_MODES = listOf(0 to "focused", 1 to "dynamic")
        private val PROMPTS_FULL = listOf(0 to "off", 2 to "tones", 1 to "voice")
        private val PROMPTS_VOICE_TONE = listOf(1 to "voice", 2 to "tones")
        private val PROMPTS_DND = listOf(5 to "dnd", 4 to "voice_and_tones")
        private val LANGUAGES = listOf(0 to "english", 1 to "german", 2 to "french", 3 to "spanish", 4 to "chinese", 5 to "japanese", 7 to "korean")
        private val BUSY_LIGHT = listOf(0 to "auto", 1 to "on", 2 to "off")
        private val BOOM_SIDES = listOf(1 to "left", 0 to "right")
        private val DEVICE_STATES = listOf("normal", "charging_only", "recovery", "busy", "old_firmware", "update_only", "limited")

        /** What a product the app's list does not hold is asked: everything but the ADAPT E1's own presets and prompts and the older ADAPT line's two-way prompt switch. */
        internal val GENERIC: Set<String> by lazy { EposModels.ALL.flatMap { it.features }.toSet() - setOf("preset_e1", "prompts_dnd", "prompts_voice_tone") }

        private fun r(id: String, key: Int, vararg features: String, words: Int = 1, params: IntArray = IntArray(0)) = EposRead(id, key, features.toList(), words, params)

        /** Every read, in the order it goes out on connecting. */
        internal val READS: List<EposRead> = listOf(
            r("percent", EposCommands.GET_BATTERY_PERCENT, "battery"),
            r("charging", EposCommands.GET_CHARGING_STATUS, "battery"),
            r("units", EposCommands.GET_LEVEL_AND_STATE, "battery_units", words = 17),
            r("firmware", EposCommands.GET_SW_VERSION, "firmware", words = 3),
            r("noise", EposCommands.GET_ADAPTIVE_NOISE_CANCELATION_STATE, "noise_state", "noise_switch"),
            r("noise_level", EposCommands.GET_ADAPTIVE_NOISE_CANCELATION_LEVEL, "noise_state", "noise_switch"),
            r("mode", EposCommands.ANC_GET_MODE_EX, "anc_modes"),
            r("adaptive", EposCommands.GET_ADAPTIVE_ANC_STATUS, "anc_level"),
            r("anc_level", EposCommands.ANC_GET_ADJUSTABLE_ANC_LEVEL, "anc_level"),
            r("ht_level", EposCommands.GET_ADJUSTABLE_HEAR_THROUGH_LEVEL, "ht_level"),
            r("ht_in_call", EposCommands.GET_DISABLE_HEAR_THROUGH_IN_CALL_STATUS, "ht_in_call"),
            r("preset", EposCommands.GET_PRESET, "preset", "preset_e1"),
            r("boost", EposCommands.GET_EQ_MODE, "director", params = intArrayOf(DIRECTOR_INDEX)),
            r("spatial", EposCommands.GET_VIRTUAL_SPEAKER_POSITION, "director", params = intArrayOf(DIRECTOR_INDEX)),
            r("reverb", EposCommands.GET_REVERB, "director", params = intArrayOf(DIRECTOR_INDEX)),
            r("dlc", EposCommands.GET_DLC, "director", params = intArrayOf(DIRECTOR_INDEX)),
            r("sidetone", EposCommands.GET_SIDE_TONE_GAIN, "sidetone"),
            r("call_enhancement", EposCommands.GET_EXTERNALISATION, "call_enhancement"),
            r("speech_clarity", EposCommands.GET_SPEECH_ENHANCEMENT, "speech_clarity"),
            r("normalizer", EposCommands.GET_NORMALIZER, "normalizer"),
            r("limiter", EposCommands.GET_VOLUME_LIMITER, "limiter", words = 2),
            r("media_mode", EposCommands.GET_INTERRUPT_MUSIC_STATE, "media_mode"),
            r("prompts", EposCommands.GET_AUDIO_PROMPTS_MODE, "prompts_full", "prompts_voice_tone", "prompts_dnd"),
            r("language", EposCommands.GET_VP_LANGUAGE, "language"),
            r("sounds_in_calls", EposCommands.GET_PRODUCT_SOUNDS_DURING_CALL_STATUS, "sounds_in_calls"),
            r("range_warning", EposCommands.GET_PRE_LINKLOSS_NOTIFICATION_SUPPORT, "range_warning"),
            r("talk_muted", EposCommands.GET_TALK_WHILE_MUTE_LED_INDICATION, "talk_muted"),
            r("busy_light", EposCommands.OUTPUT_GET_BUSY_LIGHT_CONTROL, "busy_light"),
            r("answer_boom", EposCommands.GET_BOOM_ARM_MMI_ACTION_STATE, "call_boom", params = intArrayOf(BOOM_ANSWER)),
            r("mute_boom", EposCommands.GET_BOOM_ARM_MMI_ACTION_STATE, "call_boom", params = intArrayOf(BOOM_MUTE)),
            r("answer_wear", EposCommands.CONFIGURE_MMI, "call_wear", params = intArrayOf(WEAR_ANSWER, MMI_QUERY)),
            r("mute_wear", EposCommands.CONFIGURE_MMI, "call_wear", params = intArrayOf(WEAR_MUTE, MMI_QUERY)),
            r("smart_pause", EposCommands.CONFIGURE_MMI, "smart_pause", params = intArrayOf(WEAR_MUSIC, MMI_QUERY)),
            r("boom_side", EposCommands.GET_BOOM_ARM_PLACEMENT, "boom_side"),
            r("multipoint", EposCommands.GET_MULTIPOINT_CONNECTION_IN_SCO, "multipoint"),
            r("assistant", EposCommands.GET_VOICE_ASSISTANT_MODE, "voice_assistant"),
            r("auto_off", EposCommands.GET_AUTO_POWER_OFF_TIMER_STATUS, "auto_off"),
            r("auto_off_minutes", EposCommands.GET_AUTO_POWER_OFF_TIMER_VALUE, "auto_off"),
            r("device_state", EposCommands.GET_DEVICE_STATE, "device_state"),
        )

        private val BATTERY = setOf("percent", "charging", "units")
        private val POLLED = BATTERY + setOf("noise", "mode")

        private fun one(p: IntArray, range: IntRange) = p.size == 1 && p[0] in range
        private fun two(p: IntArray, first: IntRange, second: IntRange) = p.size == 2 && p[0] in first && p[1] in second

        /** Everything that may go out, with the values each may carry. */
        private val ALLOWED: Map<Int, (IntArray) -> Boolean> = buildMap<Int, (IntArray) -> Boolean> {
            for (read in READS) if (read.params.isEmpty()) put(read.key) { it.isEmpty() }
            val director = DIRECTOR_INDEX..DIRECTOR_INDEX
            put(EposCommands.GET_EQ_MODE) { one(it, director) }
            put(EposCommands.GET_VIRTUAL_SPEAKER_POSITION) { one(it, director) }
            put(EposCommands.GET_REVERB) { one(it, director) }
            put(EposCommands.GET_DLC) { one(it, director) }
            put(EposCommands.GET_BOOM_ARM_MMI_ACTION_STATE) { one(it, BOOM_ANSWER..BOOM_MUTE) }
            // The wear switches are read with the value 2 and written with 0 or 1.
            put(EposCommands.CONFIGURE_MMI) { two(it, WEAR_MUTE..WEAR_MUSIC, 0..MMI_QUERY) }
            put(EposCommands.CONFIGURE_BOOM_ARM_MMI_ACTION) { two(it, BOOM_ANSWER..BOOM_MUTE, 0..1) }
            put(EposCommands.SET_ADAPTIVE_NOISE_CANCELATION_STATE) { one(it, 0..1) }
            put(EposCommands.SET_ADAPTIVE_NOISE_CANCELATION_LEVEL) { one(it, 0..NOISE_LEVEL_MAX) }
            put(EposCommands.ANC_SET_MODE_EX) { one(it, 0..2) }
            put(EposCommands.ANC_SET_ADJUSTABLE_ANC_LEVEL) { one(it, 0..2) }
            put(EposCommands.SET_ADJUSTABLE_HEAR_THROUGH_LEVEL) { one(it, 0..2) }
            put(EposCommands.ENABLE_DISABLE_ADAPTIVE_ANC) { one(it, 0..1) }
            put(EposCommands.DISABLE_HEAR_THROUGH_IN_CALL) { one(it, 0..1) }
            put(EposCommands.SET_PRESET) { one(it, 0..PRESET_DIRECTOR) }
            put(EposCommands.SET_EQ_MODE) { two(it, director, 0..3) }
            put(EposCommands.SET_VIRTUAL_SPEAKER_POSITION) { two(it, director, 0..3) }
            put(EposCommands.SET_REVERB) { two(it, director, 0..3) }
            put(EposCommands.SET_DLC) { two(it, director, 0..1) }
            put(EposCommands.SET_SIDE_TONE_GAIN) { one(it, 0..SIDETONE_MAX) }
            put(EposCommands.SET_EXTERNALISATION) { one(it, 0..1) }
            put(EposCommands.SET_VOLUME_LIMITER) { one(it, 0..2) }
            put(EposCommands.ENABLE_DISABLE_NORMALIZER) { one(it, 0..1) }
            put(EposCommands.SET_SPEECH_ENHANCEMENT) { one(it, 0..1) }
            put(EposCommands.SET_INTERRUPT_MUSIC_STATE) { one(it, 0..1) }
            put(EposCommands.SET_AUDIO_PROMPTS_MODE) { p -> one(p, 0..5) && p[0] != 3 }
            put(EposCommands.SET_VP_LANGUAGE) { p -> one(p, 0..7) && p[0] != 6 }
            put(EposCommands.ENABLE_DISABLE_PRODUCT_SOUNDS_DURING_CALL) { one(it, 0..1) }
            put(EposCommands.SET_PRE_LINKLOSS_NOTIFICATION_SUPPORT) { one(it, 0..1) }
            put(EposCommands.SET_TALK_WHILE_MUTE_LED_INDICATION) { one(it, 0..1) }
            put(EposCommands.OUTPUT_SET_BUSY_LIGHT_CONTROL) { one(it, 0..2) }
            put(EposCommands.SET_BOOM_ARM_PLACEMENT) { one(it, 0..1) }
            put(EposCommands.SET_MULTIPOINT_CONNECTION_IN_SCO) { one(it, 0..1) }
            put(EposCommands.SET_VOICE_ASSISTANT_MODE) { p -> p.size == 1 && (p[0] == 0 || p[0] == ASSISTANT_ON) }
            put(EposCommands.ENABLE_DISABLE_AUTO_POWER_OFF_TIMER) { one(it, 0..1) }
            put(EposCommands.SET_AUTO_POWER_OFF_TIMER_VALUE) { p -> p.size == 1 && p[0] in AUTO_OFF_MINUTES }
        }
    }
}
