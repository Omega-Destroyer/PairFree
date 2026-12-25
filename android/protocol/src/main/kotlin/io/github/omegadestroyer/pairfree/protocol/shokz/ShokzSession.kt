package io.github.omegadestroyer.pairfree.protocol.shokz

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

/** The keys of Shokz's own rows (data/shokz/rows.json names them all). */
public object ShokzKeys {
    public const val MULTIPOINT: String = "shokz_multipoint"
    public const val START_PAIRING: String = "shokz_start_pairing"
    public const val PAIRED_DEVICES: String = "shokz_paired_devices"
    public const val COMPUTER_PRIORITY: String = "shokz_computer_priority"
    public const val PROMPT_LANGUAGE: String = "shokz_prompt_language"
    public const val PROMPT_VOLUME: String = "shokz_prompt_volume"
    public const val PROMPT_TYPE: String = "shokz_prompt_type"
    public const val BUTTON_SOUNDS: String = "shokz_button_sounds"
    public const val DOLBY: String = "shokz_dolby"
    public const val DOLBY_MODE: String = "shokz_dolby_mode"
    public const val HEAD_TRACKING: String = "shokz_head_tracking"
    public const val NOISE_REDUCTION: String = "shokz_noise_reduction"
    public const val NOISE_REDUCTION_DEPTH: String = "shokz_noise_reduction_depth"
    public const val LATENCY_MODE: String = "shokz_latency_mode"
    public const val WEAR_DETECTION: String = "shokz_wear_detection"
    public const val INTERCHANGEABLE_LR: String = "shokz_interchangeable_lr"
    public const val DROP_ALERT: String = "shokz_drop_alert"
    public const val SINGLE_EAR_STEREO: String = "shokz_single_ear_stereo"
    public const val CALL_MIC_NOISE_REDUCTION: String = "shokz_call_mic_noise_reduction"
    public const val TOUCH_SENSITIVITY: String = "shokz_touch_sensitivity"
    public const val PRESS_SENSITIVITY_LEFT: String = "shokz_press_sensitivity_left"
    public const val PRESS_SENSITIVITY_RIGHT: String = "shokz_press_sensitivity_right"
    public const val LARGE_TOUCH_AREA: String = "shokz_large_touch_area"
    public const val MISTOUCH_PREVENTION: String = "shokz_mistouch_prevention"
    public const val CONTINUOUS_VOLUME: String = "shokz_continuous_volume"
    public const val CLASSIC_BUTTON: String = "shokz_classic_button"
    public const val BUSY_LIGHT: String = "shokz_busy_light"
    public const val FOCUS_MODE: String = "shokz_focus_mode"
    public const val MUTE_REMINDER: String = "shokz_mute_reminder"
    public const val LIFT_TO_MUTE: String = "shokz_lift_to_mute"
    public const val MIC_NOISE_REDUCTION_MODE: String = "shokz_mic_noise_reduction_mode"
    public const val RING_TYPE: String = "shokz_ring_type"
    public const val RING_VOLUME: String = "shokz_ring_volume"
    public const val RING_PREVIEW: String = "shokz_ring_preview"
    public const val VOLUME_DIAL_DIRECTION: String = "shokz_volume_dial_direction"
    public const val AUTO_POWER_OFF: String = "shokz_auto_power_off"
    public const val PTT_COMPANY: String = "shokz_ptt_company"
    public const val INSTANT_PAIRING: String = "shokz_instant_pairing"
    public const val FIND_LEFT: String = "shokz_find_left"
    public const val FIND_RIGHT: String = "shokz_find_right"
    public const val METRONOME_ON: String = "shokz_metronome_on"
    public const val METRONOME_SPEED: String = "shokz_metronome_speed"
    public const val METRONOME_VOLUME: String = "shokz_metronome_volume"
    public const val SOURCE_MODE: String = "shokz_source_mode"
    public const val PLAYBACK_ORDER: String = "shokz_playback_order"
    public const val SWIM_KEY_MODE: String = "shokz_swim_key_mode"
    public const val DIVING_MODE: String = "shokz_diving_mode"
    public const val SMART_ALGORITHM: String = "shokz_smart_algorithm"
    public const val VOLUME: String = "shokz_volume"
    public const val RENAME: String = "shokz_rename"

    public fun buttonKey(slot: String): String = "shokz_key_$slot"
    public fun buttonKey(side: String, slot: String): String = "shokz_key_${side}_$slot"
}

private enum class FieldKind { TOGGLE, TOGGLE_INVERT, LEVEL, CHOICE }

private class Field(
    val cmdId: String,
    val key: String,
    val kind: FieldKind,
    val readIndex: Int = 1,
    val min: Int = 0,
    val max: Int = 1,
    val options: List<String> = emptyList(),
    val codes: List<Int>? = null,
)

/**
 * Shokz's TLV conversation (family A; data/shokz/research/FINDINGS.md, docs/shokz/PROTOCOL.md): classic RFCOMM, [ShokzFrame]'s header
 * and CRC, one GET per setting on connecting and whatever the earbuds report unasked after. A row appears only once its GET has
 * answered, so an unlisted or older model shows only what it actually has. The equalizer is [BandEq]: named presets, each a fixed
 * curve ([ShokzCatalog]), plus one editable custom curve (the app's "Custom 1" slot; "Custom 2" is a second slot the shared
 * equalizer screen has no room for, so it stays out: docs/shokz/PROTOCOL.md).
 *
 * Never sent: the ids on FINDINGS.md's NEVER_SEND list (factory reset, firmware and Wi-Fi OTA traffic, the encrypted update
 * handshake, the reconnect-as-reboot command, format). Not tried on any device; FEF0 is the one UUID two users' reports agree on
 * for the OpenRun Pro 2 (issues #217, #488).
 */
public class ShokzSession(public val model: ShokzModel?) : SessionTalk<ByteArray>(), BandEq {
    private val info: ShokzCatalog.Info? = ShokzCatalog.of(model?.name)

    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 100L, pollMs = 30_000L)

    private val rows = LinkedHashMap<String, Setting>()
    private val answered = LinkedHashMap<String, ByteArray>()
    private var pending = ByteArray(0)

    /** Which [Field] last answered a key: two commands can share a key (the OpenMeet and OpenMeet2 mute reminder), and only the one these earbuds actually answered must be written back. */
    private val keyField = HashMap<String, Field>()

    /** Bytes received, for the device report. */
    public var received: Int = 0
        private set

    // ---- the equalizer -------------------------------------------------------------------------------------------------------

    private var eqMode: Int? = null
    private var eqGains: List<Int>? = null
    private var eqKnown: Boolean = false
    private var pressSensLeft = 0
    private var pressSensRight = 0
    private var finding: String? = null

    override val eqBandsHz: List<Int> get() = if ((info?.eqBands ?: 5) == 10) TEN_BAND_HZ else FIVE_BAND_HZ
    override val eqRangeDb: Int = 5
    override val eqPresetNames: List<String> get() = info?.eqPresets.orEmpty().map { it.name }
    override val eqPresetGains: Map<String, List<Double>> get() = info?.eqPresets.orEmpty().associate { it.name to it.gains.map(Int::toDouble) }
    override val eqConfirmed: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqReport: BandEqReport? get() = if (eqKnown) BandEqReport(presetNameFor(eqMode), eqGains) else null
    override val eq: Any? get() = eqReport

    private fun presetNameFor(mode: Int?): String? = info?.eqPresets.orEmpty().firstOrNull { it.mode == mode }?.name

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val preset = info?.eqPresets.orEmpty().firstOrNull { it.name == name } ?: return null
        eqMode = preset.mode
        eqGains = preset.gains
        eqKnown = true
        return listOf(eqWrite(preset.mode, preset.gains)) + listOf(ShokzFrame.getFrame(cmd(ShokzCommands.EQ).get))
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        val bands = info?.eqBands ?: 5
        if (gains.size != bands) return null
        eqMode = ShokzCatalog.MODE_CUSTOM_1
        eqGains = gains
        eqKnown = true
        val write = if (bands == 10) ShokzFrame.setFrame(cmd(ShokzCommands.EQ_CUSTOM).set!!, customEqValue(ShokzCatalog.MODE_CUSTOM_1, gains, 12))
        else ShokzFrame.setFrame(cmd(ShokzCommands.EQ_CUSTOM).set!!, customEqValue(ShokzCatalog.MODE_CUSTOM_1, gains, 8))
        return listOf(write, ShokzFrame.getFrame(cmd(ShokzCommands.EQ_CUSTOM).get))
    }

    private fun customEqValue(mode: Int, gains: List<Int>, total: Int): ByteArray {
        val out = ByteArray(total)
        out[0] = mode.toByte()
        out[1] = gains.size.toByte()
        for (i in gains.indices) out[2 + i] = gains[i].coerceIn(-128, 127).toByte()
        return out
    }

    private fun eqWrite(mode: Int, gains: List<Int>): ByteArray {
        val value = ByteArray(8)
        value[0] = mode.toByte()
        for (i in 0 until minOf(5, gains.size)) value[1 + i] = gains[i].coerceIn(-128, 127).toByte()
        return ShokzFrame.setFrame(cmd(ShokzCommands.EQ).set!!, value)
    }

    // ---- connecting ------------------------------------------------------------------------------------------------------------

    override fun start(): List<ByteArray> {
        val gets = ArrayList<String>()
        gets += listOf(
            ShokzCommands.FIRMWARE, ShokzCommands.BATTERY, ShokzCommands.CASE_BATTERY, ShokzCommands.CONNECTED, ShokzCommands.MULTIPOINT, ShokzCommands.PAIRED_LIST,
            ShokzCommands.EQ, ShokzCommands.EQ_CUSTOM, ShokzCommands.VOLUME, ShokzCommands.PRESS_SENSITIVITY, ShokzCommands.AUTO_POWER_OFF, ShokzCommands.PTT_COMPANY,
            ShokzCommands.PROMPT_TYPE, ShokzCommands.RENAME,
        )
        for (f in FIELDS) gets += f.cmdId
        for (s in info?.pairedButtons.orEmpty()) gets += ShokzCommands.KEY_CUSTOM
        for (s in info?.perEarButtons.orEmpty()) gets += ShokzCommands.KEY_CUSTOM
        if (info?.swimShortcuts == true) gets += ShokzCommands.SWIM_KEY_MODE
        return gets.distinct().map { ShokzFrame.getFrame(cmd(it).get) }
    }

    override fun poll(): List<ByteArray> = listOf(ShokzFrame.getFrame(cmd(ShokzCommands.BATTERY).get), ShokzFrame.getFrame(cmd(ShokzCommands.CASE_BATTERY).get))

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String = message.hexLine()

    override val groups: List<SettingGroup>
        get() {
            val out = ArrayList<SettingGroup>()
            fun group(key: String, tab: SettingTab, keys: List<String>) {
                val held = keys.mapNotNull { rows[it] }
                if (held.isNotEmpty()) out.add(SettingGroup(key, tab, held))
            }
            group("shokz_noise", SettingTab.HOME, listOf(ShokzKeys.NOISE_REDUCTION, ShokzKeys.NOISE_REDUCTION_DEPTH))
            group(
                "shokz_sound", SettingTab.SOUND,
                listOf(
                    ShokzKeys.VOLUME, ShokzKeys.DOLBY, ShokzKeys.DOLBY_MODE, ShokzKeys.HEAD_TRACKING, ShokzKeys.LATENCY_MODE,
                    ShokzKeys.SOURCE_MODE, ShokzKeys.PLAYBACK_ORDER, ShokzKeys.DIVING_MODE, ShokzKeys.SMART_ALGORITHM,
                ),
            )
            val buttonKeys = info?.pairedButtons.orEmpty().map { ShokzKeys.buttonKey(it.key) } +
                info?.perEarButtons.orEmpty().flatMap { listOf(ShokzKeys.buttonKey("left", it.key), ShokzKeys.buttonKey("right", it.key)) } +
                listOf(ShokzKeys.PRESS_SENSITIVITY_LEFT, ShokzKeys.PRESS_SENSITIVITY_RIGHT, ShokzKeys.TOUCH_SENSITIVITY, ShokzKeys.LARGE_TOUCH_AREA, ShokzKeys.MISTOUCH_PREVENTION, ShokzKeys.CONTINUOUS_VOLUME, ShokzKeys.SWIM_KEY_MODE)
            group("shokz_buttons", SettingTab.CONTROLS, buttonKeys)
            group(
                "shokz_calls", SettingTab.DEVICE,
                listOf(ShokzKeys.BUSY_LIGHT, ShokzKeys.FOCUS_MODE, ShokzKeys.MUTE_REMINDER, ShokzKeys.LIFT_TO_MUTE, ShokzKeys.CALL_MIC_NOISE_REDUCTION, ShokzKeys.MIC_NOISE_REDUCTION_MODE, ShokzKeys.RING_TYPE, ShokzKeys.RING_VOLUME, ShokzKeys.RING_PREVIEW, ShokzKeys.VOLUME_DIAL_DIRECTION, ShokzKeys.PTT_COMPANY, ShokzKeys.INSTANT_PAIRING, ShokzKeys.COMPUTER_PRIORITY),
            )
            group(
                "shokz_general", SettingTab.DEVICE,
                listOf(
                    ShokzKeys.RENAME, ShokzKeys.MULTIPOINT, ShokzKeys.START_PAIRING, ShokzKeys.PAIRED_DEVICES, ShokzKeys.PROMPT_LANGUAGE, ShokzKeys.PROMPT_VOLUME, ShokzKeys.PROMPT_TYPE,
                    ShokzKeys.BUTTON_SOUNDS, ShokzKeys.WEAR_DETECTION, ShokzKeys.INTERCHANGEABLE_LR, ShokzKeys.DROP_ALERT, ShokzKeys.SINGLE_EAR_STEREO, ShokzKeys.CLASSIC_BUTTON,
                    ShokzKeys.AUTO_POWER_OFF, ShokzKeys.FIND_LEFT, ShokzKeys.FIND_RIGHT, ShokzKeys.METRONOME_ON, ShokzKeys.METRONOME_SPEED, ShokzKeys.METRONOME_VOLUME,
                ),
            )
            return out
        }

    // ---- reading ---------------------------------------------------------------------------------------------------------------

    override fun allowed(message: ByteArray): Boolean {
        val parsed = ShokzFrame.parse(message) ?: return false
        if (parsed.direction == ShokzFrame.SET || parsed.direction == ShokzFrame.GET) return !parsed.isReply // outgoing frames carry no reply bit
        return true
    }

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        pending += bytes
        var changed = false
        val answers = ArrayList<Any>()
        while (true) {
            val (frame, rest) = ShokzFrame.take(pending) ?: break
            pending = rest
            guarded {
                val parsed = ShokzFrame.parse(frame) ?: return@guarded
                when (parsed.direction) {
                    ShokzFrame.GET, ShokzFrame.SET -> if (parsed.isReply) {
                        answers.add(parsed.command)
                        if (takeValue(parsed.command, parsed.value)) changed = true
                    }
                    ShokzFrame.NOTIFY -> if (takeNotify(parsed.command, parsed.value)) changed = true
                }
            }
        }
        return Fed(changed, answers)
    }

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val parsed = ShokzFrame.parse(sent) ?: return false
        return got == parsed.command
    }

    private fun u8(b: ByteArray, at: Int): Int? = if (at < b.size) b[at].toInt() and 0xFF else null

    /** Dispatches a GET/SET reply by its command id. */
    private fun takeValue(command: Int, value: ByteArray): Boolean {
        var changed = false
        when (command) {
            cmd(ShokzCommands.BATTERY).get -> {
                answered["battery"] = value
                u8(value, 1)?.let { if (it in 1..100) changed = setNumber(Command.BATTERY_LEFT, pct(it)) || changed }
                u8(value, 2)?.let { if (it in 1..100) changed = setNumber(Command.BATTERY_RIGHT, pct(it)) || changed }
            }
            cmd(ShokzCommands.CASE_BATTERY).get -> {
                answered["case_battery"] = value
                u8(value, 1)?.let { if (it in 1..100) changed = setNumber(Command.BATTERY_CASE, pct(it)) || changed }
            }
            cmd(ShokzCommands.FIRMWARE).get -> {
                answered["firmware"] = value
                if (value.size > 1) changed = setText(Command.FIRMWARE_VERSION, value.copyOfRange(1, value.size).decodeToString().trim('\u0000')) || changed
            }
            cmd(ShokzCommands.MULTIPOINT).get -> {
                answered["multipoint"] = value
                u8(value, 1)?.let { changed = toggle(ShokzKeys.MULTIPOINT, it == 1) || changed }
            }
            cmd(ShokzCommands.PAIRED_LIST).get -> { answered["paired_list"] = value; changed = pairedListRow(value) || changed }
            cmd(ShokzCommands.EQ).get -> changed = takeEq(value) || changed
            cmd(ShokzCommands.EQ_CUSTOM).get -> changed = takeCustomEq(value) || changed
            cmd(ShokzCommands.PRESS_SENSITIVITY).get -> {
                u8(value, 1)?.let { pressSensLeft = it }
                u8(value, 2)?.let { pressSensRight = it }
                changed = level(ShokzKeys.PRESS_SENSITIVITY_LEFT, pressSensLeft, 0, 6) || changed
                changed = level(ShokzKeys.PRESS_SENSITIVITY_RIGHT, pressSensRight, 0, 6) || changed
            }
            cmd(ShokzCommands.KEY_CUSTOM).get -> changed = takeButtons(value) || changed
            cmd(ShokzCommands.AUTO_POWER_OFF).get -> if (value.size >= 5) {
                val minutes = (value[1].toInt() and 0xFF) or ((value[2].toInt() and 0xFF) shl 8) or ((value[3].toInt() and 0xFF) shl 16) or ((value[4].toInt() and 0xFF) shl 24)
                val i = AUTO_OFF_MINUTES.indexOf(minutes)
                if (i >= 0) changed = choice(ShokzKeys.AUTO_POWER_OFF, AUTO_OFF_OPTIONS[i], AUTO_OFF_OPTIONS) || changed
            }
            cmd(ShokzCommands.PTT_COMPANY).get -> u8(value, 1)?.let { v -> val i = PTT_CODES.indexOf(v); if (i >= 0) changed = choice(ShokzKeys.PTT_COMPANY, PTT_OPTIONS[i], PTT_OPTIONS) || changed }
            cmd(ShokzCommands.PROMPT_TYPE).get -> if (value.size >= 3) {
                val word = when { value[0].toInt() == 1 -> "none"; value[2].toInt() == 1 -> "tone"; else -> "voice" }
                changed = choice(ShokzKeys.PROMPT_TYPE, word, PROMPT_TYPE_OPTIONS) || changed
            }
            cmd(ShokzCommands.RENAME).get -> if (value.isNotEmpty()) changed = text(ShokzKeys.RENAME, value.decodeToString().trim('\u0000'), 20) || changed
            cmd(ShokzCommands.SWIM_KEY_MODE).get -> u8(value, 1)?.let { v -> if (v in 1..4) changed = choice(ShokzKeys.SWIM_KEY_MODE, SWIM_MODE_OPTIONS[v - 1], SWIM_MODE_OPTIONS) || changed }
            else -> {
                val f = FIELDS.firstOrNull { cmd(it.cmdId).get == command }
                if (f != null) { answered[f.key] = value; changed = applyField(f, value) || changed }
            }
        }
        return changed
    }

    private fun takeNotify(notifyId: Int, value: ByteArray): Boolean {
        var changed = false
        when (notifyId) {
            ShokzNotify.BATTERY -> {
                u8(value, 0)?.let { if (it in 1..100) changed = setNumber(Command.BATTERY_LEFT, pct(it)) || changed }
                u8(value, 1)?.let { if (it in 1..100) changed = setNumber(Command.BATTERY_RIGHT, pct(it)) || changed }
            }
            ShokzNotify.CASE_BATTERY -> u8(value, 0)?.let { if (it in 1..100) changed = setNumber(Command.BATTERY_CASE, pct(it)) || changed }
            ShokzNotify.EQ -> changed = takeEq(byteArrayOf(0) + value) || changed
            ShokzNotify.PAIRED_LIST -> changed = pairedListRow(value) || changed
            ShokzNotify.BUTTONS -> changed = takeButtons(byteArrayOf(0) + value) || changed
        }
        return changed
    }

    private fun pct(level: Int): Int = ((level + 1) * 10).coerceAtMost(100)

    /** `[mode, 5 gains]` for a notify, `[status, mode, 5 gains]` for a GET reply. */
    private fun takeEq(value: ByteArray): Boolean {
        if (value.size < 7) return false
        val mode = u8(value, 1) ?: return false
        val gains = (0 until 5).mapNotNull { value.getOrNull(2 + it)?.toInt() }
        if (gains.size != 5) return false
        eqMode = mode
        eqGains = gains
        eqKnown = true
        return true
    }

    /** `[status, mode, count, gains...]` */
    private fun takeCustomEq(value: ByteArray): Boolean {
        if (value.size < 4) return false
        val mode = u8(value, 1) ?: return false
        val count = u8(value, 2) ?: return false
        if (count !in 1..10 || value.size < 3 + count) return false
        val gains = (0 until count).map { value[3 + it].toInt() }
        eqMode = mode
        eqGains = gains
        eqKnown = true
        return true
    }

    private fun pairedListRow(value: ByteArray): Boolean {
        val count = u8(value, 0) ?: return false
        return info(ShokzKeys.PAIRED_DEVICES, count.toString())
    }

    /** `[status, left_double, left_long, right_double, right_long]` (OpenFit/OpenFit Air/OpenFit SE) or the generic `GET 0x0C` indices. */
    private fun takeButtons(value: ByteArray): Boolean {
        var changed = false
        for (slot in info?.pairedButtons.orEmpty()) {
            val idx = PAIR_INDEX[slot.id] ?: continue
            val l = u8(value, idx.first)
            val r = u8(value, idx.second)
            if (l == null || r == null) continue
            val option = slot.options.firstOrNull { it.left == l && it.right == r } ?: continue
            changed = choice(ShokzKeys.buttonKey(slot.key), optionWord(option.left), slot.options.map { optionWord(it.left) }.distinct()) || changed
        }
        for (slot in info?.perEarButtons.orEmpty()) {
            val idx = PER_EAR_INDEX[slot.id] ?: continue
            u8(value, idx.first)?.let { l -> if (l in slot.leftOptions) changed = choice(ShokzKeys.buttonKey("left", slot.key), ACTION(l), slot.leftOptions.map(::ACTION)) || changed }
            u8(value, idx.second)?.let { r -> if (r in slot.rightOptions) changed = choice(ShokzKeys.buttonKey("right", slot.key), ACTION(r), slot.rightOptions.map(::ACTION)) || changed }
        }
        return changed
    }

    private fun ACTION(code: Int): String = ShokzCatalog.ACTION_NAMES[code] ?: "action_$code"
    private fun optionWord(leftCode: Int): String = ACTION(leftCode)

    private fun applyField(f: Field, value: ByteArray): Boolean {
        val raw = u8(value, f.readIndex) ?: return false
        keyField[f.key] = f
        return when (f.kind) {
            FieldKind.TOGGLE -> toggle(f.key, raw == 1)
            FieldKind.TOGGLE_INVERT -> toggle(f.key, raw == 0)
            FieldKind.LEVEL -> level(f.key, raw, f.min, f.max)
            FieldKind.CHOICE -> {
                val i = f.codes?.indexOf(raw) ?: raw
                val word = f.options.getOrNull(i) ?: return false
                choice(f.key, word, f.options)
            }
        }
    }

    // ---- row helpers -------------------------------------------------------------------------------------------------------------

    private fun put(row: Setting): Boolean {
        val changed = rows[row.key] != row
        rows[row.key] = row
        return changed
    }

    private fun toggle(key: String, on: Boolean): Boolean = put(Setting.Toggle(key, on))
    private fun level(key: String, value: Int, min: Int, max: Int): Boolean = put(Setting.Level(key, value.coerceIn(min, max), min, max))
    private fun choice(key: String, value: String, options: List<String>): Boolean = put(Setting.Choice(key, value, options))
    private fun action(key: String, active: Boolean = false): Boolean = put(Setting.Action(key, active))
    private fun info(key: String, value: String): Boolean = put(Setting.Information(key, value))
    private fun text(key: String, value: String, max: Int): Boolean = put(Setting.Text(key, value, max))

    private fun setNumber(command: Command, v: Int): Boolean {
        val next = current.values + (command to Value.Number(v))
        val changed = current.values[command] != next[command]
        current = current.copy(values = next)
        return changed
    }

    private fun setText(command: Command, v: String): Boolean {
        val next = current.values + (command to Value.Text(v))
        val changed = current.values[command] != next[command]
        current = current.copy(values = next)
        return changed
    }

    // ---- writing -----------------------------------------------------------------------------------------------------------------

    override fun set(command: Command, value: Int): List<ByteArray>? = null

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        (keyField[key] ?: FIELDS.firstOrNull { it.key == key })?.let { f -> return writeField(f, change) }
        return when (key) {
            ShokzKeys.MULTIPOINT -> (change as? SettingChange.Toggle)?.let { toggle(key, it.on); if (it.on) listOf(ShokzFrame.setFrame(cmd(ShokzCommands.MULTIPOINT).set!!, ByteArray(0))) else listOf(ShokzFrame.setFrame(cmd(ShokzCommands.MULTIPOINT).get, ByteArray(6))) }
            ShokzKeys.START_PAIRING -> {
                val activeNow = (rows[key] as? Setting.Action)?.active == true
                action(key, !activeNow)
                if (activeNow) listOf(ShokzFrame.setFrame(cmd(ShokzCommands.STOP_PAIRING).set!!, ByteArray(0)))
                else listOf(ShokzFrame.setFrame(cmd(ShokzCommands.START_PAIRING).set!!, ByteArray(0)))
            }
            ShokzKeys.RING_PREVIEW -> listOf(ShokzFrame.setFrame(cmd(ShokzCommands.RING_PREVIEW).set!!, byteArrayOf(0, 0, 0, 0)))
            ShokzKeys.FIND_LEFT -> findFrames(key, "left", 1)
            ShokzKeys.FIND_RIGHT -> findFrames(key, "right", 2)
            ShokzKeys.PRESS_SENSITIVITY_LEFT -> (change as? SettingChange.Level)?.let { pressSensLeft = it.value.coerceIn(0, 6); level(key, pressSensLeft, 0, 6); listOf(ShokzFrame.setFrame(cmd(ShokzCommands.PRESS_SENSITIVITY).set!!, byteArrayOf(pressSensLeft.toByte(), pressSensRight.toByte(), 0, 0))) }
            ShokzKeys.PRESS_SENSITIVITY_RIGHT -> (change as? SettingChange.Level)?.let { pressSensRight = it.value.coerceIn(0, 6); level(key, pressSensRight, 0, 6); listOf(ShokzFrame.setFrame(cmd(ShokzCommands.PRESS_SENSITIVITY).set!!, byteArrayOf(pressSensLeft.toByte(), pressSensRight.toByte(), 0, 0))) }
            ShokzKeys.AUTO_POWER_OFF -> (change as? SettingChange.Choice)?.let { c ->
                val minutes = AUTO_OFF_OPTIONS.indexOf(c.option).takeIf { it >= 0 }?.let { AUTO_OFF_MINUTES[it] } ?: return null
                choice(key, c.option, AUTO_OFF_OPTIONS)
                listOf(ShokzFrame.setFrame(cmd(ShokzCommands.AUTO_POWER_OFF).set!!, byteArrayOf(minutes.toByte(), (minutes shr 8).toByte(), (minutes shr 16).toByte(), (minutes shr 24).toByte())))
            }
            ShokzKeys.PTT_COMPANY -> (change as? SettingChange.Choice)?.let { c ->
                val i = PTT_OPTIONS.indexOf(c.option).takeIf { it >= 0 } ?: return null
                choice(key, c.option, PTT_OPTIONS)
                listOf(ShokzFrame.setFrame(cmd(ShokzCommands.PTT_COMPANY).set!!, byteArrayOf(PTT_CODES[i].toByte(), 0, 0, 0)))
            }
            ShokzKeys.PROMPT_TYPE -> (change as? SettingChange.Choice)?.let { c ->
                val v = when (c.option) { "voice" -> byteArrayOf(0, 0, 0, 0); "tone" -> byteArrayOf(0, 0, 1, 0); "none" -> byteArrayOf(1, 0, 0, 0); else -> return null }
                choice(key, c.option, PROMPT_TYPE_OPTIONS)
                listOf(ShokzFrame.setFrame(cmd(ShokzCommands.PROMPT_TYPE).set!!, v))
            }
            ShokzKeys.RENAME -> (change as? SettingChange.Choice)?.let { c ->
                var name = c.option.trim().take(20)
                while (name.encodeToByteArray().size > 32) name = name.dropLast(1)
                if (name.isEmpty()) return null
                text(key, name, 20)
                listOf(ShokzFrame.setFrame(cmd(ShokzCommands.RENAME).set!!, name.encodeToByteArray()))
            }
            ShokzKeys.SWIM_KEY_MODE -> (change as? SettingChange.Choice)?.let { c ->
                val i = SWIM_MODE_OPTIONS.indexOf(c.option).takeIf { it >= 0 } ?: return null
                choice(key, c.option, SWIM_MODE_OPTIONS)
                listOf(ShokzFrame.setFrame(cmd(ShokzCommands.SWIM_KEY_MODE).set!!, byteArrayOf((i + 1).toByte(), 0, 0, 0)))
            }
            else -> buttonChange(key, change)
        }
    }

    private fun findFrames(key: String, side: String, way: Int): List<ByteArray> {
        val stop = finding == side
        finding = if (stop) null else side
        action(ShokzKeys.FIND_LEFT, finding == "left")
        action(ShokzKeys.FIND_RIGHT, finding == "right")
        return listOf(ShokzFrame.setFrame(cmd(ShokzCommands.FIND_EARBUD).set!!, byteArrayOf(way.toByte(), (if (stop) 0 else 1).toByte(), 0, 0)))
    }

    private fun writeField(f: Field, change: SettingChange): List<ByteArray>? {
        val byte = when (f.kind) {
            FieldKind.TOGGLE -> (change as? SettingChange.Toggle)?.let { toggle(f.key, it.on); if (it.on) 1 else 0 }
            FieldKind.TOGGLE_INVERT -> (change as? SettingChange.Toggle)?.let { toggle(f.key, it.on); if (it.on) 0 else 1 }
            FieldKind.LEVEL -> (change as? SettingChange.Level)?.let { val v = it.value.coerceIn(f.min, f.max); level(f.key, v, f.min, f.max); v }
            FieldKind.CHOICE -> (change as? SettingChange.Choice)?.let { c ->
                val i = f.options.indexOf(c.option).takeIf { it >= 0 } ?: return null
                choice(f.key, c.option, f.options)
                f.codes?.get(i) ?: i
            }
        } ?: return null
        val set = cmd(f.cmdId).set ?: return null
        return listOf(ShokzFrame.setFrame(set, byteArrayOf(byte.toByte(), 0, 0, 0)))
    }

    private fun buttonChange(key: String, change: SettingChange): List<ByteArray>? {
        val c = change as? SettingChange.Choice ?: return null
        for (slot in info?.pairedButtons.orEmpty()) {
            if (ShokzKeys.buttonKey(slot.key) != key) continue
            val option = slot.options.firstOrNull { optionWord(it.left) == c.option } ?: return null
            choice(key, c.option, slot.options.map { optionWord(it.left) }.distinct())
            return if (slot.bothEars) {
                listOf(ShokzFrame.setFrame(cmd(ShokzCommands.KEY_CUSTOM).set!!, byteArrayOf(0, slot.id.toByte(), option.left.toByte(), 0)))
            } else {
                listOf(
                    ShokzFrame.setFrame(cmd(ShokzCommands.KEY_CUSTOM).set!!, byteArrayOf(1, slot.id.toByte(), option.left.toByte(), 0)),
                    ShokzFrame.setFrame(cmd(ShokzCommands.KEY_CUSTOM).set!!, byteArrayOf(2, slot.id.toByte(), option.right.toByte(), 0)),
                )
            }
        }
        for (slot in info?.perEarButtons.orEmpty()) {
            if (ShokzKeys.buttonKey("left", slot.key) == key && c.option in slot.leftOptions.map(::ACTION)) {
                choice(key, c.option, slot.leftOptions.map(::ACTION))
                return listOf(ShokzFrame.setFrame(cmd(ShokzCommands.KEY_CUSTOM).set!!, byteArrayOf(1, slot.id.toByte(), (slot.leftOptions[slot.leftOptions.map(::ACTION).indexOf(c.option)]).toByte(), 0)))
            }
            if (ShokzKeys.buttonKey("right", slot.key) == key && c.option in slot.rightOptions.map(::ACTION)) {
                choice(key, c.option, slot.rightOptions.map(::ACTION))
                return listOf(ShokzFrame.setFrame(cmd(ShokzCommands.KEY_CUSTOM).set!!, byteArrayOf(2, slot.id.toByte(), (slot.rightOptions[slot.rightOptions.map(::ACTION).indexOf(c.option)]).toByte(), 0)))
            }
        }
        return null
    }

    private companion object {
        val FIVE_BAND_HZ = listOf(100, 300, 1000, 3000, 8000)
        val TEN_BAND_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

        val AUTO_OFF_OPTIONS = listOf("min_15", "min_30", "min_60", "min_120", "min_240", "min_360", "min_480", "off")
        val AUTO_OFF_MINUTES = listOf(15, 30, 60, 120, 240, 360, 480, 0)
        val PTT_OPTIONS = listOf("shokz", "zebra", "relay", "icom", "pryme", "zello", "bonx", "standard")
        val PTT_CODES = listOf(0, 1, 2, 3, 4, 5, 6, 8)
        val PROMPT_TYPE_OPTIONS = listOf("voice", "tone", "none")
        val SWIM_MODE_OPTIONS = listOf("assistant_then_mode", "mode_then_assistant", "both_mode", "both_assistant")

        /** `GET 0x0C`'s generic reply indices: the status byte then each slot's `left, right`. */
        val PAIR_INDEX: Map<Int, Pair<Int, Int>> = mapOf(16 to (7 to 8), 17 to (9 to 10), 18 to (11 to 12), 19 to (13 to 14), 20 to (15 to 16))
        val PER_EAR_INDEX: Map<Int, Pair<Int, Int>> = mapOf(16 to (2 to 5), 17 to (3 to 6), 33 to (2 to 5), 34 to (3 to 6), 18 to (2 to 5))

        val FIELDS: List<Field> = listOf(
            Field(ShokzCommands.COMPUTER_PRIORITY, ShokzKeys.COMPUTER_PRIORITY, FieldKind.TOGGLE),
            Field(ShokzCommands.PROMPT_LANGUAGE, ShokzKeys.PROMPT_LANGUAGE, FieldKind.CHOICE, options = listOf("english", "chinese", "japanese", "korean")),
            Field(ShokzCommands.PROMPT_VOLUME, ShokzKeys.PROMPT_VOLUME, FieldKind.CHOICE, options = listOf("medium", "high", "low")),
            Field(ShokzCommands.BUTTON_SOUNDS, ShokzKeys.BUTTON_SOUNDS, FieldKind.TOGGLE),
            Field(ShokzCommands.DOLBY, ShokzKeys.DOLBY, FieldKind.TOGGLE),
            Field(ShokzCommands.DOLBY_MODE, ShokzKeys.DOLBY_MODE, FieldKind.CHOICE, options = listOf("music", "movie")),
            Field(ShokzCommands.HEAD_TRACKING, ShokzKeys.HEAD_TRACKING, FieldKind.TOGGLE),
            Field(ShokzCommands.NOISE_REDUCTION, ShokzKeys.NOISE_REDUCTION, FieldKind.TOGGLE),
            Field(ShokzCommands.NOISE_REDUCTION_DEPTH, ShokzKeys.NOISE_REDUCTION_DEPTH, FieldKind.LEVEL, min = 0, max = 100),
            Field(ShokzCommands.LATENCY_MODE, ShokzKeys.LATENCY_MODE, FieldKind.CHOICE, options = listOf("standard", "low_latency", "high_stability")),
            Field(ShokzCommands.WEAR_DETECTION, ShokzKeys.WEAR_DETECTION, FieldKind.TOGGLE),
            Field(ShokzCommands.INTERCHANGEABLE_LR, ShokzKeys.INTERCHANGEABLE_LR, FieldKind.TOGGLE),
            Field(ShokzCommands.DROP_ALERT, ShokzKeys.DROP_ALERT, FieldKind.TOGGLE),
            Field(ShokzCommands.SINGLE_EAR_STEREO, ShokzKeys.SINGLE_EAR_STEREO, FieldKind.TOGGLE),
            Field(ShokzCommands.CALL_MIC_NOISE_REDUCTION, ShokzKeys.CALL_MIC_NOISE_REDUCTION, FieldKind.TOGGLE),
            Field(ShokzCommands.TOUCH_SENSITIVITY, ShokzKeys.TOUCH_SENSITIVITY, FieldKind.TOGGLE),
            Field(ShokzCommands.LARGE_TOUCH_AREA, ShokzKeys.LARGE_TOUCH_AREA, FieldKind.TOGGLE),
            Field(ShokzCommands.MISTOUCH_PREVENTION, ShokzKeys.MISTOUCH_PREVENTION, FieldKind.TOGGLE),
            Field(ShokzCommands.CONTINUOUS_VOLUME, ShokzKeys.CONTINUOUS_VOLUME, FieldKind.TOGGLE_INVERT),
            Field(ShokzCommands.CLASSIC_BUTTON, ShokzKeys.CLASSIC_BUTTON, FieldKind.TOGGLE),
            Field(ShokzCommands.BUSY_LIGHT, ShokzKeys.BUSY_LIGHT, FieldKind.TOGGLE, readIndex = 0),
            Field(ShokzCommands.FOCUS_MODE, ShokzKeys.FOCUS_MODE, FieldKind.TOGGLE, readIndex = 0),
            Field(ShokzCommands.MUTE_REMINDER, ShokzKeys.MUTE_REMINDER, FieldKind.TOGGLE, readIndex = 0),
            Field(ShokzCommands.MUTE_REMINDER_NEW, ShokzKeys.MUTE_REMINDER, FieldKind.TOGGLE),
            Field(ShokzCommands.LIFT_TO_MUTE, ShokzKeys.LIFT_TO_MUTE, FieldKind.TOGGLE),
            Field(ShokzCommands.MIC_NOISE_REDUCTION_MODE, ShokzKeys.MIC_NOISE_REDUCTION_MODE, FieldKind.CHOICE, options = listOf("medium", "high", "low")),
            Field(ShokzCommands.RING_TYPE, ShokzKeys.RING_TYPE, FieldKind.LEVEL, min = 0, max = 4),
            Field(ShokzCommands.RING_VOLUME, ShokzKeys.RING_VOLUME, FieldKind.CHOICE, options = listOf("medium", "high", "low")),
            Field(ShokzCommands.VOLUME_DIAL_DIRECTION, ShokzKeys.VOLUME_DIAL_DIRECTION, FieldKind.CHOICE, options = listOf("back_to_front", "front_to_back")),
            Field(ShokzCommands.INSTANT_PAIRING, ShokzKeys.INSTANT_PAIRING, FieldKind.TOGGLE, readIndex = 0),
            Field(ShokzCommands.METRONOME_ON, ShokzKeys.METRONOME_ON, FieldKind.TOGGLE),
            Field(ShokzCommands.METRONOME_SPEED, ShokzKeys.METRONOME_SPEED, FieldKind.LEVEL, min = 0, max = 255),
            Field(ShokzCommands.METRONOME_VOLUME, ShokzKeys.METRONOME_VOLUME, FieldKind.LEVEL, min = 0, max = 255),
            Field(ShokzCommands.SOURCE_MODE, ShokzKeys.SOURCE_MODE, FieldKind.CHOICE, options = listOf("bluetooth", "mp3")),
            Field(ShokzCommands.PLAYBACK_ORDER, ShokzKeys.PLAYBACK_ORDER, FieldKind.CHOICE, options = listOf("in_order", "shuffle", "repeat")),
            Field(ShokzCommands.DIVING_MODE, ShokzKeys.DIVING_MODE, FieldKind.TOGGLE),
            Field(ShokzCommands.SMART_ALGORITHM, ShokzKeys.SMART_ALGORITHM, FieldKind.TOGGLE),
            Field(ShokzCommands.VOLUME, ShokzKeys.VOLUME, FieldKind.LEVEL, min = 0, max = 16),
        )

        /** `ShokzCommands.ALL` by id, so every lookup above names the constant the audit (GapAuditTest) looks for. */
        val BY_ID = ShokzCommands.ALL.associateBy { it.id }
        fun cmd(id: String) = BY_ID.getValue(id)
    }
}
