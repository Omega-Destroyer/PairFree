package io.github.omegadestroyer.pairfree.protocol.walkers

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** One Bluetrum packet: `FF type command length data`. A reply to a get or set starts its data with a result byte; a notification does not. */
public class WalkersBluetrumPacket(public val type: Int, public val command: Int, public val result: Int, public val data: ByteArray)

/** The Suppressor's frames (docs/walkers/PROTOCOL.md section 7). */
public object WalkersBluetrumFrame {
    public const val HEAD: Int = 0xFF
    public const val GET: Int = 0x40
    public const val SET: Int = 0x80
    public const val NOTIFY: Int = 0x20

    public fun of(type: Int, command: Int, vararg data: Int): ByteArray {
        val frame = ByteArray(4 + data.size)
        frame[0] = HEAD.toByte()
        frame[1] = type.toByte()
        frame[2] = command.toByte()
        frame[3] = data.size.toByte()
        for ((i, b) in data.withIndex()) frame[4 + i] = b.toByte()
        return frame
    }

    /** The packet of one notification of the characteristic; a leading zero byte is skipped. Null when it is not a whole packet with data. */
    public fun parse(bytes: ByteArray): WalkersBluetrumPacket? {
        val from = if (bytes.size > 1 && bytes[0] == 0.toByte() && bytes[1] == HEAD.toByte()) 1 else 0
        if (bytes.size - from < 4 || bytes[from] != HEAD.toByte()) return null
        val type = bytes[from + 1].toInt() and 0xFF
        if (type != GET && type != SET && type != NOTIFY) return null
        val length = bytes[from + 3].toInt() and 0xFF
        if (length == 0 || length > 127 || bytes.size - from - 4 < length) return null
        val command = bytes[from + 2].toInt() and 0xFF
        val data = bytes.copyOfRange(from + 4, from + 4 + length)
        return if (type == NOTIFY) {
            WalkersBluetrumPacket(type, command, 0, data)
        } else {
            WalkersBluetrumPacket(type, command, data[0].toInt() and 0xFF, data.copyOfRange(1, data.size))
        }
    }
}

/**
 * The Suppressor: battery, firmware, ambient volume with Ear Balance, Listening Mode and Auto Off. Hidden in the app behind a remote flag, so it may never have
 * been sold. The app turns the ambient sound and the volume sync on when it connects and reads them off; PairFree does so only just before a volume change, so
 * nothing is written the user did not ask for. The restore command (05) is never built.
 *
 * Auto Off: the app sends one byte of minutes, so its 6 hours (360) and Off (65535) arrive as other numbers and read back as Off in the app itself. PairFree offers
 * the two that fit a byte, 2 and 4 hours, and only shows the others; what the firmware expects for them needs a recording (docs/walkers/OPEN.md).
 */
public class WalkersBluetrumTalk(public val model: WalkersModel?) : WalkersTalk() {
    private var volume: Pair<Int, Int>? = null
    private var listening: Int? = null
    private var autoOff: Int? = null
    private var sync: Boolean? = null
    private var ambient: Boolean? = null

    /** Commands the earbuds answered with a failure result. */
    public val refused: MutableSet<Int> = LinkedHashSet()

    override val pacing: Pacing = Pacing(replyMs = 2_000L, gapMs = 30L, pollMs = 0L)

    private val volumeMax: Int get() = model?.volumeMax ?: DEFAULT_MAX

    override val groups: List<SettingGroup>
        get() {
            val sound = ArrayList<Setting>()
            val v = volume
            if (v != null) sound.add(WalkersVolume.rows(v.first, v.second, volumeMax))
            listening?.let { sound.add(Setting.Choice(LISTENING, LISTENING_MODES.getOrNull(it), LISTENING_MODES)) }
            val sides = v?.let { WalkersVolume.balanceRows(it.first, it.second, volumeMax) }.orEmpty()
            val power = autoOff?.let { Setting.Choice(AUTO_OFF, sleepName(it), OFFERED) }
            return listOfNotNull(
                group(SOUND_GROUP, SettingTab.HOME, sound),
                if (model?.balance != false) group(BALANCE_GROUP, SettingTab.HOME, sides) else null,
                group(POWER_GROUP, SettingTab.DEVICE, listOfNotNull(power)),
            )
        }

    private fun get(command: Int) = WalkersBluetrumFrame.of(WalkersBluetrumFrame.GET, command)

    private fun set(command: Int, vararg data: Int) = WalkersBluetrumFrame.of(WalkersBluetrumFrame.SET, command, *data)

    /** The app's connect reads in its order, without the earbuds' Bluetooth address (01), which is no setting. */
    override fun start(): List<ByteArray> = listOf(
        get(WalkersCommands.BT_03), get(WalkersCommands.BT_04), get(WalkersCommands.BT_06), get(WalkersCommands.BT_02),
        get(WalkersCommands.BT_08), get(WalkersCommands.BT_07), get(WalkersCommands.BT_09),
    )

    override fun allowed(message: ByteArray): Boolean {
        if (message.size < 4 || (message[0].toInt() and 0xFF) != WalkersBluetrumFrame.HEAD) return false
        if ((message[3].toInt() and 0xFF) != message.size - 4) return false
        val command = message[2].toInt() and 0xFF
        val data = message.copyOfRange(4, message.size).map { it.toInt() and 0xFF }
        return when (message[1].toInt() and 0xFF) {
            WalkersBluetrumFrame.GET -> data.isEmpty() && command in listOf(
                WalkersCommands.BT_02, WalkersCommands.BT_03, WalkersCommands.BT_04, WalkersCommands.BT_06, WalkersCommands.BT_07, WalkersCommands.BT_08, WalkersCommands.BT_09,
            )
            WalkersBluetrumFrame.SET -> when (command) {
                WalkersCommands.BT_02 -> data.size == 1 && data[0] in listOf(TWO_HOURS, FOUR_HOURS)
                WalkersCommands.BT_06 -> data.size == 2 && data.all { it <= volumeMax }
                WalkersCommands.BT_07, WalkersCommands.BT_09 -> data == listOf(1)
                WalkersCommands.BT_08 -> data.size == 2 && data[0] <= 3 && data[1] == 0
                else -> false
            }
            else -> false
        }
    }

    /** A reply carries the type and command of its request. */
    override fun answers(sent: ByteArray, got: Any): Boolean = got == ((sent[1].toInt() and 0xFF) shl 8 or (sent[2].toInt() and 0xFF))

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        val packet = WalkersBluetrumFrame.parse(bytes) ?: return Fed(false)
        val answers = if (packet.type == WalkersBluetrumFrame.NOTIFY) emptyList<Any>() else listOf<Any>((packet.type shl 8) or packet.command)
        if (packet.result != 0) {
            refused.add(packet.command)
            return Fed(false, answers)
        }
        if (packet.type == WalkersBluetrumFrame.SET) return Fed(false, answers)
        // A battery push is not laid out like the reply: a recording of the app shows three bytes with no case, the first one unexplained (docs/walkers/PROTOCOL.md
        // section 7). The battery is read again instead of guessing.
        if (packet.type == WalkersBluetrumFrame.NOTIFY && packet.command == WalkersCommands.BT_03) {
            outbox.add(get(WalkersCommands.BT_03))
            return Fed(false)
        }
        var changed = false
        guarded {
            changed = take(packet.command, packet.data.map { it.toInt() and 0xFF })
            if (changed) answered["bt ${packet.command.toString(16)}"] = packet.data
        }
        return Fed(changed, answers)
    }

    private fun take(command: Int, d: List<Int>): Boolean {
        if (d.isEmpty()) return false
        when (command) {
            WalkersCommands.BT_02 -> autoOff = if (d.size >= 2) d[0] or (d[1] shl 8) else d[0]
            WalkersCommands.BT_03 -> {
                if (d.size < 3) return false
                number(Command.BATTERY_LEFT, d[0].coerceIn(0, 100))
                number(Command.BATTERY_RIGHT, d[1].coerceIn(0, 100))
                number(Command.BATTERY_CASE, d[2].coerceIn(0, 100))
            }
            WalkersCommands.BT_04 -> {
                if (d.size < 3) return false
                firmware("${d[0]}.${d[1]}.${d[2]}")
            }
            WalkersCommands.BT_06 -> {
                if (d.size < 2) return false
                volume = d[0] to d[1]
            }
            WalkersCommands.BT_07 -> sync = d[0] == 1
            WalkersCommands.BT_08 -> listening = d[0]
            WalkersCommands.BT_09 -> ambient = d[0] == 1
            else -> return false
        }
        return true
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val v = volume
        if (v != null) {
            WalkersVolume.changed(change, v.first, v.second, volumeMax, model?.balance != false)?.let { (l, r) ->
                volume = l to r
                val out = ArrayList<ByteArray>()
                if (ambient == false) {
                    out.add(set(WalkersCommands.BT_09, 1))
                    ambient = true
                }
                if (sync == false) {
                    out.add(set(WalkersCommands.BT_07, 1))
                    sync = true
                }
                out.add(set(WalkersCommands.BT_06, l, r))
                readBack(get(WalkersCommands.BT_06))
                return out
            }
        }
        change.option(LISTENING)?.let { name ->
            val index = LISTENING_MODES.indexOf(name)
            if (index < 0 || listening == null) return null
            listening = index
            readBack(get(WalkersCommands.BT_08))
            return listOf(set(WalkersCommands.BT_08, index, 0))
        }
        change.option(AUTO_OFF)?.let { name ->
            val minutes = when (name) {
                "h2" -> TWO_HOURS
                "h4" -> FOUR_HOURS
                else -> return null
            }
            if (autoOff == null) return null
            autoOff = minutes
            readBack(get(WalkersCommands.BT_02))
            return listOf(set(WalkersCommands.BT_02, minutes))
        }
        return null
    }

    /** The minutes (or, for Off, the number the app holds) the earbuds answered, as the choice it stands for; null for a number that is none of them. */
    private fun sleepName(minutes: Int): String? = when (minutes) {
        TWO_HOURS -> "h2"
        FOUR_HOURS -> "h4"
        360 -> "h6"
        65535 -> "off"
        else -> null
    }

    private companion object {
        const val TWO_HOURS = 120
        const val FOUR_HOURS = 240
        const val DEFAULT_MAX = 14
        val OFFERED = listOf("h2", "h4")
    }
}
