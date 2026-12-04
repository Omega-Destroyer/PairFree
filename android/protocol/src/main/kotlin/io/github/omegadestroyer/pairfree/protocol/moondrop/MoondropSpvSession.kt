package io.github.omegadestroyer.pairfree.protocol.moondrop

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
 * A Moondrop USB product on the SPV protocol (docs/moondrop/PROTOCOL.md section 6): HID reports of report id `4B`, a request type (`80` to ask, `01` to write), the
 * command and the body's length, then the body. The app asks one thing at a time (150 to 500 ms for an answer) and pauses 30 ms after each write. Only the
 * controls whose bytes and meaning the app gives are built: battery, firmware, the switches, EQ post-gain, ANC V3, spatial audio and the prompt tones; the
 * parametric EQ, the touch actions, the single button and the DAC gain stages stay out (see data/completeness.json). Never sent: the EQ and factory resets, the power
 * timers, power off, clearing the dongle's pairing and the update mode; [allowed] is a closed list.
 */
public class MoondropSpvSession(public val model: MoondropModel?) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = REPLY_MS, gapMs = GAP_MS)

    private val raw = mutableMapOf<String, Int>()
    private var cycle: ByteArray? = null
    private var spatial: ByteArray? = null
    private var prompt: ByteArray? = null
    private var touch: ByteArray? = null
    private var readBacks = emptyList<ByteArray>()
    private val replies = mutableMapOf<Int, ByteArray>()

    /** What the product last answered to each command, for the device report. */
    public val answered: Map<Int, ByteArray> get() = replies

    private fun report(type: Int, command: Int, vararg body: Int): ByteArray =
        byteArrayOf(MoondropUsb.REPORT_ID.toByte(), type.toByte(), command.toByte(), body.size.toByte()) + ByteArray(body.size) { body[it].toByte() }

    private fun query(command: Int): ByteArray = report(MoondropUsb.SPV_QUERY, command)

    private fun write(command: Int, vararg body: Int): ByteArray = report(MoondropUsb.SPV_WRITE, command, *body)

    override fun start(): List<ByteArray> = buildList {
        add(query(MoondropSpvCommands.BATTERY))
        add(query(MoondropSpvCommands.FIRMWARE))
        for (s in MoondropSpvSettings.ALL) add(query(s.command))
        add(query(MoondropSpvCommands.ANC_V3_MODE))
        add(query(MoondropSpvCommands.ANC_V3_CYCLE))
        add(query(MoondropSpvCommands.SPATIAL))
        add(query(MoondropSpvCommands.PROMPT_TONE))
        add(report(MoondropUsb.SPV_QUERY, MoondropSpvCommands.TOUCH, SELECTOR_CURRENT))
    }

    private val readable: Set<Int> = buildSet {
        add(MoondropSpvCommands.BATTERY)
        add(MoondropSpvCommands.FIRMWARE)
        for (s in MoondropSpvSettings.ALL) add(s.command)
        add(MoondropSpvCommands.ANC_V3_MODE)
        add(MoondropSpvCommands.ANC_V3_CYCLE)
        add(MoondropSpvCommands.SPATIAL)
        add(MoondropSpvCommands.PROMPT_TONE)
        add(MoondropSpvCommands.TOUCH)
    }

    private val writable: Set<Int> = readable - setOf(MoondropSpvCommands.BATTERY, MoondropSpvCommands.FIRMWARE)

    /** A query of anything read here, or a write of anything written here; nothing else goes out. */
    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 4 || (message[0].toInt() and 0xFF) != MoondropUsb.REPORT_ID) return false
        val command = message[2].toInt() and 0xFF
        val length = message[3].toInt() and 0xFF
        if (message.size != 4 + length) return false
        return when (message[1].toInt() and 0xFF) {
            MoondropUsb.SPV_QUERY -> (if (command == MoondropSpvCommands.TOUCH) length == 1 && (message[4].toInt() == SELECTOR_CURRENT || message[4].toInt() == 1) else length == 0) && command in readable
            MoondropUsb.SPV_WRITE -> command in writable
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun answers(sent: ByteArray, got: Any): Boolean = got == (sent[2].toInt() and 0xFF)

    override fun takeReadBacks(): List<ByteArray> = readBacks.also { readBacks = emptyList() }

    /** The reader's normalisation: a report id at offset 0 or 1, or restored when the first byte is the request type. */
    private fun normalise(bytes: ByteArray): ByteArray? {
        val b = when {
            bytes.size >= 4 && (bytes[0].toInt() and 0xFF) == MoondropUsb.REPORT_ID -> bytes
            bytes.size >= 5 && (bytes[1].toInt() and 0xFF) == MoondropUsb.REPORT_ID -> bytes.copyOfRange(1, bytes.size)
            bytes.size >= 3 && ((bytes[0].toInt() and 0xFF) == MoondropUsb.SPV_QUERY || (bytes[0].toInt() and 0xFF) == MoondropUsb.SPV_WRITE) -> byteArrayOf(MoondropUsb.REPORT_ID.toByte()) + bytes
            else -> return null
        }
        val length = b[3].toInt() and 0xFF
        return if (b.size >= 4 + length) b.copyOfRange(0, 4 + length) else null
    }

    override fun feed(bytes: ByteArray): Fed {
        val b = normalise(bytes) ?: return Fed(false)
        var changed = false
        guarded {
            log?.invoke("recv ${b.hexLine()}")
            val command = b[2].toInt() and 0xFF
            var body = b.copyOfRange(4, b.size)
            // Some replies carry a leading FF placeholder when another byte follows (wi4.W).
            if (command in FF_PREFIXED && body.size > 1 && (body[0].toInt() and 0xFF) == 0xFF) body = body.copyOfRange(1, body.size)
            replies[command] = body
            changed = onReply(command, body)
        }
        return Fed(changed, listOf(b[2].toInt() and 0xFF))
    }

    private fun onReply(command: Int, body: ByteArray): Boolean {
        if (body.isEmpty()) return false
        when (command) {
            MoondropSpvCommands.BATTERY -> return battery(body)
            MoondropSpvCommands.FIRMWARE -> {
                val text = body.filter { it.toInt() in 0x20..0x7E }.toByteArray().decodeToString().trim()
                if (text.isEmpty()) return false
                current = current.copy(values = current.values + (Command.FIRMWARE_VERSION to Value.Text(text)))
                return true
            }
            MoondropSpvCommands.ANC_V3_MODE -> {
                val name = MoondropTables.ANC_MODES[body[0].toInt() and 0xFF] ?: return false
                val value = Command.ANC_MODE.labels.entries.firstOrNull { it.value == name }?.key ?: return false
                current = current.copy(
                    values = current.values + (Command.ANC_MODE to Value.Number(value)),
                    noiseModeValues = MoondropTables.ANC_MODES.values.mapNotNull { n -> Command.ANC_MODE.labels.entries.firstOrNull { it.value == n }?.key }.sorted(),
                )
                return true
            }
            MoondropSpvCommands.ANC_V3_CYCLE -> if (body.size >= CYCLE_BYTES) cycle = body.copyOf(CYCLE_BYTES) else return false
            MoondropSpvCommands.SPATIAL -> if (body.size >= 2) spatial = body else return false
            MoondropSpvCommands.PROMPT_TONE -> if (body.size >= 2) prompt = if (body.size >= 3) body else body + 0 else return false
            // Five packed bytes; a six-byte answer starting with the selector (1 or 2) has it skipped.
            MoondropSpvCommands.TOUCH -> {
                val b = if (body.size >= 6 && (body[0].toInt() == 1 || body[0].toInt() == SELECTOR_CURRENT)) body.copyOfRange(1, body.size) else body
                if (b.size != TOUCH_BYTES) return false
                touch = b
            }
            else -> {
                val s = MoondropSpvSettings.ALL.firstOrNull { it.command == command } ?: return false
                raw[s.id] = body[0].toInt() and 0xFF
            }
        }
        return true
    }

    /** Two LE32 percentages at 0 and 4 when they are 0 to 100 with zero upper bytes, else (enabled, level) pairs for the left, the right and the case or headset. */
    private fun battery(body: ByteArray): Boolean {
        fun u(i: Int) = body[i].toInt() and 0xFF
        val next = current.values.toMutableMap()
        if (body.size >= 8 && u(0) <= 100 && u(4) <= 100 && listOf(1, 2, 3, 5, 6, 7).all { u(it) == 0 }) {
            next[Command.BATTERY_LEFT] = Value.Number(u(0))
            next[Command.BATTERY_RIGHT] = Value.Number(u(4))
        } else if (body.size >= 6) {
            val keys = listOf(Command.BATTERY_LEFT, Command.BATTERY_RIGHT, Command.BATTERY_CASE)
            for (i in 0 until minOf(3, body.size / 2)) if (u(2 * i) == 1 && u(2 * i + 1) in 0..100) next[keys[i]] = Value.Number(u(2 * i + 1))
        } else return false
        current = current.copy(values = next)
        return true
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || replies[MoondropSpvCommands.ANC_V3_MODE] == null) return null
        val name = Command.ANC_MODE.labels[value] ?: return null
        val byte = MoondropTables.ANC_MODES.entries.firstOrNull { it.value == name }?.key ?: return null
        current = current.copy(values = current.values + (Command.ANC_MODE to Value.Number(value)))
        readBacks = listOf(query(MoondropSpvCommands.ANC_V3_MODE))
        return listOf(write(MoondropSpvCommands.ANC_V3_MODE, byte))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        MoondropSpvSettings.ALL.firstOrNull { MoondropSession.SETTING_PREFIX + it.id == key }?.let { s ->
            if (s.id !in raw) return null
            val value = when {
                s.kind == "toggle" && change is SettingChange.Toggle -> if (change.on) 1 else 0
                s.kind == "level" && change is SettingChange.Level -> change.value.coerceIn(s.min, s.max) * s.scale
                else -> return null
            }
            raw[s.id] = value
            readBacks = listOf(query(s.command))
            return listOf(write(s.command, value))
        }
        if (key.startsWith(MoondropSession.CYCLE_PREFIX)) return changeCycle(change)
        if (change is SettingChange.Choice && key.startsWith(MoondropSession.TOUCH_PREFIX)) return changeTouch(change)
        val sp = spatial
        if (key == KEY_SPATIAL && change is SettingChange.Toggle && sp != null) {
            val next = sp.copyOf().also { it[0] = if (change.on) 1 else 0 }
            spatial = next
            readBacks = listOf(query(MoondropSpvCommands.SPATIAL))
            return listOf(write(MoondropSpvCommands.SPATIAL, *next.toIntArray(2)))
        }
        val pr = prompt
        if (pr != null && (key == KEY_PROMPT || key == KEY_PROMPT_VOLUME)) {
            val next = pr.copyOf()
            when {
                key == KEY_PROMPT && change is SettingChange.Toggle -> next[0] = if (change.on) 1 else 0
                key == KEY_PROMPT_VOLUME && change is SettingChange.Level -> next[1] = change.value.coerceIn(0, 100).toByte()
                else -> return null
            }
            prompt = next
            readBacks = listOf(query(MoondropSpvCommands.PROMPT_TONE))
            return listOf(write(MoondropSpvCommands.PROMPT_TONE, *next.toIntArray(3)))
        }
        return null
    }

    private fun ByteArray.toIntArray(count: Int): IntArray = IntArray(count) { if (it < size) this[it].toInt() and 0xFF else 0 }

    private fun changeTouch(change: SettingChange.Choice): List<ByteArray>? {
        val now = touch ?: return null
        val (side, gesture) = change.key.removePrefix(MoondropSession.TOUCH_PREFIX).split("_").takeIf { it.size == 2 } ?: return null
        val slot = MoondropTables.TOUCH_V2_GESTURES.indexOf(gesture).takeIf { it >= 0 } ?: return null
        val action = MoondropTables.TOUCH_V2_ACTIONS.entries.firstOrNull { it.value == change.option }?.key ?: return null
        val byte = now[slot].toInt() and 0xFF
        val next = now.copyOf()
        next[slot] = when (side) {
            "left" -> (action shl 4) or (byte and 0x0F)
            "right" -> (byte and 0xF0) or action
            else -> return null
        }.toByte()
        touch = next
        readBacks = listOf(report(MoondropUsb.SPV_QUERY, MoondropSpvCommands.TOUCH, SELECTOR_CURRENT))
        return listOf(write(MoondropSpvCommands.TOUCH, *next.toIntArray(TOUCH_BYTES)))
    }

    private fun changeCycle(change: SettingChange): List<ByteArray>? {
        val now = cycle ?: return null
        val slot = CYCLE_SLOTS.indexOf(change.key.removePrefix(MoondropSession.CYCLE_PREFIX)).takeIf { it >= 0 } ?: return null
        val next = now.copyOf()
        next[slot] = when {
            change is SettingChange.Toggle && slot < ORDER_SLOT -> if (change.on) 1 else 0
            change is SettingChange.Choice && slot == ORDER_SLOT -> MoondropTables.ANC_CYCLE_ORDERS.indexOf(change.option).takeIf { it >= 0 } ?: return null
            else -> return null
        }.toByte()
        cycle = next
        readBacks = listOf(query(MoondropSpvCommands.ANC_V3_CYCLE))
        return listOf(write(MoondropSpvCommands.ANC_V3_CYCLE, *next.toIntArray(CYCLE_BYTES)))
    }

    override val groups: List<SettingGroup>
        get() = buildList {
            val byGroup = linkedMapOf<Pair<String, String>, MutableList<Setting>>()
            fun put(tab: SettingTab, group: String, row: Setting) = byGroup.getOrPut(tab.name to group) { mutableListOf() }.add(row)
            for (s in MoondropSpvSettings.ALL) {
                val v = raw[s.id] ?: continue
                val key = MoondropSession.SETTING_PREFIX + s.id
                when (s.kind) {
                    "toggle" -> put(SettingTab.valueOf(s.tab), s.group, Setting.Toggle(key, v != 0))
                    "level" -> put(SettingTab.valueOf(s.tab), s.group, Setting.Level(key, (v / s.scale).coerceIn(s.min, s.max), s.min, s.max, enabled = raw["post_gain_enable"]?.let { it != 0 } ?: true))
                }
            }
            spatial?.let { put(SettingTab.SOUND, "sound", Setting.Toggle(KEY_SPATIAL, (it[0].toInt() and 0xFF) == 1)) }
            prompt?.let {
                put(SettingTab.DEVICE, "other", Setting.Toggle(KEY_PROMPT, (it[0].toInt() and 0xFF) == 1))
                put(SettingTab.DEVICE, "other", Setting.Level(KEY_PROMPT_VOLUME, (it[1].toInt() and 0xFF).coerceAtMost(100), 0, 100))
            }
            for ((where, rows) in byGroup) add(SettingGroup(where.second, SettingTab.valueOf(where.first), rows))
            touch?.let { t ->
                val options = MoondropTables.TOUCH_V2_ACTIONS.entries.sortedBy { it.key }.map { it.value }
                for (side in listOf("left", "right")) {
                    val rows = MoondropTables.TOUCH_V2_GESTURES.mapIndexed { slot, gesture ->
                        val b = t[slot].toInt() and 0xFF
                        Setting.Choice("${MoondropSession.TOUCH_PREFIX}${side}_$gesture", MoondropTables.TOUCH_V2_ACTIONS[if (side == "left") b shr 4 else b and 0x0F], options)
                    }
                    add(SettingGroup("touch_$side", SettingTab.CONTROLS, rows))
                }
            }
            cycle?.let { c ->
                val rows = buildList<Setting> {
                    for (slot in 0 until ORDER_SLOT) add(Setting.Toggle(MoondropSession.CYCLE_PREFIX + CYCLE_SLOTS[slot], (c[slot].toInt() and 0xFF) == 1))
                    add(Setting.Choice(MoondropSession.CYCLE_PREFIX + CYCLE_SLOTS[ORDER_SLOT], MoondropTables.ANC_CYCLE_ORDERS.getOrNull(c[ORDER_SLOT].toInt() and 0xFF), MoondropTables.ANC_CYCLE_ORDERS))
                }
                add(SettingGroup("noise_button", SettingTab.HOME, rows))
            }
        }

    public companion object {
        public const val KEY_SPATIAL: String = "moondrop_spatial_audio"
        public const val KEY_PROMPT: String = "moondrop_prompt_tone"
        public const val KEY_PROMPT_VOLUME: String = "moondrop_prompt_volume"

        private const val REPLY_MS = 500L
        private const val GAP_MS = 30L
        private const val CYCLE_BYTES = 5
        private const val TOUCH_BYTES = 5
        private const val SELECTOR_CURRENT = 2
        private const val ORDER_SLOT = 4
        private val CYCLE_SLOTS = listOf("enabled", "anc", "off", "transparency", "order")
        private val FF_PREFIXED = setOf(0x30, 0x32, 0x33, 0x34)
    }
}
