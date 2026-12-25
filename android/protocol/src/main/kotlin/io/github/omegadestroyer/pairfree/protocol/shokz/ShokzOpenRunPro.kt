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

/**
 * The OpenRun Pro's small GAIA dialect (family B; `OpenRunProSppCmdUtil`, FINDINGS.md section 1, vendor id `0x000A`), on the
 * standard serial service: `FF 01 00 <len> 00 0A <cmd hi> <cmd lo> <payload>`, replies with bit 15 of the command set, a status
 * byte at offset 8 and the value from offset 9. Never sent: `02 04` (power off, NEVER_SEND). Not tried on any device.
 */
public class ShokzOpenRunProSession : SessionTalk<ByteArray>(), BandEq {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 100L, pollMs = 30_000L)

    private val rows = LinkedHashMap<String, Setting>()
    private var pending = ByteArray(0)
    public var received: Int = 0
        private set

    private var eqMode: Int? = null
    private var eqKnown: Boolean = false

    override val eqBandsHz: List<Int> get() = emptyList()
    override val eqRangeDb: Int = 0
    override val eqPresetNames: List<String> = listOf("standard", "vocal", "earplug")
    override val eqConfirmed: Boolean get() = false
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqReport: BandEqReport? get() = if (eqKnown) BandEqReport(eqPresetNames.getOrNull(eqMode ?: -1), null) else null
    override val eq: Any? get() = eqReport

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val mode = eqPresetNames.indexOf(name).takeIf { it >= 0 } ?: return null
        eqMode = mode
        eqKnown = true
        return listOf(frame(CMD_EQ_SET, byteArrayOf(mode.toByte())), frame(CMD_EQ_GET, ByteArray(0)))
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = null

    override val groups: List<SettingGroup>
        get() {
            val held = listOf(ShokzKeys.VOLUME, ShokzKeys.PROMPT_LANGUAGE, ShokzKeys.MULTIPOINT, ShokzKeys.START_PAIRING, ShokzKeys.PAIRED_DEVICES).mapNotNull { rows[it] }
            return if (held.isEmpty()) emptyList() else listOf(SettingGroup("shokz_openrunpro", SettingTab.DEVICE, held))
        }

    override fun start(): List<ByteArray> = listOf(
        frame(CMD_DEVICE_TYPE, ByteArray(0)), frame(CMD_FIRMWARE, ByteArray(0)), frame(CMD_BATTERY, ByteArray(0)),
        frame(CMD_EQ_GET, ByteArray(0)), frame(CMD_VOLUME_GET, ByteArray(0)), frame(CMD_LANGUAGE_GET, ByteArray(0)),
        frame(CMD_MULTIPOINT_GET, ByteArray(0)), frame(CMD_PAIRED_DEVICES, ByteArray(0)),
    )

    override fun poll(): List<ByteArray> = listOf(frame(CMD_BATTERY, ByteArray(0)))

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String = message.hexLine()

    override fun allowed(message: ByteArray): Boolean {
        val p = ShokzGaiaFrame.parse(message) ?: return false
        return !p.isReply && p.command != CMD_POWER_OFF
    }

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val p = ShokzGaiaFrame.parse(sent) ?: return false
        return got == p.command
    }

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        pending += bytes
        var changed = false
        val answers = ArrayList<Any>()
        while (true) {
            val (frame, rest) = ShokzGaiaFrame.take(pending) ?: break
            pending = rest
            guarded {
                val p = ShokzGaiaFrame.parse(frame) ?: return@guarded
                if (!p.isReply) return@guarded
                answers.add(p.command)
                if (p.status != 0) return@guarded
                when (p.command) {
                    CMD_FIRMWARE -> changed = setText(Command.FIRMWARE_VERSION, p.value.decodeToString().trim('\u0000')) || changed
                    CMD_BATTERY -> if (p.value.size >= 2) {
                        val mv = ((p.value[0].toInt() and 0xFF) shl 8) or (p.value[1].toInt() and 0xFF)
                        changed = setNumber(Command.BATTERY_LEFT, millivoltsToPercent(mv)) || changed
                    }
                    CMD_EQ_GET -> if (p.value.isNotEmpty()) { eqMode = p.value[0].toInt() and 0xFF; eqKnown = true }
                    CMD_VOLUME_GET -> if (p.value.isNotEmpty()) changed = level(ShokzKeys.VOLUME, p.value[0].toInt() and 0xFF, 0, 16) || changed
                    CMD_LANGUAGE_GET -> if (p.value.isNotEmpty()) {
                        val v = p.value[0].toInt() and 0xFF
                        LANGUAGES.getOrNull(v)?.let { changed = choice(ShokzKeys.PROMPT_LANGUAGE, it, LANGUAGES) || changed }
                    }
                    CMD_MULTIPOINT_GET -> if (p.value.isNotEmpty()) changed = toggle(ShokzKeys.MULTIPOINT, (p.value[0].toInt() and 0xFF) == 1) || changed
                    CMD_PAIRED_DEVICES -> changed = info(ShokzKeys.PAIRED_DEVICES, (p.value.getOrNull(0)?.toInt()?.and(0xFF) ?: 0).toString()) || changed
                }
            }
        }
        return Fed(changed, answers)
    }

    /** The app's own millivolts-to-percent curve (`assets/power_map/power_map.txt`, read in the base APK): index `i` of [POWER_MAP_MV] is `i` percent, so this interpolates between the two points either side of [mv]. */
    private fun millivoltsToPercent(mv: Int): Int {
        if (mv <= POWER_MAP_MV[0]) return 0
        if (mv >= POWER_MAP_MV[100]) return 100
        for (p in 1..100) {
            if (mv <= POWER_MAP_MV[p]) {
                val lo = POWER_MAP_MV[p - 1]
                val hi = POWER_MAP_MV[p]
                return if (hi == lo) p else (p - 1) + ((mv - lo).toDouble() / (hi - lo)).let { if (it < 0.5) 0 else 1 }
            }
        }
        return 100
    }

    override fun set(command: Command, value: Int): List<ByteArray>? = null

    override fun change(change: SettingChange): List<ByteArray>? {
        val key = change.key
        return when (key) {
            ShokzKeys.VOLUME -> (change as? SettingChange.Level)?.let { val v = it.value.coerceIn(0, 16); level(key, v, 0, 16); listOf(frame(CMD_VOLUME_SET, byteArrayOf(v.toByte()))) }
            ShokzKeys.PROMPT_LANGUAGE -> (change as? SettingChange.Choice)?.let { c -> val i = LANGUAGES.indexOf(c.option).takeIf { it >= 0 } ?: return null; choice(key, c.option, LANGUAGES); listOf(frame(CMD_LANGUAGE_SET, byteArrayOf(i.toByte()))) }
            ShokzKeys.MULTIPOINT -> (change as? SettingChange.Toggle)?.let { toggle(key, it.on); listOf(frame(CMD_MULTIPOINT_SET, byteArrayOf(if (it.on) 1 else 0))) }
            ShokzKeys.START_PAIRING -> { action(key, true); listOf(frame(CMD_START_PAIRING, ByteArray(0))) }
            else -> null
        }
    }

    private fun frame(cmdId: Int, payload: ByteArray): ByteArray = ShokzGaiaFrame.build(cmdId, payload)

    private fun put(row: Setting): Boolean { val changed = rows[row.key] != row; rows[row.key] = row; return changed }
    private fun toggle(key: String, on: Boolean): Boolean = put(Setting.Toggle(key, on))
    private fun level(key: String, value: Int, min: Int, max: Int): Boolean = put(Setting.Level(key, value.coerceIn(min, max), min, max))
    private fun choice(key: String, value: String, options: List<String>): Boolean = put(Setting.Choice(key, value, options))
    private fun action(key: String, active: Boolean): Boolean = put(Setting.Action(key, active))
    private fun info(key: String, value: String): Boolean = put(Setting.Information(key, value))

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

    private companion object {
        val LANGUAGES = listOf("english", "chinese", "japanese", "korean")

        /** `assets/power_map/power_map.txt` (the app's base APK, Shokz 6.3.0): millivolts at each whole percent, 0 to 100. */
        val POWER_MAP_MV: IntArray = intArrayOf(
            3000, 3051, 3101, 3152, 3203, 3253, 3304, 3355, 3406, 3456, 3507, 3516, 3526, 3535, 3544, 3554, 3563, 3572, 3582, 3591,
            3600, 3610, 3619, 3628, 3638, 3647, 3656, 3666, 3675, 3684, 3694, 3703, 3712, 3721, 3731, 3740, 3749, 3759, 3768, 3777,
            3787, 3789, 3792, 3794, 3797, 3799, 3802, 3805, 3807, 3810, 3812, 3815, 3817, 3820, 3822, 3825, 3827, 3830, 3832, 3835,
            3837, 3844, 3851, 3858, 3865, 3872, 3878, 3885, 3892, 3899, 3906, 3915, 3924, 3933, 3942, 3951, 3960, 3969, 3978, 3987,
            3996, 4005, 4014, 4022, 4031, 4040, 4048, 4057, 4066, 4074, 4083, 4090, 4098, 4105, 4112, 4120, 4127, 4134, 4141, 4149,
            4156,
        )

        val BY_ID = ShokzCommands.ALL.associateBy { it.id }
        fun cmd(id: String) = BY_ID.getValue(id)

        val CMD_DEVICE_TYPE = cmd(ShokzCommands.B_DEVICE_TYPE).get
        val CMD_FIRMWARE = cmd(ShokzCommands.B_FIRMWARE).get
        val CMD_BATTERY = cmd(ShokzCommands.B_BATTERY).get
        val CMD_EQ_GET = cmd(ShokzCommands.B_EQ).get
        val CMD_EQ_SET = cmd(ShokzCommands.B_EQ).set!!
        val CMD_VOLUME_GET = cmd(ShokzCommands.B_VOLUME).get
        val CMD_VOLUME_SET = cmd(ShokzCommands.B_VOLUME).set!!
        val CMD_LANGUAGE_GET = cmd(ShokzCommands.B_PROMPT_LANGUAGE).get
        val CMD_LANGUAGE_SET = cmd(ShokzCommands.B_PROMPT_LANGUAGE).set!!
        val CMD_MULTIPOINT_GET = cmd(ShokzCommands.B_MULTIPOINT).get
        val CMD_MULTIPOINT_SET = cmd(ShokzCommands.B_MULTIPOINT).set!!
        val CMD_PAIRED_DEVICES = cmd(ShokzCommands.B_PAIRED_DEVICES).get
        val CMD_START_PAIRING = cmd(ShokzCommands.B_START_PAIRING).set!!
        val CMD_POWER_OFF = cmd(ShokzCommands.B_POWER_OFF).set!!
    }
}

/**
 * The OpenRun Pro's GAIA frame: `FF 01 00 <len> 00 0A <cmd hi> <cmd lo> <payload>`; `len` is 4 (the vendor and command words) plus
 * the payload's size. A reply sets bit 15 of the command, with a status byte at offset 8 and the value from offset 9.
 */
public object ShokzGaiaFrame {
    private const val HEADER: Int = 8

    public fun build(command: Int, payload: ByteArray): ByteArray {
        val len = payload.size + 4
        return byteArrayOf(0xFF.toByte(), 0x01, 0x00, len.toByte(), 0x00, 0x0A, (command shr 8).toByte(), command.toByte()) + payload
    }

    public class Parsed(public val command: Int, public val isReply: Boolean, public val status: Int, public val value: ByteArray)

    public fun take(bytes: ByteArray): Pair<ByteArray, ByteArray>? {
        if (bytes.size < 4 || bytes[0] != 0xFF.toByte()) return null
        val len = bytes[3].toInt() and 0xFF
        val total = 4 + len
        if (bytes.size < total) return null
        return bytes.copyOfRange(0, total) to bytes.copyOfRange(total, bytes.size)
    }

    public fun parse(frame: ByteArray): Parsed? {
        if (frame.size < HEADER) return null
        val raw = ((frame[6].toInt() and 0xFF) shl 8) or (frame[7].toInt() and 0xFF)
        val isReply = raw and 0x8000 != 0
        return if (isReply) {
            if (frame.size < HEADER + 1) return null
            Parsed(raw and 0x7FFF, true, frame[8].toInt() and 0xFF, frame.copyOfRange(9, frame.size))
        } else {
            Parsed(raw, false, 0, frame.copyOfRange(HEADER, frame.size))
        }
    }
}
