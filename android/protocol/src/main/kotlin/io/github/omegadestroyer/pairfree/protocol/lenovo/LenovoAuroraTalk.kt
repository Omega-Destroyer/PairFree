package io.github.omegadestroyer.pairfree.protocol.lenovo

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/** The keys of Smart Wearable's own rows for the Lenovo PS-1551B ("Aurora"; data/lenovo/rows.json names them all). */
public object LenovoAuroraKeys {
    public const val AUTO_PLAY_PAUSE: String = "lenovo_aurora_auto_play_pause"
    public const val VOICE_ASSISTANT: String = "lenovo_aurora_voice_assistant"
    public const val VOICE_ASSISTANT_LEFT: String = "lenovo_aurora_voice_assistant_left"
    public const val VOICE_ASSISTANT_RIGHT: String = "lenovo_aurora_voice_assistant_right"
    public const val AUTO_OFF: String = "lenovo_aurora_auto_off"
    public const val FIND: String = "lenovo_aurora_find"

    public fun key(side: String, gesture: String): String = "lenovo_aurora_key_${side}_$gesture"
}

/**
 * The Lenovo PS-1551B ("Aurora") on Smart Wearable 1.2.0's ASCII commands over classic serial (docs/lenovo/PROTOCOL.md): the host writes
 * `ADev<Name>[=<value>]\r\n`, the earbuds answer `AT+ADev<Name>=<value>\r\n`; no checksum or length. One line is read at a time; a line with a colon instead
 * of `=` (the earbuds' own `AT+ADevX:1` form) is ignored, as the app's parser does. Never sent: `FACIN` (factory reset); there is no restart or firmware
 * command apart from the OTA flow, which is not touched. Multipoint is read on connect (`MulGet`), but, as the app itself ignores its reply, nothing is
 * shown from it: the screen (hold the function button 3 s) is instructions only, not a command. Nothing here has been tried on a device.
 */
public class LenovoAuroraTalk : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 100L, startGapMs = 100L, pollMs = 30_000L)

    private var text = ""
    private val rows = LinkedHashMap<String, Setting>()
    private val answered = LinkedHashMap<String, String>()
    public val lastAnswers: Map<String, String> get() = answered

    private var leftConnected: Boolean? = null
    private var rightConnected: Boolean? = null
    private var presetMode: Int? = null
    private var customGains: List<Int>? = null
    private var voiceAssistantOn: Boolean = false

    public val bandEq: LenovoAuroraEq by lazy { LenovoAuroraEq(this) }
    override val eq: Any? get() = if (bandEq.available) bandEq.eqBandsHz to bandEq.eqPresetNames else null

    private fun frame(name: String, value: String? = null): ByteArray = (if (value == null) "ADev$name" else "ADev$name=$value").plus("\r\n").encodeToByteArray()

    override fun start(): List<ByteArray> = listOf(
        frame(LenovoCommands.AURORA_SNGET), frame(LenovoCommands.AURORA_DEVINF), frame(LenovoCommands.AURORA_PLAYGET), frame(LenovoCommands.AURORA_EQGET),
        frame(LenovoCommands.AURORA_MULGET), frame(LenovoCommands.AURORA_VOICEASSISTANTGET),
    )

    override fun poll(): List<ByteArray> = listOf(frame(LenovoCommands.AURORA_DEVINF))

    override fun allowed(message: ByteArray): Boolean {
        val line = message.decodeToString().removeSuffix("\r\n")
        if (!line.startsWith("ADev")) return false
        val body = line.removePrefix("ADev")
        val name = body.substringBefore('=')
        val value = body.substringAfter('=', missingDelimiterValue = "")
        if (name == LenovoCommands.AURORA_FACIN) return false
        return when (name) {
            LenovoCommands.AURORA_DEVINF, LenovoCommands.AURORA_BTVER, LenovoCommands.AURORA_BTNINFL, LenovoCommands.AURORA_BTNINFR,
            LenovoCommands.AURORA_EQIGET, LenovoCommands.AURORA_EQGET, LenovoCommands.AURORA_FINDMEGET, LenovoCommands.AURORA_PLAYGET,
            LenovoCommands.AURORA_BLOCKTOUCHGET, LenovoCommands.AURORA_AUTOPOWEROFFGET, LenovoCommands.AURORA_VOICEASSISTANTGET,
            LenovoCommands.AURORA_SNGET, LenovoCommands.AURORA_MULGET, LenovoCommands.AURORA_VOICEKGET,
            -> value.isEmpty()
            LenovoCommands.AURORA_SETANC -> value in setOf("1", "2", "3")
            LenovoCommands.AURORA_BTNSETL, LenovoCommands.AURORA_BTNSETR -> Regex("""^[1-4]:[0-7]$""").matches(value)
            LenovoCommands.AURORA_EQISET -> value.split(" ").let { it.size == 10 && it.all { g -> g.toIntOrNull() in -6..6 } }
            LenovoCommands.AURORA_EQSET -> value.toIntOrNull() in 1..6
            LenovoCommands.AURORA_FINDMESET -> value in setOf("0", "1")
            LenovoCommands.AURORA_PLAYSET, LenovoCommands.AURORA_BLOCKTOUCHSET, LenovoCommands.AURORA_VOICEASSISTANTSET -> value in setOf("0", "1")
            LenovoCommands.AURORA_AUTOPOWEROFFSET -> value.toIntOrNull() in LenovoTables.AURORA_AUTO_OFF_WIRE
            LenovoCommands.AURORA_VOICEKSET -> value in setOf("1 0", "0 1", "1 1")
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val line = sent.decodeToString().removeSuffix("\r\n").removePrefix("ADev")
        return line.substringBefore('=') == got
    }

    override fun feed(bytes: ByteArray): Fed {
        text += bytes.decodeToString()
        var changed = false
        val got = mutableListOf<Any>()
        while (true) {
            val at = text.indexOf("\r\n")
            if (at < 0) break
            val line = text.substring(0, at)
            text = text.substring(at + 2)
            guarded {
                log?.invoke("recv $line")
                if (!line.startsWith("AT+ADev")) return@guarded
                val body = line.removePrefix("AT+ADev")
                if ('=' !in body) return@guarded // the earbuds' own "AT+ADevX:1" form (a colon, not "="): the app ignores it too
                val name = body.substringBefore('=')
                val value = body.substringAfter('=')
                answered[name] = value
                got += name
                changed = apply(name, value) || changed
            }
        }
        return Fed(changed, got)
    }

    private fun apply(name: String, value: String): Boolean = when (name) {
        LenovoCommands.AURORA_DEVINF -> applyDevInf(value)
        LenovoCommands.AURORA_BTVER -> setValue(Command.FIRMWARE_VERSION, Value.Text(value))
        LenovoCommands.AURORA_SETANC -> value.toIntOrNull()?.let { wireAnc -> wireToSharedAnc(wireAnc)?.let { setValue(Command.ANC_MODE, Value.Number(it)) } } ?: false
        LenovoCommands.AURORA_BTNINFL -> applyGestures("left", value)
        LenovoCommands.AURORA_BTNINFR -> applyGestures("right", value)
        LenovoCommands.AURORA_EQIGET -> applyCustomEq(value)
        LenovoCommands.AURORA_EQGET -> value.toIntOrNull()?.let { presetMode = it; true } ?: false
        LenovoCommands.AURORA_PLAYGET -> row(Setting.Toggle(LenovoAuroraKeys.AUTO_PLAY_PAUSE, value == "1"))
        LenovoCommands.AURORA_BLOCKTOUCHGET -> setValue(Command.TOUCH_DISABLED, Value.Switch(value == "1"))
        LenovoCommands.AURORA_AUTOPOWEROFFGET -> value.toIntOrNull()?.let { autoOffRow(it) } ?: false
        LenovoCommands.AURORA_VOICEASSISTANTGET -> {
            voiceAssistantOn = value == "1"
            var c = row(Setting.Toggle(LenovoAuroraKeys.VOICE_ASSISTANT, voiceAssistantOn))
            c = voiceSideRows() || c
            c
        }
        LenovoCommands.AURORA_VOICEKGET -> voiceSideFromText(value)
        LenovoCommands.AURORA_FINDMEGET -> row(Setting.Action(LenovoAuroraKeys.FIND, value == "1"))
        else -> false
    }

    private fun applyDevInf(value: String): Boolean {
        val f = value.split(" ")
        if (f.size < 6) return false
        var changed = false
        f[0].toIntOrNull()?.let { wireToSharedAnc(it)?.let { shared -> changed = setValue(Command.ANC_MODE, Value.Number(shared)) || changed } }
        leftConnected = f[1] == "1"
        rightConnected = f[3] == "1"
        f[2].toIntOrNull()?.takeIf { it in 0..100 }?.let { changed = setValue(Command.BATTERY_LEFT, Value.Number(it)) || changed }
        f[4].toIntOrNull()?.takeIf { it in 0..100 }?.let { changed = setValue(Command.BATTERY_RIGHT, Value.Number(it)) || changed }
        f.getOrNull(5)?.toIntOrNull()?.takeIf { it in 0..100 }?.let { changed = setValue(Command.BATTERY_CASE, Value.Number(it)) || changed }
        changed = voiceSideRows() || changed
        return changed
    }

    private fun wireToSharedAnc(wire: Int): Int? = when (wire) { 1 -> 0; 3 -> 1; 2 -> 2; else -> null }
    private fun sharedToWireAnc(shared: Int): Int? = when (shared) { 0 -> 1; 1 -> 3; 2 -> 2; else -> null }

    private fun applyGestures(side: String, value: String): Boolean {
        var changed = false
        for (pair in value.split(" ")) {
            val parts = pair.split(":")
            if (parts.size != 2) continue
            val gesture = parts[0].toIntOrNull()?.let { LenovoTables.AURORA_GESTURE_TOKENS[it] } ?: continue
            val action = parts[1].toIntOrNull()?.let { LenovoTables.AURORA_ACTION_TOKENS[it] } ?: continue
            changed = row(Setting.Choice(LenovoAuroraKeys.key(side, gesture), action, LenovoTables.AURORA_ACTION_TOKENS.values.toList())) || changed
        }
        return changed
    }

    private fun applyCustomEq(value: String): Boolean {
        val gains = value.split(" ").mapNotNull { it.toIntOrNull() }
        if (gains.size != LenovoTables.AURORA_EQ_FREQUENCIES_HZ.size) return false
        customGains = gains
        return true
    }

    private fun autoOffRow(wire: Int): Boolean {
        val token = if (wire == 0) "never" else "minutes_${wire * 10}"
        return row(Setting.Choice(LenovoAuroraKeys.AUTO_OFF, token, LenovoTables.AURORA_AUTO_OFF_WIRE.map { if (it == 0) "never" else "minutes_${it * 10}" }))
    }

    private fun voiceSideRows(): Boolean {
        if (!voiceAssistantOn) {
            var c = rows.remove(LenovoAuroraKeys.VOICE_ASSISTANT_LEFT) != null
            c = (rows.remove(LenovoAuroraKeys.VOICE_ASSISTANT_RIGHT) != null) || c
            return c
        }
        return false // filled in once VoiceKGet answers (voiceSideFromText)
    }

    private var sideLeft = false
    private var sideRight = false
    private fun voiceSideFromText(value: String): Boolean {
        val parts = value.split(" ")
        if (parts.size != 2) return false
        sideLeft = parts[0] == "1"
        sideRight = parts[1] == "1"
        if (!voiceAssistantOn) return false
        var changed = row(Setting.Toggle(LenovoAuroraKeys.VOICE_ASSISTANT_LEFT, sideLeft, enabled = !sideLeft || sideRight))
        changed = row(Setting.Toggle(LenovoAuroraKeys.VOICE_ASSISTANT_RIGHT, sideRight, enabled = !sideRight || sideLeft)) || changed
        return changed
    }

    private fun row(setting: Setting): Boolean {
        val changed = rows[setting.key] != setting
        rows[setting.key] = setting
        return changed
    }

    private fun setValue(command: Command, v: Value): Boolean {
        val next = current.values + (command to v)
        val changed = next != current.values
        current = current.copy(values = next)
        return changed
    }

    private var readBacks = emptyList<ByteArray>()
    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    override fun set(command: Command, value: Int): List<ByteArray>? = when (command) {
        Command.ANC_MODE -> sharedToWireAnc(value)?.let {
            readBacks = emptyList() // SETANC's own reply echoes the value, no separate read-back needed
            listOf(frame(LenovoCommands.AURORA_SETANC, it.toString()))
        }
        Command.TOUCH_DISABLED -> {
            readBacks = listOf(frame(LenovoCommands.AURORA_BLOCKTOUCHGET))
            listOf(frame(LenovoCommands.AURORA_BLOCKTOUCHSET, if (value != 0) "1" else "0"))
        }
        else -> null
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        if (change is SettingChange.Toggle) {
            when (key) {
                LenovoAuroraKeys.AUTO_PLAY_PAUSE -> {
                    row(Setting.Toggle(key, change.on))
                    readBacks = listOf(frame(LenovoCommands.AURORA_PLAYGET))
                    return listOf(frame(LenovoCommands.AURORA_PLAYSET, if (change.on) "1" else "0"))
                }
                LenovoAuroraKeys.VOICE_ASSISTANT -> {
                    voiceAssistantOn = change.on
                    row(Setting.Toggle(key, change.on))
                    voiceSideRows()
                    readBacks = listOf(frame(LenovoCommands.AURORA_VOICEASSISTANTGET), frame(LenovoCommands.AURORA_VOICEKGET))
                    return listOf(frame(LenovoCommands.AURORA_VOICEASSISTANTSET, if (change.on) "1" else "0"))
                }
                LenovoAuroraKeys.VOICE_ASSISTANT_LEFT, LenovoAuroraKeys.VOICE_ASSISTANT_RIGHT -> {
                    val left = if (key == LenovoAuroraKeys.VOICE_ASSISTANT_LEFT) change.on else sideLeft
                    val right = if (key == LenovoAuroraKeys.VOICE_ASSISTANT_RIGHT) change.on else sideRight
                    if (!left && !right) return null
                    sideLeft = left
                    sideRight = right
                    voiceSideFromText("${if (left) 1 else 0} ${if (right) 1 else 0}")
                    readBacks = listOf(frame(LenovoCommands.AURORA_VOICEKGET))
                    return listOf(frame(LenovoCommands.AURORA_VOICEKSET, "${if (left) 1 else 0} ${if (right) 1 else 0}"))
                }
            }
        }
        if (change is SettingChange.Choice) {
            if (key == LenovoAuroraKeys.AUTO_OFF) {
                val wire = LenovoTables.AURORA_AUTO_OFF_WIRE.firstOrNull { (if (it == 0) "never" else "minutes_${it * 10}") == change.option } ?: return null
                autoOffRow(wire)
                readBacks = listOf(frame(LenovoCommands.AURORA_AUTOPOWEROFFGET))
                return listOf(frame(LenovoCommands.AURORA_AUTOPOWEROFFSET, wire.toString()))
            }
            for (side in listOf("left", "right")) {
                for ((gestureWire, gestureToken) in LenovoTables.AURORA_GESTURE_TOKENS) {
                    if (key != LenovoAuroraKeys.key(side, gestureToken)) continue
                    val actionWire = LenovoTables.AURORA_ACTION_TOKENS.entries.firstOrNull { it.value == change.option }?.key ?: return null
                    row(Setting.Choice(key, change.option, LenovoTables.AURORA_ACTION_TOKENS.values.toList()))
                    val cmd = if (side == "left") LenovoCommands.AURORA_BTNSETL else LenovoCommands.AURORA_BTNSETR
                    readBacks = listOf(frame(if (side == "left") LenovoCommands.AURORA_BTNINFL else LenovoCommands.AURORA_BTNINFR))
                    return listOf(frame(cmd, "$gestureWire:$actionWire"))
                }
            }
        }
        if (change is SettingChange.Press && key == LenovoAuroraKeys.FIND) {
            val active = (rows[key] as? Setting.Action)?.active ?: false
            row(Setting.Action(key, !active))
            return listOf(frame(LenovoCommands.AURORA_FINDMESET, if (active) "0" else "1"))
        }
        return null
    }

    override val groups: List<SettingGroup>
        get() = buildList {
            fun group(key: String, tab: SettingTab, keys: List<String>) {
                val held = keys.mapNotNull { rows[it] }
                if (held.isNotEmpty()) add(SettingGroup(key, tab, held))
            }
            group(
                "lenovo_aurora_playback", SettingTab.SOUND,
                listOf(LenovoAuroraKeys.AUTO_PLAY_PAUSE, LenovoAuroraKeys.VOICE_ASSISTANT, LenovoAuroraKeys.VOICE_ASSISTANT_LEFT, LenovoAuroraKeys.VOICE_ASSISTANT_RIGHT),
            )
            group("lenovo_aurora_device", SettingTab.DEVICE, listOf(LenovoAuroraKeys.AUTO_OFF, LenovoAuroraKeys.FIND))
            group(
                "lenovo_aurora_controls", SettingTab.CONTROLS,
                listOf("left", "right").flatMap { side -> LenovoTables.AURORA_GESTURE_TOKENS.values.map { LenovoAuroraKeys.key(side, it) } },
            )
        }

    internal fun eqWillWrite(mode: Int?, gains: List<Int>?) {
        if (mode != null) presetMode = mode
        if (gains != null) customGains = gains
    }

    internal val currentPresetMode: Int? get() = presetMode
    internal val currentCustomGains: List<Int>? get() = customGains
}

/** Smart Wearable's equalizer (`EQGET`/`EQSET` preset 1..6, `EQIGET`/`EQISET` the custom curve): 10 fixed bands, -6..6 dB, no frequency or Q. */
public class LenovoAuroraEq internal constructor(private val session: LenovoAuroraTalk) : BandEq {
    override val eqBandsHz: List<Int> get() = LenovoTables.AURORA_EQ_FREQUENCIES_HZ
    override val eqRangeDb: Int = 6
    override val eqPresetNames: List<String> get() = LenovoTables.AURORA_EQ_PRESET_TOKENS.values.filter { it != "custom" }
    override val eqReportsCustom: Boolean get() = true
    override val eqConfirmed: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false

    public val available: Boolean get() = session.currentPresetMode != null

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val mode = LenovoTables.AURORA_EQ_PRESET_TOKENS.entries.firstOrNull { it.value == name }?.key ?: return null
        session.eqWillWrite(mode, null)
        return listOf(
            "ADev${LenovoCommands.AURORA_EQSET}=$mode\r\n".encodeToByteArray(),
            "ADev${LenovoCommands.AURORA_EQGET}\r\n".encodeToByteArray(),
        )
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        val n = eqBandsHz.size
        val clipped = (0 until n).map { (gains.getOrNull(it) ?: 0).coerceIn(-eqRangeDb, eqRangeDb) }
        session.eqWillWrite(CUSTOM_MODE, clipped)
        val value = clipped.joinToString(" ")
        return listOf(
            "ADev${LenovoCommands.AURORA_EQISET}=$value\r\n".encodeToByteArray(),
            "ADev${LenovoCommands.AURORA_EQIGET}\r\n".encodeToByteArray(),
        )
    }

    override val eqReport: BandEqReport?
        get() {
            val mode = session.currentPresetMode ?: return null
            val name = LenovoTables.AURORA_EQ_PRESET_TOKENS[mode]
            val gains = if (mode == CUSTOM_MODE) session.currentCustomGains else null
            return BandEqReport(name, gains)
        }

    private companion object {
        const val CUSTOM_MODE = 6
    }
}
