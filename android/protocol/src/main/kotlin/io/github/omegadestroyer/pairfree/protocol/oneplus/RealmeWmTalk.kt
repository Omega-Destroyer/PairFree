package io.github.omegadestroyer.pairfree.protocol.oneplus

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.ReportPrivacy
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.soundcore.Sha256
import kotlin.random.Random

/** One frame of realme Link's serial protocol: the command byte and its payload (the sequence number and the checksum are the channel's). */
public class WmFrame(public val cmd: Int, public val payload: ByteArray)

/**
 * realme Buds Q, Qs, Q2, Q2 Neo, DIZO GoPods D and realme Buds Wireless Pro: the serial models of realme Link (`headset/wm`, `SimpleSpp`, docs/oneplus/PROTOCOL.md,
 * section 15). A frame is `52 4D 56`, the command, a sequence byte, the payload's length (two bytes), the payload and a CRC16 of everything before it. The earbuds
 * answer nothing until both sides have proved a shared key by an HMAC-SHA256 of the other's 16 random bytes. The key is the official app's and is not in this
 * repository: the user types it once (a text row, [KEY_ROW]), the app keeps it and hands it in as [key]; without one nothing is sent. After the handshake the phone asks for everything (`03 FF FF FF FF`) and writes a setting as command 4 with `02 <attribute> <value>`. The
 * firmware commands (0x81 to 0x86) are never sent.
 */
public class RealmeWmTalk(
    private val model: OneplusModel,
    private var key: ByteArray = ByteArray(0),
    /** Called with the key the user typed, or an empty array when they removed it: the app keeps it for every earbud of the family. */
    private val keyChanged: (ByteArray) -> Unit = {},
    private val random: () -> ByteArray = { Random.nextBytes(16) },
) : SessionTalk<WmFrame>() {
    private val parser = WmParser()
    private var seq = 0
    private var challenge: ByteArray? = null
    private var authenticated = false
    private var failed = false
    private val outboxKeys = mutableListOf<WmFrame>()
    private val attrs = mutableMapOf<Int, Int>()
    private var version: String? = null
    private val outbox = mutableListOf<WmFrame>()
    private val readBacks = mutableListOf<WmFrame>()

    override var state: EarbudState = EarbudState()
        private set

    override val pacing: Pacing = Pacing(replyMs = 2000, gapMs = 150, resends = 2)

    private val family: String get() = model.wm
    private val pro: Boolean get() = family == "pro"

    /** True once the earbuds proved the key and answered; the rows are shown from then on. */
    private val ready: Boolean get() = authenticated && attrs.isNotEmpty()

    /** The Wireless Pro's firmware from 2.1.0.33 offers the three sound effects; before it, one switch (`LOTUS_SUPPORT_SOUND_EFFECT_VERSION`). */
    private val soundModes: Boolean get() = family == "q2" || (pro && version?.let { atLeast(it, LOTUS_SOUND_EFFECT) } == true)

    private val lowSoundSwitch: Boolean get() = family == "qs" || (pro && !soundModes)

    override val groups: List<SettingGroup>
        get() = buildList {
            keyRows().takeIf { it.isNotEmpty() }?.let { add(SettingGroup(KEY_GROUP, if (authenticated && !failed) SettingTab.DEVICE else SettingTab.HOME, it)) }
            if (!ready) return@buildList
            if (pro) cycleRows().takeIf { it.isNotEmpty() }?.let { add(SettingGroup("noise", SettingTab.HOME, it)) }
            val rows = touchKeys.mapNotNull { (rowKey, target) -> choice(rowKey, target.attr, target.table) }
            val of = { prefix: String -> rows.filter { it.key.startsWith(prefix) || it.key.endsWith(prefix) } }
            if (pro) {
                rows.filter { !it.key.startsWith("touch_noise_") }.takeIf { it.isNotEmpty() }?.let { add(SettingGroup("oneplus_wm_fk", SettingTab.CONTROLS, it)) }
                rows.filter { it.key.startsWith("touch_noise_") }.takeIf { it.isNotEmpty() }?.let { add(SettingGroup("oneplus_wm_anc", SettingTab.CONTROLS, it)) }
            } else {
                for (side in listOf(LEFT, RIGHT)) of("_$side").takeIf { it.isNotEmpty() }?.let { add(SettingGroup("touch_$side", SettingTab.CONTROLS, it)) }
                rows.filter { it.key == "touch_hold_both_whole" }.takeIf { it.isNotEmpty() }?.let { add(SettingGroup("oneplus_touch_both", SettingTab.CONTROLS, it)) }
            }
            if (soundModes) attrs[ATTR_LOW_SOUND]?.let { v ->
                add(SettingGroup("oneplus_wm_sound", SettingTab.SOUND, listOf(Setting.Choice(SOUND_KEY, SOUND_EFFECTS.entries.firstOrNull { it.value == v }?.key, SOUND_EFFECTS.keys.toList()))))
            }
            if (lowSoundSwitch) attrs[ATTR_LOW_SOUND]?.let { add(SettingGroup("oneplus_bass", SettingTab.SOUND, listOf(Setting.Toggle(RealmeAirTalk.DYNAMIC_KEY, it == 1)))) }
            if (model.volumeEnhancer) attrs[ATTR_ENHANCE]?.let { add(SettingGroup("oneplus_enhancer", SettingTab.SOUND, listOf(Setting.Toggle(RealmeAirTalk.ENHANCER_KEY, it == 1)))) }
            attrs[ATTR_GAME]?.let { add(SettingGroup("oneplus_other", SettingTab.DEVICE, listOf(Setting.Toggle("game_mode", it == 1)))) }
        }

    /** The key's rows: what is wrong with it (none yet, or the earbuds refused it), a line to type a new one into and, once there is one, a button to remove it. */
    private fun keyRows(): List<Setting> = buildList {
        add(Setting.Information(KEY_STATE, if (key.isEmpty()) KEY_NEEDED else if (failed) KEY_WRONG else KEY_STORED))
        add(Setting.Text(KEY_ROW, "", KEY_MAX))
        if (key.isNotEmpty()) add(Setting.Action(KEY_REMOVE))
    }

    private fun choice(rowKey: String, attr: Int, functions: Map<String, Int>): Setting? {
        val v = attrs[attr] ?: return null
        return Setting.Choice(rowKey, functions.entries.firstOrNull { it.value == v }?.key, functions.keys.toList())
    }

    /** The touch rows of the family: each row's key, the attribute behind it and the functions it takes. */
    private class Target(val attr: Int, val table: Map<String, Int>)

    private val touchKeys: Map<String, Target> = buildMap {
        if (pro) {
            FK.forEachIndexed { i, g -> put("touch_${g}_whole", Target(FK_KEYS[i], FUNCTIONS)) }
            ANC_KEY.forEachIndexed { i, g -> put("touch_noise_${g}_whole", Target(ANC_KEYS[i], ANC_FUNCTIONS)) }
        } else {
            for ((side, base) in listOf(LEFT to LEFT_BASE, RIGHT to RIGHT_BASE)) EARBUD_GESTURES.forEachIndexed { i, g -> put("touch_${g}_$side", Target(base + i, FUNCTIONS)) }
            put("touch_hold_both_whole", Target(ATTR_BOTH, BOTH_FUNCTIONS))
        }
    }

    private fun cycleRows(): List<Setting> {
        val mask = attrs[ATTR_CYCLE] ?: return emptyList()
        return CYCLE.map { (rowKey, bit) -> Setting.Toggle(rowKey, mask and bit != 0) }
    }

    override fun start(): List<WmFrame> {
        if (key.isEmpty()) {
            log?.invoke("realme serial: no key yet, nothing is sent")
            return emptyList()
        }
        key.decodeToString().let { ReportPrivacy.addSecret(it) }
        return listOf(hello())
    }

    private fun hello(): WmFrame = WmFrame(CMD_HELLO, random().also { challenge = it })

    override fun poll(): List<WmFrame> = if (authenticated) listOf(INFO_READ) else emptyList()

    override fun allowed(message: WmFrame): Boolean {
        if (key.isEmpty()) return false
        val p = message.payload
        return when (message.cmd) {
            CMD_HELLO -> key.isNotEmpty() && p.size == 16
            CMD_AUTH -> key.isNotEmpty() && p.size == 33 && p[0].toInt() == AUTH_OK
            CMD_INFO -> p.contentEquals(INFO_READ.payload)
            CMD_SETTING -> p.size == 3 && p[0].toInt() == SET && valid(p[1].toInt() and 0xFF, p[2].toInt() and 0xFF)
            else -> false
        }
    }

    /** The attributes each family has (`getOneMoreTwsFunctionList`, `getLotusFunctionList`) and the values each takes. */
    private fun valid(attr: Int, value: Int): Boolean = when (attr) {
        in LEFT_BASE..LEFT_BASE + 2, in RIGHT_BASE..RIGHT_BASE + 2 -> !pro && value in FUNCTIONS.values
        ATTR_BOTH -> !pro && value in BOTH_FUNCTIONS.values
        ATTR_GAME -> value in 0..1
        ATTR_LOW_SOUND -> (family == "qs" && value in 0..1) || (family == "q2" && value in SOUND_EFFECTS.values) || (pro && value in setOf(0, 1, 2, 4))
        ATTR_ENHANCE -> model.volumeEnhancer && value in 0..1
        ATTR_STATUS -> pro && value in 1..3
        ATTR_CYCLE -> pro && value in 1..7
        in FK_KEYS -> pro && value in FUNCTIONS.values
        in ANC_KEYS -> pro && value in ANC_FUNCTIONS.values
        else -> false
    }

    override fun bytes(message: WmFrame): ByteArray = WmParser.encode(message.cmd, seq, message.payload)

    override fun takeOutbox(): List<WmFrame> = outbox.toList().also { outbox.clear() }

    override fun takeReadBacks(): List<WmFrame> = readBacks.distinct().also { readBacks.clear() }

    override fun answers(sent: WmFrame, got: Any): Boolean = (got as? WmFrame)?.cmd == sent.cmd

    override fun feed(bytes: ByteArray): Fed {
        val frames = parser.feed(bytes)
        var changed = false
        for (f in frames) {
            seq = (f.seq + 1) and 0xFF
            guarded { changed = receive(f.frame) || changed }
        }
        return Fed(changed, frames.map { it.frame })
    }

    private fun receive(frame: WmFrame): Boolean {
        val p = frame.payload
        // realme Link rejects a reply whose first byte is not a status of 0 or 10, except the notifications (SimpleSpp.T).
        if (frame.cmd != CMD_NOTIFY && p.isNotEmpty() && p[0].toInt() != 0 && p[0].toInt() != AUTH_OK) return false
        when (frame.cmd) {
            CMD_HELLO -> return handshake(p)
            CMD_AUTH -> {
                if (p.size < 2 || p[1].toInt() != AUTH_OK) {
                    failed = true
                    log?.invoke("realme serial handshake refused by the earbuds")
                    return false
                }
                authenticated = true
                outbox += INFO_READ
                return true
            }
            CMD_INFO -> return if (p.size > 1 && p[0].toInt() == 0) records(p, 1) else false
            CMD_NOTIFY -> return records(p, 0)
            CMD_SETTING -> {
                if (p.size < 2) return false
                if (p[1].toInt() != 0) {
                    readBacks += INFO_READ
                    return false
                }
                return if (p.size > 4) record(byteArrayOf(p[3], p[4])) else false
            }
        }
        return false
    }

    /** `status, HMAC(our challenge), their 16 bytes`: when ours checks out, the answer is the HMAC of theirs (`SimpleSpp.x`). */
    private fun handshake(p: ByteArray): Boolean {
        val mine = challenge
        if (mine == null || p.size < 49) return false
        if (!Hmac.sha256(key, mine).contentEquals(p.copyOfRange(1, 33))) {
            failed = true
            log?.invoke("realme serial handshake: the earbuds' proof does not match")
            return false
        }
        outbox += WmFrame(CMD_AUTH, byteArrayOf(AUTH_OK.toByte()) + Hmac.sha256(key, p.copyOfRange(33, 49)))
        challenge = null
        return false
    }

    /** Records of `length, attribute, value...`, the first length at [first] (`SimpleSpp.y` and `R`). */
    private fun records(p: ByteArray, first: Int): Boolean {
        var changed = false
        var at = first
        while (at < p.size) {
            val len = p[at].toInt() and 0xFF
            if (len <= 0 || at + 1 + len > p.size) break
            changed = record(p.copyOfRange(at + 1, at + 1 + len)) || changed
            at += len + 1
        }
        return changed
    }

    private fun record(r: ByteArray): Boolean {
        if (r.isEmpty()) return false
        val attr = r[0].toInt() and 0xFF
        val v = if (r.size > 1) r[1].toInt() and 0xFF else return false
        when (attr) {
            ATTR_VERSION -> {
                val text = r.drop(1).take(4).joinToString(".") { (it.toInt() and 0xFF).toString() }
                if (version == text) return false
                version = text
                state = state.copy(values = state.values + (Command.FIRMWARE_VERSION to Value.Text(text)))
                return true
            }
            ATTR_BATTERY -> {
                val values = mutableMapOf<Command, Value>()
                // Left, right, case; 0xFF is absent and bit 7 is charging (`SimpleSpp.m0`, case 3).
                for ((i, command) in listOf(Command.BATTERY_LEFT, Command.BATTERY_RIGHT, Command.BATTERY_CASE).withIndex()) {
                    val b = r.getOrNull(1 + i)?.toInt()?.and(0xFF) ?: continue
                    if (b == 0xFF) continue
                    if (pro && i > 0) continue
                    // The case reads 0 while both earbuds are out; realme Link hides it unless it is 1 to 100 (issue #452).
                    values[command] = Value.Number((b and 0x7F).takeIf { i < 2 || it in 1..100 })
                }
                if (values.all { state.values[it.key] == it.value }) return false
                state = state.copy(values = state.values + values)
                return true
            }
            ATTR_STATUS -> {
                val mode = ANC_STATUS.entries.firstOrNull { it.value == v }?.key ?: return false
                val number = Command.ANC_MODE.labels.entries.first { it.value == mode }.key
                if (state.values[Command.ANC_MODE] == Value.Number(number)) return false
                state = state.copy(values = state.values + (Command.ANC_MODE to Value.Number(number)))
                return true
            }
            in KNOWN -> {
                if (attrs[attr] == v) return false
                attrs[attr] = v
                return true
            }
        }
        return false
    }

    override fun set(command: Command, value: Int): List<WmFrame>? {
        if (command != Command.ANC_MODE || !pro || !ready) return null
        val mode = Command.ANC_MODE.labels[value] ?: return null
        val wire = ANC_STATUS[mode] ?: return null
        state = state.copy(values = state.values + (Command.ANC_MODE to Value.Number(value)))
        return write(ATTR_STATUS, wire)
    }

    override fun change(change: SettingChange): List<WmFrame>? {
        if (change is SettingChange.Choice && change.key == KEY_ROW) return newKey(change.option.trim())
        if (change is SettingChange.Press && change.key == KEY_REMOVE) return newKey("")
        if (!ready) return null
        when (change) {
            is SettingChange.Toggle -> when (change.key) {
                "game_mode" -> return if (ATTR_GAME in attrs) write(ATTR_GAME, if (change.on) 1 else 0) else null
                RealmeAirTalk.DYNAMIC_KEY -> return if (lowSoundSwitch && ATTR_LOW_SOUND in attrs) write(ATTR_LOW_SOUND, if (change.on) 1 else 0) else null
                RealmeAirTalk.ENHANCER_KEY -> return if (model.volumeEnhancer && ATTR_ENHANCE in attrs) write(ATTR_ENHANCE, if (change.on) 1 else 0) else null
                else -> {
                    val bit = CYCLE.firstOrNull { it.first == change.key }?.second ?: return null
                    val mask = attrs[ATTR_CYCLE] ?: return null
                    val next = if (change.on) mask or bit else mask and bit.inv()
                    // The app asks for the modes to switch between: at least two stay on, as in HeyMelody.
                    if (next.countOneBits() < 2) return null
                    return write(ATTR_CYCLE, next)
                }
            }
            is SettingChange.Choice -> {
                if (change.key == SOUND_KEY) return if (soundModes) SOUND_EFFECTS[change.option]?.let { write(ATTR_LOW_SOUND, it) } else null
                val target = touchKeys[change.key] ?: return null
                if (target.attr !in attrs) return null
                return target.table[change.option]?.let { write(target.attr, it) }
            }
            else -> return null
        }
    }

    /** The key the user typed (or none: they removed it): kept by the app, and the handshake starts over with it. Nothing about it goes to a log. */
    private fun newKey(text: String): List<WmFrame> {
        key = text.encodeToByteArray()
        keyChanged(key)
        if (text.isNotEmpty()) ReportPrivacy.addSecret(text)
        authenticated = false
        failed = false
        attrs.clear()
        challenge = null
        return if (key.isEmpty()) emptyList() else listOf(hello())
    }

    /** `02 attribute value` as command 4; the screens show it at once and the earbuds' own state is asked for again a moment later. */
    private fun write(attr: Int, value: Int): List<WmFrame> {
        attrs[attr] = value
        readBacks += INFO_READ
        return listOf(WmFrame(CMD_SETTING, byteArrayOf(SET.toByte(), attr.toByte(), value.toByte())))
    }

    override fun describe(message: WmFrame): String = "realme serial ${message.cmd.toString(16).padStart(2, '0')} ${message.payload.take(3).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }}"

    public companion object {
        public const val SOUND_KEY: String = "op_wm_sound_effect"

        /** The key's rows: a line to type it into, a button to remove it, and what state it is in ([KEY_NEEDED], [KEY_WRONG], [KEY_STORED]). */
        public const val KEY_ROW: String = "op_wm_key"
        public const val KEY_REMOVE: String = "op_wm_key_remove"
        public const val KEY_STATE: String = "op_wm_key_state"
        public const val KEY_GROUP: String = "oneplus_wm_key"
        public const val KEY_NEEDED: String = "needed"
        public const val KEY_WRONG: String = "wrong"
        public const val KEY_STORED: String = "stored"
        private const val KEY_MAX = 128

        internal const val CMD_HELLO = 1
        internal const val CMD_AUTH = 2
        internal const val CMD_INFO = 3
        internal const val CMD_SETTING = 4
        internal const val CMD_NOTIFY = 5
        private const val AUTH_OK = 10
        private const val SET = 2

        internal const val ATTR_VERSION = 0
        internal const val ATTR_BATTERY = 3
        internal const val ATTR_STATUS = 5
        internal const val ATTR_GAME = 6
        internal const val LEFT_BASE = 7
        internal const val RIGHT_BASE = 10
        internal const val ATTR_CYCLE = 21
        internal const val ATTR_BOTH = 24
        internal const val ATTR_LOW_SOUND = 25
        internal const val ATTR_ENHANCE = 26
        private val FK_KEYS = listOf(13, 14, 15, 16)
        private val ANC_KEYS = listOf(18, 19, 20)
        private val KNOWN = setOf(ATTR_GAME, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, ATTR_CYCLE, ATTR_BOTH, ATTR_LOW_SOUND, ATTR_ENHANCE)

        private const val LEFT = "left"
        private const val RIGHT = "right"
        private val EARBUD_GESTURES = listOf("double", "triple", "hold")
        private val FK = listOf("single", "double", "triple", "hold")
        private val ANC_KEY = listOf("double", "triple", "hold")
        private const val LOTUS_SOUND_EFFECT = "2.1.0.33"

        /** The functions of the app's key screens (`DeviceSettingsValue`): the phone's own words and the wire values. */
        internal val FUNCTIONS: Map<String, Int> = linkedMapOf("play_pause" to 1, "next" to 2, "previous" to 3, "voice_assistant" to 4, "none" to 0)
        internal val BOTH_FUNCTIONS: Map<String, Int> = linkedMapOf("game_mode" to 7, "none" to 0)
        internal val ANC_FUNCTIONS: Map<String, Int> = linkedMapOf("switch_device" to 6, "game_mode" to 7, "none" to 0)

        /** The sound effects (`ItemFactory`): the app's values 1, 2 and 4 are written as they are. */
        internal val SOUND_EFFECTS: Map<String, Int> = linkedMapOf("bass_boost_plus" to 1, "balanced" to 2, "bright" to 4)

        /** The ANC status values (`VoiceReductionType`): 1 noise reduction, 2 the default (off), 3 transparency. */
        private val ANC_STATUS: Map<String, Int> = linkedMapOf("anc" to 1, "off" to 2, "transparency" to 3)

        /** The modes of the cycle: bit 0 noise reduction, bit 1 the default, bit 2 transparency (`SimpleSpp.C0`). */
        private val CYCLE = listOf("cycle_anc" to 1, "cycle_off" to 2, "cycle_transparency" to 4)

        internal val INFO_READ = WmFrame(CMD_INFO, byteArrayOf(-1, -1, -1, -1))

        /** True when the dotted firmware [version] is at least [minimum] (`HeadsetUtil` compares them part by part). */
        internal fun atLeast(version: String, minimum: String): Boolean {
            val a = version.split('.').map { it.toIntOrNull() ?: 0 }
            val b = minimum.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return true
        }
    }
}

/** Frames of the serial protocol: `52 4D 56 cmd seq len16 payload crc16`; the checksum is the app's own routine over every byte before it. */
internal class WmParser {
    class Parsed(val seq: Int, val frame: WmFrame)

    private var buffer = ByteArray(0)

    fun feed(bytes: ByteArray): List<Parsed> {
        buffer += bytes
        val out = mutableListOf<Parsed>()
        while (true) {
            val start = (0..buffer.size - 3).firstOrNull { buffer[it].toInt() == 0x52 && buffer[it + 1].toInt() == 0x4D && buffer[it + 2].toInt() == 0x56 }
            if (start == null) {
                buffer = buffer.takeLast(2).toByteArray()
                return out
            }
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
            if (buffer.size < 9) return out
            val length = ((buffer[5].toInt() and 0xFF) shl 8) or (buffer[6].toInt() and 0xFF)
            val total = length + 9
            if (buffer.size < total) return out
            val frame = buffer.copyOfRange(0, total)
            buffer = buffer.copyOfRange(total, buffer.size)
            val crc = crc(frame)
            if (frame[total - 2] != (crc shr 8).toByte() || frame[total - 1] != crc.toByte()) continue
            out += Parsed(frame[4].toInt() and 0xFF, WmFrame(frame[3].toInt() and 0xFF, frame.copyOfRange(7, 7 + length)))
        }
    }

    companion object {
        /** `SimpleSpp.A(0, frame)`: over every byte but the last two. */
        fun crc(frame: ByteArray): Int {
            var i = 0
            for (n in 0 until frame.size - 2) {
                val a = (((i shl 8) or (i ushr 8)) and 0xFFFF) xor (frame[n].toInt() and 0xFF)
                val b = a xor ((a and 0xFF) shr 4)
                val c = b xor ((b shl 12) and 0xFFFF)
                i = c xor (0xFFFF and ((c and 0xFF) shl 5))
            }
            return i
        }

        fun encode(cmd: Int, seq: Int, payload: ByteArray): ByteArray {
            val frame = ByteArray(payload.size + 9)
            frame[0] = 0x52
            frame[1] = 0x4D
            frame[2] = 0x56
            frame[3] = cmd.toByte()
            frame[4] = seq.toByte()
            frame[5] = (payload.size shr 8).toByte()
            frame[6] = payload.size.toByte()
            payload.copyInto(frame, 7)
            val crc = crc(frame)
            frame[frame.size - 2] = (crc shr 8).toByte()
            frame[frame.size - 1] = crc.toByte()
            return frame
        }
    }
}

/** HMAC-SHA256 (RFC 2104) over the module's own SHA-256, which keeps this module free of java.*. */
internal object Hmac {
    fun sha256(key: ByteArray, message: ByteArray): ByteArray {
        val k = (if (key.size > 64) Sha256.digest(key) else key).copyOf(64)
        val inner = ByteArray(64) { (k[it].toInt() xor 0x36).toByte() }
        val outer = ByteArray(64) { (k[it].toInt() xor 0x5C).toByte() }
        return Sha256.digest(outer + Sha256.digest(inner + message))
    }
}
