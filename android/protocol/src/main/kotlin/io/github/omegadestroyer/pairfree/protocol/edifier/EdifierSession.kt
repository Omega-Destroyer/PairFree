package io.github.omegadestroyer.pairfree.protocol.edifier

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.PowerActions
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * Edifier's EC frames (docs/edifier/PROTOCOL.md; CommandBean.kt, CommandManager.kt, CommandFrameUtil.kt). The app always
 * sends header 0xAA; the earbuds answer with 0xBB or 0xCC. Byte 1 is the app code (0xEC for every command PairFree sends;
 * 0xED commands exist but none are built), byte 2 the command index, bytes 3-4 the big-endian payload length, then the
 * payload (every byte XOR 0xA5 when [encrypted], CommandManager.encryptPayload/decryptPayload: obfuscation, not a key),
 * then a 1-byte checksum, the sum of every earlier byte (CommandManager.addCRC). [EdifierDevices.V1] lists the models
 * whose app instead uses an older, shorter frame (bleVersion 1): not built here (data/completeness.json edifier-v1-frame).
 *
 * A message here, before [bytes] frames it, is `[appCode, commandIndex, ...payload]`.
 */
public class EdifierSession(
    /** True for a true-wireless pair (battery over [EdifierCommands.BATTERY_TWS]); false for a single speaker, headphone or neckband ([EdifierCommands.BATTERY_SINGLE]). */
    public val isTws: Boolean,
    /** The model's [EdifierDevices.ENCRYPTED] flag. */
    private val encrypted: Boolean = false,
) : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 1_500L, gapMs = 50L, pollMs = 30_000L)

    private val flags = mutableMapOf<String, Int>()
    private var bluetoothName: String? = null
    private var bluetoothAddress: String? = null
    private var autoOffMinutes: Int? = null
    private var buffer = ByteArray(0)

    override fun start(): List<ByteArray> = listOf(
        ec(batteryCommand.get),
        ec(cmd(EdifierCommands.BLUETOOTH_NAME).get),
        ec(cmd(EdifierCommands.BLUETOOTH_ADDRESS).get),
        ec(cmd(EdifierCommands.VOICE_CONTROL).get),
        ec(cmd(EdifierCommands.LDAC).get),
        ec(cmd(EdifierCommands.LHDC).get),
        ec(cmd(EdifierCommands.WIND_NOISE_REDUCTION).get),
        ec(cmd(EdifierCommands.HEARING_PROTECTION).get),
        ec(cmd(EdifierCommands.IN_EAR_DETECTION).get),
        ec(cmd(EdifierCommands.MULTIPOINT).get),
        ec(cmd(EdifierCommands.NO_AUDIO_AUTO_OFF).get),
        ec(cmd(EdifierCommands.AUTO_POWER_OFF).get),
        ec(cmd(EdifierCommands.SMART_LIGHT).get),
    )

    override fun poll(): List<ByteArray> = listOf(ec(batteryCommand.get))

    private val batteryCommand: EdifierCommand get() = cmd(if (isTws) EdifierCommands.BATTERY_TWS else EdifierCommands.BATTERY_SINGLE)

    override fun bytes(message: ByteArray): ByteArray {
        val appCode = message[0].toInt() and 0xFF
        val index = message[1].toInt() and 0xFF
        val inner = message.copyOfRange(2, message.size)
        val payload = if (encrypted) xor(inner) else inner
        val len = payload.size
        val head = byteArrayOf(HEADER_SEND, appCode.toByte(), index.toByte(), ((len shr 8) and 0xFF).toByte(), (len and 0xFF).toByte())
        val body = head + payload
        val checksum = (body.fold(0) { acc, b -> acc + (b.toInt() and 0xFF) } and 0xFF).toByte()
        return body + checksum
    }

    override fun feed(bytes: ByteArray): Fed {
        val before = state
        val oldGroups = groups
        guarded { consume(bytes) }
        return Fed(state != before || groups != oldGroups)
    }

    private fun consume(bytes: ByteArray) {
        buffer += bytes
        while (true) {
            val start = buffer.indexOfFirst { (it.toInt() and 0xFF) in VALID_HEADERS }
            if (start < 0) { buffer = ByteArray(0); return }
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
            if (buffer.size < 6) return
            val appCode = buffer[1].toInt() and 0xFF
            if (appCode != APP_CODE_EC && appCode != APP_CODE_ED) { buffer = buffer.copyOfRange(1, buffer.size); continue }
            val len = ((buffer[3].toInt() and 0xFF) shl 8) or (buffer[4].toInt() and 0xFF)
            val total = len + 6
            if (total > buffer.size) {
                if (total > MAX_FRAME) buffer = buffer.copyOfRange(1, buffer.size) else return
                continue
            }
            val frame = buffer.copyOfRange(0, total)
            buffer = buffer.copyOfRange(total, buffer.size)
            val sum = frame.copyOfRange(0, total - 1).fold(0) { acc, b -> acc + (b.toInt() and 0xFF) } and 0xFF
            if (sum != (frame[total - 1].toInt() and 0xFF)) continue
            val index = frame[2].toInt() and 0xFF
            val raw = frame.copyOfRange(5, 5 + len)
            read(index, if (encrypted) xor(raw) else raw)
        }
    }

    private fun read(index: Int, payload: ByteArray) {
        when (index) {
            batteryCommand.get -> if (isTws) readTwsBattery(payload) else readSingleBattery(payload)
            cmd(EdifierCommands.BLUETOOTH_NAME).get -> bluetoothName = decodeName(payload)
            cmd(EdifierCommands.BLUETOOTH_ADDRESS).get -> if (payload.size == 6) {
                bluetoothAddress = payload.joinToString(":") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
            }
            cmd(EdifierCommands.VOICE_CONTROL).get -> toggle(VOICE_CONTROL, payload)
            cmd(EdifierCommands.LHDC).get -> toggle(LHDC, payload)
            cmd(EdifierCommands.WIND_NOISE_REDUCTION).get -> toggle(WIND_NOISE_REDUCTION, payload)
            cmd(EdifierCommands.NO_AUDIO_AUTO_OFF).get -> toggle(NO_AUDIO_AUTO_OFF, payload)
            cmd(EdifierCommands.LDAC).get -> sharedSwitch(Command.LDAC, payload)
            cmd(EdifierCommands.HEARING_PROTECTION).get -> sharedSwitch(Command.HEARING_PROTECTION, payload)
            cmd(EdifierCommands.IN_EAR_DETECTION).get -> sharedSwitch(Command.IN_EAR_DETECTION, payload)
            cmd(EdifierCommands.MULTIPOINT).get -> sharedSwitch(Command.MULTIPOINT, payload)
            cmd(EdifierCommands.AUTO_POWER_OFF).get -> if (payload.size >= 2) {
                autoOffMinutes = ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)
            }
            cmd(EdifierCommands.SMART_LIGHT).get -> if (payload.size >= 2) toggle(SMART_LIGHT, payload.copyOfRange(1, 2))
        }
    }

    /**
     * CommandParserHelper.parseTWSBattery: byte 0 is a peer code (1 left only, 2 right only, 3 both, 4 a single non-TWS
     * device, 5 a speaker, 8/9 one earbud doubled); bytes 1-2 are the left and right percentages, 3 the case. Only the
     * clear one-or-both codes are shown; 4/5/8/9 are rarer shapes this reading has not confirmed.
     */
    private fun readTwsBattery(p: ByteArray) {
        if (p.size < 3) return
        val peer = p[0].toInt() and 0xFF
        if (peer == 1 || peer == 3) numberIfPercent(Command.BATTERY_LEFT, p[1])
        if (peer == 2 || peer == 3) numberIfPercent(Command.BATTERY_RIGHT, p[2])
        if (p.size >= 4) numberIfPercent(Command.BATTERY_CASE, p[3])
    }

    /** CommandParserHelper.parseBattery: a single speaker, headphone or neckband answers one percentage byte. */
    private fun readSingleBattery(p: ByteArray) {
        if (p.isNotEmpty()) numberIfPercent(Command.BATTERY_LEFT, p[0])
    }

    private fun numberIfPercent(command: Command, byte: Byte) {
        val v = byte.toInt() and 0xFF
        if (v in 0..100) publish(command, Value.Number(v))
    }

    private fun sharedSwitch(command: Command, payload: ByteArray) {
        if (payload.isEmpty()) return
        val v = payload[0].toInt() and 0xFF
        if (v in 0..1) publish(command, Value.Switch(v == 1))
    }

    private fun toggle(key: String, payload: ByteArray) {
        if (payload.isEmpty()) return
        val v = payload[0].toInt() and 0xFF
        if (v in 0..1) flags[key] = v
    }

    private fun publish(command: Command, value: Value) {
        current = current.copy(values = current.values + (command to value))
    }

    /** BleNameRectifyUtil.parseName: UTF-8 text; PairFree's UTF-8 decoder substitutes a replacement character for a malformed byte instead of dropping it. */
    private fun decodeName(payload: ByteArray): String = if (payload.isEmpty()) "" else payload.decodeToString()

    override val groups: List<SettingGroup> get() = buildList {
        val device = buildList {
            bluetoothName?.let { add(Setting.Information(BLUETOOTH_NAME, it)) }
            bluetoothAddress?.let { add(Setting.Information(BLUETOOTH_ADDRESS, it)) }
            flags[VOICE_CONTROL]?.let { add(Setting.Toggle(VOICE_CONTROL, it == 1)) }
            flags[LHDC]?.let { add(Setting.Toggle(LHDC, it == 1)) }
            flags[WIND_NOISE_REDUCTION]?.let { add(Setting.Toggle(WIND_NOISE_REDUCTION, it == 1)) }
            flags[NO_AUDIO_AUTO_OFF]?.let { add(Setting.Toggle(NO_AUDIO_AUTO_OFF, it == 1)) }
            flags[SMART_LIGHT]?.let { add(Setting.Toggle(SMART_LIGHT, it == 1)) }
            autoOffMinutes?.let { m ->
                add(Setting.Information(AUTO_POWER_OFF_MINUTES, m.toString()))
                if (m > 0) add(Setting.Action(AUTO_POWER_OFF_CANCEL))
            }
            add(Setting.Action(DISCONNECT))
        }
        if (device.isNotEmpty()) add(SettingGroup("connection", SettingTab.DEVICE, device))
        add(SettingGroup(PowerActions.GROUP, SettingTab.DEVICE, listOf(Setting.Action(PowerActions.POWER_OFF))))
    }

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command !in current.values) return null
        if (value !in 0..1) return null
        val c = when (command) {
            Command.LDAC -> cmd(EdifierCommands.LDAC)
            Command.HEARING_PROTECTION -> cmd(EdifierCommands.HEARING_PROTECTION)
            Command.IN_EAR_DETECTION -> cmd(EdifierCommands.IN_EAR_DETECTION)
            Command.MULTIPOINT -> cmd(EdifierCommands.MULTIPOINT)
            else -> return null
        }
        val setIndex = c.set ?: return null
        return listOf(ec(setIndex, value), ec(c.get))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (change is SettingChange.Toggle) {
            val c = TOGGLE_COMMANDS[change.key] ?: return null
            if (change.key !in flags) return null
            val value = if (change.on) 1 else 0
            val setIndex = c.set ?: return null
            return if (change.key == SMART_LIGHT) listOf(ec(setIndex, 0, value), ec(c.get)) else listOf(ec(setIndex, value), ec(c.get))
        }
        if (change is SettingChange.Press) {
            return when (change.key) {
                AUTO_POWER_OFF_CANCEL -> if (autoOffMinutes != null) {
                    autoOffMinutes = 0
                    listOf(ec(cmd(EdifierCommands.AUTO_POWER_OFF_CANCEL).get))
                } else null
                DISCONNECT -> listOf(ec(cmd(EdifierCommands.DISCONNECT).get))
                PowerActions.POWER_OFF -> listOf(ec(cmd(EdifierCommands.POWER_OFF).get))
                else -> null
            }
        }
        return null
    }

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 2) return false
        val index = message[1].toInt() and 0xFF
        if (index == cmd(EdifierCommands.FACTORY_RESET).get) return false
        if (start().any { it.contentEquals(message) }) return true
        if (message.size == 2 && (index == cmd(EdifierCommands.POWER_OFF).get || index == cmd(EdifierCommands.DISCONNECT).get)) return true
        if (message.size == 2 && index == cmd(EdifierCommands.AUTO_POWER_OFF_CANCEL).get && autoOffMinutes != null) return true
        for (command in listOf(Command.LDAC, Command.HEARING_PROTECTION, Command.IN_EAR_DETECTION, Command.MULTIPOINT)) {
            if (command !in current.values) continue
            if (set(command, 0)?.any { it.contentEquals(message) } == true) return true
            if (set(command, 1)?.any { it.contentEquals(message) } == true) return true
        }
        for (key in TOGGLE_COMMANDS.keys) {
            if (key !in flags) continue
            if (change(SettingChange.Toggle(key, true))?.any { it.contentEquals(message) } == true) return true
            if (change(SettingChange.Toggle(key, false))?.any { it.contentEquals(message) } == true) return true
        }
        return false
    }

    /** [EdifierCommands]'s `BATTERY_TWS` etc. are the command's id string; look up its [EdifierCommand]. */
    private fun cmd(id: String): EdifierCommand = COMMANDS_BY_ID.getValue(id)

    private fun ec(index: Int, vararg payload: Int): ByteArray =
        byteArrayOf(APP_CODE_EC.toByte(), index.toByte()) + payload.map(Int::toByte).toByteArray()

    private fun xor(data: ByteArray): ByteArray = ByteArray(data.size) { (data[it].toInt() xor ENCRYPTION_XOR).toByte() }

    private companion object {
        const val HEADER_SEND: Byte = 0xAA.toByte()
        const val APP_CODE_EC = 236
        const val APP_CODE_ED = 237
        const val ENCRYPTION_XOR = 0xA5
        const val MAX_FRAME = 1024
        val VALID_HEADERS = setOf(0xAA, 0xBB, 0xCC)

        const val BLUETOOTH_NAME = "edifier_bluetooth_name"
        const val BLUETOOTH_ADDRESS = "edifier_bluetooth_address"
        const val VOICE_CONTROL = "edifier_voice_control"
        const val LHDC = "edifier_lhdc"
        const val WIND_NOISE_REDUCTION = "edifier_wind_noise_reduction"
        const val NO_AUDIO_AUTO_OFF = "edifier_no_audio_auto_off"
        const val SMART_LIGHT = "edifier_smart_light"
        const val AUTO_POWER_OFF_MINUTES = "edifier_auto_power_off_minutes"
        const val AUTO_POWER_OFF_CANCEL = "edifier_auto_power_off_cancel"
        const val DISCONNECT = "edifier_disconnect"

        val COMMANDS_BY_ID: Map<String, EdifierCommand> = EdifierCommands.ALL.associateBy { it.id }

        val TOGGLE_COMMANDS: Map<String, EdifierCommand> = mapOf(
            VOICE_CONTROL to COMMANDS_BY_ID.getValue(EdifierCommands.VOICE_CONTROL),
            LHDC to COMMANDS_BY_ID.getValue(EdifierCommands.LHDC),
            WIND_NOISE_REDUCTION to COMMANDS_BY_ID.getValue(EdifierCommands.WIND_NOISE_REDUCTION),
            NO_AUDIO_AUTO_OFF to COMMANDS_BY_ID.getValue(EdifierCommands.NO_AUDIO_AUTO_OFF),
            SMART_LIGHT to COMMANDS_BY_ID.getValue(EdifierCommands.SMART_LIGHT),
        )
    }
}
