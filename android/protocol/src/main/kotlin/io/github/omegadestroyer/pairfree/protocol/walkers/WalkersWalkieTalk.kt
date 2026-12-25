package io.github.omegadestroyer.pairfree.protocol.walkers

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** The 9-byte walkie-talkie muff frame: `5A command battery volume main sub priority vox checksum` (docs/walkers/PROTOCOL.md section 4). */
public object WalkersWalkieFrame {
    public const val SIZE: Int = 9

    public fun of(command: Int, battery: Int = 0, volume: Int = 0, main: Int = 0, sub: Int = 0, priority: Int = 0, vox: Int = 0): ByteArray {
        val frame = byteArrayOf(WalkersWire.MUFF_HEAD.toByte(), command.toByte(), battery.toByte(), volume.toByte(), main.toByte(), sub.toByte(), priority.toByte(), vox.toByte(), 0)
        frame[SIZE - 1] = WalkersMuffFrame.checksum(frame, SIZE - 1)
        return frame
    }

    public fun read(): ByteArray = of(WalkersCommands.WALKIE_AA)

    /** A write carries every field, and 0 for the battery. */
    public fun write(volume: Int, main: Int, sub: Int, priority: Int, vox: Int): ByteArray =
        of(WalkersCommands.WALKIE_BB, 0, volume, main, sub, priority, vox)

    /** A reply of exactly nine bytes that passes the checksum. An echo of a write is not a reply: it would show an empty battery. */
    public fun parse(data: ByteArray): ByteArray? {
        if (data.size != SIZE || data[0] != WalkersWire.MUFF_HEAD.toByte() || data[SIZE - 1] != WalkersMuffFrame.checksum(data, SIZE - 1)) return null
        val command = data[1].toInt() and 0xFF
        return if (command == WalkersCommands.WALKIE_BB) null else data
    }
}

/** A saved set of channels: the app keeps these on the phone only. [main] is the channel number shown (1 to 22), [sub] and [priority] 0 for off. */
public data class WalkersPreset(val name: String, val main: Int, val sub: Int, val priority: Int)

/** Where the channel presets are kept: the phone's or computer's settings (the earbuds have none). */
public interface WalkersPresetStore {
    public fun list(): List<WalkersPreset>

    /** Keeps [preset], replacing one of the same name. */
    public fun save(preset: WalkersPreset)

    public fun remove(name: String)
}

/**
 * The walkie-talkie muffs' headset controls: battery (in quarters), Main Channel, Sub Channel, Priority Channel and VOX, and the app's channel presets. The app has
 * no volume control for these muffs: the volume read from the earbuds is written back with every change. No radio audio or transmit goes over this channel.
 */
public class WalkersWalkieTalk(public val model: WalkersModel?, private val presets: WalkersPresetStore? = null) : WalkersTalk() {
    private var frame: ByteArray? = null

    override val pacing: Pacing = Pacing(replyMs = 1_500L, gapMs = 50L, pollMs = 0L)

    private fun at(index: Int): Int = frame!![index].toInt() and 0xFF

    override val groups: List<SettingGroup>
        get() {
            if (frame == null) return emptyList()
            val main = at(4) + 1
            val sub = at(5)
            val priority = at(6)
            val rows = ArrayList<Setting>()
            val saved = presets?.list().orEmpty()
            val match = saved.firstOrNull { it.main == main && it.sub == sub && it.priority == priority }
            if (presets != null) rows.add(Setting.Choice(PRESET, match?.name ?: CUSTOM, listOf(CUSTOM) + saved.map { it.name }))
            rows.add(Setting.Level(MAIN, main.coerceIn(1, MAIN_MAX), 1, MAIN_MAX))
            rows.add(Setting.Level(SUB, sub.coerceIn(0, SUB_MAX), 0, SUB_MAX))
            rows.add(Setting.Level(PRIORITY, priority.coerceIn(0, PRIORITY_MAX), 0, PRIORITY_MAX))
            rows.add(Setting.Choice(VOX, VOX_MODES.getOrNull(at(7)), VOX_MODES))
            if (presets != null) {
                rows.add(Setting.Text(SAVE, "", NAME_LENGTH))
                if (match != null) rows.add(Setting.Action(DELETE))
            }
            return listOf(SettingGroup(CHANNELS_GROUP, SettingTab.HOME, rows))
        }

    override fun start(): List<ByteArray> = listOf(WalkersWalkieFrame.read())

    override fun allowed(message: ByteArray): Boolean {
        if (message.size != WalkersWalkieFrame.SIZE || message[0] != WalkersWire.MUFF_HEAD.toByte()) return false
        if (message[8] != WalkersMuffFrame.checksum(message, 8)) return false
        fun u(i: Int) = message[i].toInt() and 0xFF
        return when (u(1)) {
            WalkersCommands.WALKIE_AA -> (2..7).all { u(it) == 0 }
            WalkersCommands.WALKIE_BB -> u(2) == 0 && u(3) <= 7 && u(4) < MAIN_MAX && u(5) <= SUB_MAX && u(6) <= PRIORITY_MAX && u(7) < VOX_MODES.size
            else -> false
        }
    }

    override fun replyMs(message: ByteArray): Long = if ((message[1].toInt() and 0xFF) == WalkersCommands.WALKIE_BB) 0L else pacing.replyMs

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        val got = WalkersWalkieFrame.parse(bytes) ?: return Fed(false)
        frame = got
        answered["walkie ${(got[1].toInt() and 0xFF).toString(16)}"] = got
        steps(Command.BATTERY_LEFT, at(2).coerceIn(0, BATTERY_STEPS), BATTERY_STEPS)
        return Fed(true, listOf(got[1].toInt() and 0xFF))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (frame == null) return null
        val main = at(4) + 1
        val sub = at(5)
        val priority = at(6)
        change.level(MAIN)?.let { return write(main = it.coerceIn(1, MAIN_MAX)) }
        change.level(SUB)?.let { return write(sub = it.coerceIn(0, SUB_MAX)) }
        change.level(PRIORITY)?.let { return write(priority = it.coerceIn(0, PRIORITY_MAX)) }
        change.option(VOX)?.let { name ->
            val index = VOX_MODES.indexOf(name)
            return if (index < 0) null else write(vox = index)
        }
        change.option(PRESET)?.let { name ->
            val preset = presets?.list()?.firstOrNull { it.name == name } ?: return null
            return write(main = preset.main, sub = preset.sub, priority = preset.priority)
        }
        change.option(SAVE)?.let { typed ->
            val name = typed.trim().take(NAME_LENGTH)
            if (presets == null || name.isEmpty() || name.equals(CUSTOM, ignoreCase = true)) return null
            presets.save(WalkersPreset(name, main, sub, priority))
            return emptyList()
        }
        if (change is SettingChange.Press && change.key == DELETE) {
            val match = presets?.list()?.firstOrNull { it.main == main && it.sub == sub && it.priority == priority } ?: return null
            presets.remove(match.name)
            return emptyList()
        }
        return null
    }

    private fun write(main: Int = at(4) + 1, sub: Int = at(5), priority: Int = at(6), vox: Int = at(7)): List<ByteArray> {
        val out = WalkersWalkieFrame.write(at(3), main - 1, sub, priority, vox)
        val next = out.copyOf()
        next[1] = frame!![1]
        next[2] = frame!![2]
        next[8] = WalkersMuffFrame.checksum(next, 8)
        frame = next
        readBack(WalkersWalkieFrame.read())
        return listOf(out)
    }

    public companion object {
        public const val CHANNELS_GROUP: String = "walkers_channels"
        public const val PRESET: String = "walkers_wt_preset"
        public const val MAIN: String = "walkers_wt_main"
        public const val SUB: String = "walkers_wt_sub"
        public const val PRIORITY: String = "walkers_wt_priority"
        public const val VOX: String = "walkers_wt_vox"
        public const val SAVE: String = "walkers_wt_save"
        public const val DELETE: String = "walkers_wt_delete"

        /** The app's name for channels that match no saved preset. */
        public const val CUSTOM: String = "custom"
        public val VOX_MODES: List<String> = listOf("disable", "low", "high")
        public const val MAIN_MAX: Int = 22
        public const val SUB_MAX: Int = 99
        public const val PRIORITY_MAX: Int = 22
        public const val NAME_LENGTH: Int = 30
        private const val BATTERY_STEPS = 4
    }
}
