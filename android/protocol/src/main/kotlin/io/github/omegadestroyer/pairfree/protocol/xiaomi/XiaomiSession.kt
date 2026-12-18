package io.github.omegadestroyer.pairfree.protocol.xiaomi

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
import kotlin.random.Random

/** The config items of the Xiaomi Earbuds app that are plain switches: one byte, 0 or 1. */
private class XiaomiSwitch(val key: String, val id: Int, val tab: SettingTab)

private val SWITCHES = listOf(
    XiaomiSwitch("xiaomi_auto_noise", 37, SettingTab.HOME),
    XiaomiSwitch("xiaomi_virtual_surround", 36, SettingTab.SOUND),
    XiaomiSwitch("xiaomi_auto_answer", 3, SettingTab.CONTROLS),
    XiaomiSwitch("xiaomi_low_latency", 47, SettingTab.DEVICE),
    XiaomiSwitch("xiaomi_adaptive_volume", 72, SettingTab.DEVICE),
    XiaomiSwitch("xiaomi_notify_sound", 58, SettingTab.DEVICE),
    XiaomiSwitch("xiaomi_personal_noise", 59, SettingTab.DEVICE),
)
private val SWITCH_IDS = SWITCHES.map { it.id }

private const val NOISE = 11
private const val SOUND_EFFECT = 7
private const val SCENE = 54
private const val NOISE_LEVEL_KEY = "xiaomi_noise_level"
private const val TRANSPARENCY_LEVEL_KEY = "xiaomi_transparency_level"
private const val SOUND_EFFECT_KEY = "xiaomi_sound_effect"
private const val SCENE_KEY = "xiaomi_scene"
private const val SCENE_MODE_KEY = "xiaomi_scene_mode"

/** The levels the app names (NoiseReductionVM): noise cancellation 0 balanced, 1 light, 2 deep, 4 wind resistance; transparency 0 regular, 1 voice, 2 ambient, 3 voice+. */
private val NOISE_LEVELS = listOf(0, 1, 2, 4)
private val TRANSPARENCY_LEVELS = listOf(0, 1, 2, 3)

/** The equalizer modes the app names (SoundEffectExtKt); which of them a model offers is the app's server list, so every named one is offered. */
private val SOUND_EFFECTS = listOf(0, 1, 5, 6, 7, 11, 12, 13, 14, 15, 16, 17, 18)
private val SCENE_MODES = listOf(1, 2, 3, 4, 5)

/** Every item this session reads. An item a model does not have answers with a single byte, which shows nothing. */
private val READ_IDS = listOf(NOISE, SOUND_EFFECT, SCENE) + SWITCH_IDS

/**
 * Xiaomi's and Redmi's earbuds, as the Xiaomi Earbuds app (com.mi.earphone 1.39.0) talks to them: a handshake (AUTH_CHECK, answered by [XiaomiAuth]), the
 * target info (name, version, batteries) and the config items. Messages are whole frames as bytes. Nothing but reads, the items above and the noise
 * mode goes out; reboot and the firmware update commands are not in [allowed].
 */
public class XiaomiSession(public val model: XiaomiModel?) : SessionTalk<ByteArray>() {
    private val parser = XiaomiParser()
    private var current: EarbudState = EarbudState()
    private var sequence = 0
    private var challenge: ByteArray? = null
    private val items = LinkedHashMap<Int, ByteArray>()
    private val readBacks = mutableListOf<ByteArray>()

    /** What the earbuds answered to the handshake, for the device report: null before an answer, then whether it matched [XiaomiAuth]. */
    public var authenticated: Boolean? = null
        private set

    /** The earbuds' own name and product id from the target info, for the device report. */
    public var name: String? = null
        private set
    public var product: String? = null
        private set

    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 2_500L, gapMs = 30L, resends = 1)

    private fun next(): Int {
        sequence = sequence % 255 + 1
        return sequence
    }

    private fun send(app: Int, opcode: Int, params: ByteArray = ByteArray(0)): ByteArray =
        XiaomiFrame.command(app, opcode, next(), params).bytes()

    private fun readTargetInfo(): ByteArray = send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.GET_TARGET_INFO, byteArrayOf(-1, -1, -1, -1))

    private fun readItems(ids: List<Int>): ByteArray =
        send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.GET_CONFIG, ids.flatMap { listOf((it shr 8).toByte(), it.toByte()) }.toByteArray())

    private fun writeItem(id: Int, value: ByteArray): ByteArray =
        send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.SET_CONFIG, XiaomiItem(id, value).bytes())

    override val groups: List<SettingGroup>
        get() = SettingTab.entries.mapNotNull { tab ->
            val rows = buildList {
                val noise = items[NOISE]?.takeIf { it.size >= 2 }
                if (tab == SettingTab.HOME && noise != null) {
                    val mode = noise[0].toInt() and 0xFF
                    val level = noise[1].toInt() and 0xFF
                    if (mode == 1) add(Setting.Choice(NOISE_LEVEL_KEY, level.toString(), (NOISE_LEVELS + level).distinct().map(Int::toString)))
                    if (mode == 2) add(Setting.Choice(TRANSPARENCY_LEVEL_KEY, level.toString(), (TRANSPARENCY_LEVELS + level).distinct().map(Int::toString)))
                }
                for (switch in SWITCHES) {
                    val value = items[switch.id]
                    if (switch.tab == tab && value != null && value.size == 1) add(Setting.Toggle(switch.key, value[0].toInt() == 1))
                }
                if (tab == SettingTab.SOUND) {
                    items[SOUND_EFFECT]?.singleOrNull()?.let { mode ->
                        val id = mode.toInt() and 0xFF
                        if (id in SOUND_EFFECTS) add(Setting.Choice(SOUND_EFFECT_KEY, id.toString(), SOUND_EFFECTS.map(Int::toString)))
                    }
                    items[SCENE]?.takeIf { it.isNotEmpty() }?.let { scene ->
                        val on = scene[0].toInt() == 1
                        add(Setting.Toggle(SCENE_KEY, on))
                        val mode = scene.getOrNull(1)?.toInt()?.and(0xFF)
                        if (on && mode != null && mode in SCENE_MODES) add(Setting.Choice(SCENE_MODE_KEY, mode.toString(), SCENE_MODES.map(Int::toString)))
                    }
                }
            }
            rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("xiaomi_settings", tab, it) }
        }

    override fun start(): List<ByteArray> {
        val random = Random.nextBytes(16)
        challenge = random
        return listOf(
            send(XiaomiFrame.APP_AUTH, XiaomiFrame.AUTH_CHECK, byteArrayOf(1) + random),
            send(XiaomiFrame.APP_AUTH, XiaomiFrame.AUTH_SEND_RESULT, byteArrayOf(1, 0)),
            readTargetInfo(),
            readItems(READ_IDS),
        )
    }

    override fun poll(): List<ByteArray> = listOf(readTargetInfo(), readItems(listOf(NOISE)))

    override fun allowed(message: ByteArray): Boolean {
        val frame = XiaomiFrame.parse(message) ?: return false
        if (!frame.isCommand) return false
        return when (frame.opcode) {
            XiaomiFrame.AUTH_CHECK, XiaomiFrame.AUTH_SEND_RESULT -> frame.app == XiaomiFrame.APP_AUTH
            XiaomiFrame.GET_TARGET_INFO, XiaomiFrame.GET_CONFIG -> frame.app == XiaomiFrame.APP_SETTINGS
            XiaomiFrame.SET_TARGET_INFO -> {
                val body = frame.body
                frame.app == XiaomiFrame.APP_SETTINGS && body.size == 3 && body[0].toInt() == 2 && body[1].toInt() == 4 &&
                    body[2].toInt() in 0..2 && (items[NOISE]?.size ?: 0) >= 2
            }
            XiaomiFrame.SET_CONFIG -> frame.app == XiaomiFrame.APP_SETTINGS && writeAllowed(XiaomiItem.parse(frame.body))
            else -> false
        }
    }

    private fun writeAllowed(written: List<XiaomiItem>): Boolean {
        val item = written.singleOrNull() ?: return false
        val value = item.value
        val before = items[item.id] ?: return false
        return when (item.id) {
            in SWITCH_IDS -> value.size == 1 && value[0].toInt() in 0..1
            SOUND_EFFECT -> value.size == 1 && (value[0].toInt() and 0xFF) in SOUND_EFFECTS
            SCENE -> (value.size == 1 && value[0].toInt() == 0) ||
                (value.size == 2 && value[0].toInt() == 1 && value[1].toInt() in SCENE_MODES)
            // A level is set while its mode is the one in force, as the app does.
            NOISE -> value.size == 2 && before.size >= 2 && value[0] == before[0] && value[0].toInt() in 1..2 &&
                value[1].toInt() in (if (value[0].toInt() == 1) NOISE_LEVELS else TRANSPARENCY_LEVELS)
            else -> false
        }
    }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val reply = got as? XiaomiFrame ?: return false
        val frame = XiaomiFrame.parse(sent) ?: return false
        return reply.opcode == frame.opcode && reply.sequence == frame.sequence
    }

    override fun feed(bytes: ByteArray): Fed {
        val frames = parser.feed(bytes)
        var changed = false
        val now = mutableListOf<ByteArray>()
        for (frame in frames) guarded {
            changed = (if (frame.isCommand) receiveCommand(frame, now) else receiveAnswer(frame)) || changed
        }
        return Fed(changed, frames.filter { !it.isCommand }, now)
    }

    /** What the earbuds start themselves: their own challenge, which is answered and followed by the pair result, and a changed item. */
    private fun receiveCommand(frame: XiaomiFrame, now: MutableList<ByteArray>): Boolean {
        when (frame.opcode) {
            XiaomiFrame.AUTH_CHECK -> {
                val body = frame.body
                if (frame.app != XiaomiFrame.APP_AUTH || body.size < 17) return false
                now += XiaomiFrame.answer(frame, byteArrayOf(1) + XiaomiAuth.response(body.copyOfRange(1, 17))).bytes()
                now += send(XiaomiFrame.APP_AUTH, XiaomiFrame.AUTH_SEND_RESULT, byteArrayOf(1, 0))
                return false
            }
            XiaomiFrame.NOTIFY_CONFIG -> {
                val changed = XiaomiItem.parse(frame.body).fold(false) { acc, item -> apply(item) || acc }
                if (frame.wantsAnswer) now += XiaomiFrame.answer(frame).bytes()
                return changed
            }
        }
        return false
    }

    private fun receiveAnswer(frame: XiaomiFrame): Boolean {
        if (frame.status != 0) return false
        return when (frame.opcode) {
            XiaomiFrame.AUTH_CHECK -> {
                val body = frame.body
                val mine = challenge
                authenticated = mine != null && body.size >= 17 && body.copyOfRange(1, 17).contentEquals(XiaomiAuth.response(mine))
                false
            }
            XiaomiFrame.GET_TARGET_INFO -> receiveTargetInfo(XiaomiTargetInfo.parse(frame.body))
            XiaomiFrame.GET_CONFIG -> XiaomiItem.parse(frame.body).fold(false) { acc, item -> apply(item) || acc }
            else -> false
        }
    }

    private fun receiveTargetInfo(info: XiaomiTargetInfo): Boolean {
        var changed = false
        name = info.name ?: name
        val vendor = info.vendor
        val id = info.product
        if (vendor != null && id != null) product = vendor.toString(16).padStart(4, '0') + ":" + id.toString(16).padStart(4, '0')
        info.version?.let { changed = put(Command.FIRMWARE_VERSION, Value.Text(it)) || changed }
        val levels = info.batteries
        levels[0]?.let { changed = put(Command.BATTERY_LEFT, Value.Number(it.percent)) || changed }
        levels[1]?.let { changed = put(Command.BATTERY_RIGHT, Value.Number(it.percent)) || changed }
        levels[2]?.let { changed = put(Command.BATTERY_CASE, Value.Number(it.percent)) || changed }
        return changed
    }

    private fun apply(item: XiaomiItem): Boolean {
        val before = items[item.id]
        items[item.id] = item.value
        var changed = before == null || !before.contentEquals(item.value)
        if (item.id == NOISE && item.value.size >= 2) {
            val mode = item.value[0].toInt() and 0xFF
            if (mode in 0..2) changed = put(Command.ANC_MODE, Value.Number(mode)) || changed
        }
        return changed
    }

    private fun put(command: Command, value: Value): Boolean {
        if (current.values[command] == value) return false
        current = current.copy(values = current.values + (command to value))
        return true
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || !current.supports(command) || value !in 0..2) return null
        val frame = send(XiaomiFrame.APP_SETTINGS, XiaomiFrame.SET_TARGET_INFO, byteArrayOf(2, 4, value.toByte()))
        if (!allowed(frame)) return null
        readBacks += readItems(listOf(NOISE))
        put(Command.ANC_MODE, Value.Number(value))
        items[NOISE]?.let { before -> items[NOISE] = byteArrayOf(value.toByte(), before[1]) }
        return listOf(frame)
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val mode = items[NOISE]?.getOrNull(0)?.toInt()
        val write: ByteArray = when {
            change is SettingChange.Toggle && change.key == SCENE_KEY -> {
                val kept = items[SCENE]?.getOrNull(1)?.toInt()?.takeIf { it in SCENE_MODES } ?: 1
                writeItem(SCENE, if (change.on) byteArrayOf(1, kept.toByte()) else byteArrayOf(0))
            }
            change is SettingChange.Toggle -> {
                val switch = SWITCHES.firstOrNull { it.key == change.key } ?: return null
                writeItem(switch.id, byteArrayOf(if (change.on) 1 else 0))
            }
            change is SettingChange.Choice -> {
                val option = change.option.toIntOrNull() ?: return null
                when {
                    change.key == NOISE_LEVEL_KEY && mode == 1 -> writeItem(NOISE, byteArrayOf(1, option.toByte()))
                    change.key == TRANSPARENCY_LEVEL_KEY && mode == 2 -> writeItem(NOISE, byteArrayOf(2, option.toByte()))
                    change.key == SOUND_EFFECT_KEY -> writeItem(SOUND_EFFECT, byteArrayOf(option.toByte()))
                    change.key == SCENE_MODE_KEY -> writeItem(SCENE, byteArrayOf(1, option.toByte()))
                    else -> return null
                }
            }
            else -> return null
        }
        if (!allowed(write)) return null
        val item = XiaomiItem.parse(checkNotNull(XiaomiFrame.parse(write)).body).single()
        items[item.id] = item.value
        readBacks += readItems(listOf(item.id))
        return listOf(write)
    }

    override fun takeReadBacks(): List<ByteArray> = readBacks.toList().also { readBacks.clear() }

    override fun describe(message: ByteArray): String? {
        val frame = XiaomiFrame.parse(message) ?: return null
        val what = OPCODES[frame.opcode] ?: "opcode " + frame.opcode.toString(16)
        val ids = when (frame.opcode) {
            XiaomiFrame.SET_CONFIG -> XiaomiItem.parse(frame.body).map { it.id }
            XiaomiFrame.GET_CONFIG -> frame.body.toList().chunked(2).filter { it.size == 2 }.map { (it[0].toInt() and 0xFF shl 8) or (it[1].toInt() and 0xFF) }
            else -> emptyList()
        }
        return what + ids.joinToString("") { " " + (ITEMS[it] ?: it.toString()) }
    }
}

/** The names the connection report uses for what goes out: the table's ids (data/xiaomi/commands.json). */
private val OPCODES = mapOf(
    XiaomiFrame.GET_TARGET_INFO to XiaomiCommands.OP_GET_TARGET_INFO,
    XiaomiFrame.SET_TARGET_INFO to XiaomiCommands.OP_SET_TARGET_INFO,
    XiaomiFrame.SET_CONFIG to XiaomiCommands.OP_SET_DEVICE_CONFIG,
    XiaomiFrame.GET_CONFIG to XiaomiCommands.OP_GET_DEVICE_CONFIG,
    XiaomiFrame.NOTIFY_CONFIG to XiaomiCommands.OP_NOTIFY_DEVICE_CONFIG,
    XiaomiFrame.AUTH_CHECK to XiaomiCommands.OP_AUTH_CHECK,
    XiaomiFrame.AUTH_SEND_RESULT to XiaomiCommands.OP_AUTH_SEND_CALC_RESULT,
)

private val ITEMS = mapOf(
    3 to XiaomiCommands.CONFIG_AUTO_ANSWER,
    SOUND_EFFECT to XiaomiCommands.CONFIG_SOUND_EFFECT,
    NOISE to XiaomiCommands.CONFIG_NOISE_LEVEL,
    36 to XiaomiCommands.CONFIG_VIRTUAL_SURROUND,
    37 to XiaomiCommands.CONFIG_AUTO_NOISE,
    47 to XiaomiCommands.CONFIG_LOW_LATENCY,
    SCENE to XiaomiCommands.CONFIG_SCENE_RENDERING,
    58 to XiaomiCommands.CONFIG_NOTIFY_SOUND,
    59 to XiaomiCommands.CONFIG_PERSONALIZED_NOISE,
    72 to XiaomiCommands.CONFIG_ADAPTIVE_VOLUME,
)
