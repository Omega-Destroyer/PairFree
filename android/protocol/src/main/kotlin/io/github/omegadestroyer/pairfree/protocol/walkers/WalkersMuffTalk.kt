package io.github.omegadestroyer.pairfree.protocol.walkers

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** The 8-byte muff frame: `5A command battery 00 volume sleep listening checksum` (docs/walkers/PROTOCOL.md section 3). */
public object WalkersMuffFrame {
    public const val SIZE: Int = 8

    public fun checksum(bytes: ByteArray, count: Int): Byte {
        var sum = 0
        for (i in 0 until count) sum += bytes[i].toInt() and 0xFF
        return sum.toByte()
    }

    public fun of(command: Int, battery: Int = 0, volume: Int = 0, sleep: Int = 0, listening: Int = 0): ByteArray {
        val frame = byteArrayOf(WalkersWire.MUFF_HEAD.toByte(), command.toByte(), battery.toByte(), 0, volume.toByte(), sleep.toByte(), listening.toByte(), 0)
        frame[SIZE - 1] = checksum(frame, SIZE - 1)
        return frame
    }

    public fun read(): ByteArray = of(WalkersCommands.MUFF_AA)

    public fun readVolumeScale(): ByteArray = of(WalkersCommands.MUFF_FA)

    /** A write of one value; the other two say "no change" and the battery byte carries the last one read back, as the app does. */
    public fun write(battery: Int, volume: Int? = null, sleep: Int? = null, listening: Int? = null): ByteArray {
        val none = WalkersWire.MUFF_NO_CHANGE
        return of(WalkersCommands.MUFF_BB, battery, volume ?: none, sleep ?: none, listening ?: none)
    }

    /**
     * The frame a notification holds: the last eight bytes when its length is a multiple of eight, else the first eight; null when it is not a valid frame with a
     * command the app knows. The write command (the muff's echo of PairFree's own) is not a reply.
     */
    public fun parse(data: ByteArray): ByteArray? {
        if (data.size < SIZE) return null
        val frame = if (data.size % SIZE == 0) data.copyOfRange(data.size - SIZE, data.size) else data.copyOfRange(0, SIZE)
        if (frame[0] != WalkersWire.MUFF_HEAD.toByte() || frame[SIZE - 1] != checksum(frame, SIZE - 1)) return null
        val command = frame[1].toInt() and 0xFF
        val known = listOf(
            WalkersCommands.MUFF_AA, WalkersCommands.MUFF_C7, WalkersCommands.MUFF_FA, WalkersCommands.MUFF_AF, WalkersCommands.MUFF_00,
        )
        return if (command in known) frame else null
    }
}

/**
 * The earmuffs: battery, Ambient Volume, Listening Mode and Auto Off. The app reads once, asks for the volume scale after the first reply (a muff that answers
 * with `AF` has 15 steps, and the state is read again) and never polls; a muff that sends its own updates is followed. The app shows the volume as the wire value
 * less one. On the 10-step scale its slider offers 11 places over 10 wire values, so the last two send the same; PairFree offers the ten that differ.
 */
public class WalkersMuffTalk(public val model: WalkersModel?) : WalkersTalk() {
    /** True once the muff said its volume scale is the larger one. */
    public var largeScale: Boolean = false
        private set
    private var battery = 0
    private var volume: Int? = null
    private var sleep: Int? = null
    private var listening: Int? = null
    private var scaleAsked = false

    override val pacing: Pacing = Pacing(replyMs = 1_500L, gapMs = 50L, pollMs = 0L)

    /** The top of the slider: the app's 14 steps, or the ten distinct ones of the smaller scale. */
    public val volumeMax: Int get() = if (largeScale) LARGE_MAX else SMALL_MAX

    override val groups: List<SettingGroup>
        get() {
            val rows = ArrayList<Setting>()
            volume?.let { rows.add(Setting.Level(VOLUME, (it - 1).coerceIn(0, volumeMax), 0, volumeMax)) }
            listening?.let { rows.add(Setting.Choice(LISTENING, LISTENING_MODES.getOrNull(it - 1), LISTENING_MODES)) }
            return listOfNotNull(
                group(SOUND_GROUP, SettingTab.HOME, rows),
                group(POWER_GROUP, SettingTab.DEVICE, listOfNotNull(sleep?.let { Setting.Choice(AUTO_OFF, sleepName(it), AUTO_OFF_CHOICES) })),
            )
        }

    override fun start(): List<ByteArray> = listOf(WalkersMuffFrame.read())

    override fun allowed(message: ByteArray): Boolean {
        if (message.size != WalkersMuffFrame.SIZE || message[0] != WalkersWire.MUFF_HEAD.toByte()) return false
        if (message[7] != WalkersMuffFrame.checksum(message, 7) || message[3] != 0.toByte()) return false
        return when (message[1].toInt() and 0xFF) {
            WalkersCommands.MUFF_AA, WalkersCommands.MUFF_FA -> (2..6).all { message[it] == 0.toByte() }
            WalkersCommands.MUFF_BB -> {
                val none = WalkersWire.MUFF_NO_CHANGE
                val v = message[4].toInt() and 0xFF
                val s = message[5].toInt() and 0xFF
                val l = message[6].toInt() and 0xFF
                (v == none || v in 0..15) && (s == none || s in 1..4) && (l == none || l in 1..4)
            }
            else -> false
        }
    }

    override fun replyMs(message: ByteArray): Long = if ((message[1].toInt() and 0xFF) == WalkersCommands.MUFF_BB) 0L else pacing.replyMs

    override fun answers(sent: ByteArray, got: Any): Boolean {
        val scale = got == WalkersCommands.MUFF_AF || got == WalkersCommands.MUFF_FA
        return if ((sent[1].toInt() and 0xFF) == WalkersCommands.MUFF_FA) scale else got != WalkersCommands.MUFF_AF
    }

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        val frame = WalkersMuffFrame.parse(bytes) ?: return Fed(false)
        val command = frame[1].toInt() and 0xFF
        answered["muff ${command.toString(16)}"] = frame
        if (command == WalkersCommands.MUFF_AF) {
            val grew = !largeScale
            largeScale = true
            outbox.add(WalkersMuffFrame.read())
            return Fed(grew, listOf(command))
        }
        if (!scaleAsked) {
            scaleAsked = true
            outbox.add(WalkersMuffFrame.readVolumeScale())
        }
        battery = frame[2].toInt() and 0xFF
        number(Command.BATTERY_LEFT, battery.coerceIn(0, 100))
        volume = frame[4].toInt() and 0xFF
        sleep = frame[5].toInt() and 0xFF
        listening = frame[6].toInt() and 0xFF
        return Fed(true, listOf(command))
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        change.level(VOLUME)?.let { v ->
            if (volume == null) return null
            val raw = v.coerceIn(0, volumeMax) + 1
            volume = raw
            return write(WalkersMuffFrame.write(battery, volume = raw))
        }
        change.option(LISTENING)?.let { name ->
            val raw = LISTENING_MODES.indexOf(name) + 1
            if (raw == 0 || listening == null) return null
            listening = raw
            return write(WalkersMuffFrame.write(battery, listening = raw))
        }
        change.option(AUTO_OFF)?.let { name ->
            val raw = sleepValue(name) ?: return null
            if (sleep == null) return null
            sleep = raw
            return write(WalkersMuffFrame.write(battery, sleep = raw))
        }
        return null
    }

    private fun write(frame: ByteArray): List<ByteArray> {
        readBack(WalkersMuffFrame.read())
        return listOf(frame)
    }

    private fun sleepValue(name: String): Int? = when (name) {
        "h2" -> 1
        "h4" -> 2
        "h6" -> 3
        "off" -> 4
        else -> null
    }

    private fun sleepName(raw: Int): String? = when (raw) {
        1 -> "h2"
        2 -> "h4"
        3 -> "h6"
        4 -> "off"
        else -> null
    }

    private companion object {
        const val LARGE_MAX = 14
        const val SMALL_MAX = 9
    }
}
