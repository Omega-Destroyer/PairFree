package io.github.omegadestroyer.pairfree.protocol.walkers

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import kotlin.math.floor

/** GAIA v1 over Bluetooth LE as Walker's earbuds speak it: `00 0A command payload`; a reply sets the top bit of the command and starts with a status byte. */
public object WalkersGaiaFrame {
    public const val REPLY: Int = 0x8000

    public fun of(command: Int, vararg payload: Int): ByteArray {
        val frame = ByteArray(4 + payload.size)
        frame[0] = (WalkersWire.GAIA_VENDOR shr 8).toByte()
        frame[1] = WalkersWire.GAIA_VENDOR.toByte()
        frame[2] = (command shr 8).toByte()
        frame[3] = command.toByte()
        for ((i, b) in payload.withIndex()) frame[4 + i] = b.toByte()
        return frame
    }

    /** The command of a frame from Walker's vendor id, or null. */
    public fun command(frame: ByteArray): Int? {
        if (frame.size < 4) return null
        val vendor = ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF)
        return if (vendor != WalkersWire.GAIA_VENDOR) null else ((frame[2].toInt() and 0xFF) shl 8) or (frame[3].toInt() and 0xFF)
    }
}

/**
 * The GAIA earbuds (Silencer BT and BT 2.0, Razor XV 3.0, ATACS, Raptor, Restrictor BT): battery, left and right ambient volume, Listening Mode and Auto Off.
 * Walker's firmware puts its own meanings on standard GAIA ids (data/walkers/commands.json). The app also sends firmware-upgrade commands when it connects; PairFree
 * sends only the reads and writes of [allowed].
 */
public class WalkersGaiaTalk(public val model: WalkersModel?) : WalkersTalk() {
    private var left: Int? = null
    private var right: Int? = null
    private var autoOff: Int? = null
    private var listening: Int? = null

    /** Reads the earbuds answered with a failure status (not supported), so their rows stay away. */
    public val refused: MutableSet<Int> = LinkedHashSet()

    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 50L, pollMs = 30_000L)

    private val volumeMax: Int get() = model?.volumeMax ?: DEFAULT_MAX
    private val balance: Boolean get() = model?.balance == true

    override val groups: List<SettingGroup>
        get() {
            val rows = ArrayList<Setting>()
            val l = left
            if (l != null) rows.add(WalkersVolume.rows(l, right ?: l, volumeMax))
            listening?.let {
                val key = if (model?.listeningHiddenInApp == true) LISTENING_HIDDEN else LISTENING
                rows.add(Setting.Choice(key, LISTENING_MODES.getOrNull(it), LISTENING_MODES))
            }
            return listOfNotNull(
                group(SOUND_GROUP, SettingTab.HOME, rows),
                if (balance && l != null) group(BALANCE_GROUP, SettingTab.HOME, WalkersVolume.balanceRows(l, right ?: l, volumeMax)) else null,
                group(POWER_GROUP, SettingTab.DEVICE, listOfNotNull(autoOff?.let { Setting.Choice(AUTO_OFF, sleepName(it), AUTO_OFF_CHOICES) })),
            )
        }

    private fun battery(): ByteArray = WalkersGaiaFrame.of(WalkersCommands.GAIA_0302)
    private fun leftRead(): ByteArray = WalkersGaiaFrame.of(WalkersCommands.GAIA_0287)
    private fun rightRead(): ByteArray = WalkersGaiaFrame.of(WalkersCommands.GAIA_0296)
    private fun autoOffRead(): ByteArray = WalkersGaiaFrame.of(WalkersCommands.GAIA_0295)
    private fun listeningRead(): ByteArray = WalkersGaiaFrame.of(WalkersCommands.GAIA_02A0)

    override fun start(): List<ByteArray> = listOf(battery(), leftRead(), rightRead(), autoOffRead(), listeningRead())

    override fun poll(): List<ByteArray> = listOf(battery())

    override fun allowed(message: ByteArray): Boolean {
        val command = WalkersGaiaFrame.command(message) ?: return false
        val payload = message.size - 4
        fun value() = message[4].toInt() and 0xFF
        return when (command) {
            WalkersCommands.GAIA_0302, WalkersCommands.GAIA_0287, WalkersCommands.GAIA_0296, WalkersCommands.GAIA_0295, WalkersCommands.GAIA_02A0 -> payload == 0
            WalkersCommands.GAIA_0207, WalkersCommands.GAIA_0216 -> payload == 1 && value() <= volumeMax
            WalkersCommands.GAIA_0215, WalkersCommands.GAIA_0220 -> payload == 1 && value() <= 3
            WalkersCommands.GAIA_C003 -> payload == 1 && value() == 0
            else -> false
        }
    }

    override fun answers(sent: ByteArray, got: Any): Boolean = got == WalkersGaiaFrame.command(sent)

    override fun feed(bytes: ByteArray): Fed {
        received += bytes.size
        val command = WalkersGaiaFrame.command(bytes) ?: return Fed(false)
        // An event from the earbuds: acknowledged, as the app does. PairFree registers none, so this is rare.
        if (command == WalkersCommands.GAIA_4003) return Fed(false, now = listOf(WalkersGaiaFrame.of(WalkersCommands.GAIA_C003, 0)))
        if (command and WalkersGaiaFrame.REPLY == 0 || bytes.size < 5) return Fed(false)
        val asked = command xor WalkersGaiaFrame.REPLY
        if ((bytes[4].toInt() and 0xFF) != 0) {
            refused.add(asked)
            return Fed(false, listOf(asked))
        }
        val data = bytes.copyOfRange(5, bytes.size)
        val value = data.firstOrNull()?.toInt()?.and(0xFF)
        var changed = false
        when (asked) {
            WalkersCommands.GAIA_0302 -> if (data.size >= 2) {
                val raw = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
                number(Command.BATTERY_LEFT, percent(raw))
                changed = true
            }
            WalkersCommands.GAIA_0287 -> if (value != null) { left = value; changed = true }
            WalkersCommands.GAIA_0296 -> if (value != null) { right = value; changed = true }
            WalkersCommands.GAIA_0295 -> if (value != null) { autoOff = value; changed = true }
            WalkersCommands.GAIA_02A0 -> if (value != null) { listening = value; changed = true }
        }
        if (changed) answered["gaia ${asked.toString(16)}"] = data
        return Fed(changed, listOf(asked))
    }

    /**
     * The Silencer BT answers in percent, the other models in millivolts, which the app maps as `(mV - 3250) / 950`. The app does not cap the top; PairFree does.
     * For a product PairFree has no record of, a value of up to 100 is taken as a percentage.
     */
    internal fun percent(raw: Int): Int {
        val isPercent = model?.percentBattery ?: (raw <= 100)
        if (isPercent) return raw.coerceIn(0, 100)
        return floor((raw - 3250) / 950.0 * 100.0 + 0.5).toInt().coerceIn(0, 100)
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        val l = left
        if (l != null) {
            WalkersVolume.changed(change, l, right ?: l, volumeMax, balance)?.let { (nl, nr) ->
                left = nl
                right = nr
                // The app writes both every time.
                readBack(leftRead(), rightRead())
                return listOf(WalkersGaiaFrame.of(WalkersCommands.GAIA_0207, nl), WalkersGaiaFrame.of(WalkersCommands.GAIA_0216, nr))
            }
        }
        (change.option(LISTENING) ?: change.option(LISTENING_HIDDEN))?.let { name ->
            val index = LISTENING_MODES.indexOf(name)
            if (index < 0 || listening == null) return null
            listening = index
            readBack(listeningRead())
            return listOf(WalkersGaiaFrame.of(WalkersCommands.GAIA_0220, index))
        }
        change.option(AUTO_OFF)?.let { name ->
            val raw = sleepValue(name) ?: return null
            if (autoOff == null) return null
            autoOff = raw
            readBack(autoOffRead())
            return listOf(WalkersGaiaFrame.of(WalkersCommands.GAIA_0215, raw))
        }
        return null
    }

    private fun sleepValue(name: String): Int? = when (name) {
        "h2" -> 0
        "h4" -> 1
        "h6" -> 2
        "off" -> 3
        else -> null
    }

    private fun sleepName(raw: Int): String? = when (raw) {
        0 -> "h2"
        1 -> "h4"
        2 -> "h6"
        3 -> "off"
        else -> null
    }

    private companion object {
        /** The app's scale of every GAIA model but the Silencer BT 2.0 (7), for a product PairFree has no record of. */
        const val DEFAULT_MAX = 14
    }
}
