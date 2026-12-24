package io.github.omegadestroyer.pairfree.protocol.walkers

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/**
 * What Walker's five protocol families share (docs/walkers/PROTOCOL.md): the state the screens show, the words the rows are keyed by (data/walkers/rows.json),
 * and the ambient volume with its Ear Balance. Each family is a subclass with its own frames and a closed list of what it may send. Nothing has been tried on any device.
 */
public abstract class WalkersTalk : SessionTalk<ByteArray>() {
    protected var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current

    /** The last bytes of each answer PairFree asked for, by command, for the device report. */
    public val answered: MutableMap<String, ByteArray> = LinkedHashMap()

    /** How many bytes came in, and the reads the change just made asks again. */
    public var received: Int = 0
        protected set

    private val reads = ArrayList<ByteArray>()
    protected val outbox: MutableList<ByteArray> = ArrayList()

    protected fun readBack(vararg messages: ByteArray) {
        reads.addAll(messages)
    }

    override fun takeReadBacks(): List<ByteArray> = reads.toList().also { reads.clear() }

    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }

    override fun bytes(message: ByteArray): ByteArray = message

    override fun describe(message: ByteArray): String = message.hexLine()

    protected fun number(command: Command, value: Int) {
        current = current.copy(values = current.values + (command to Value.Number(value)))
    }

    protected fun steps(command: Command, value: Int, steps: Int) {
        current = current.copy(values = current.values + (command to Value.Steps(value, steps)))
    }

    protected fun forget(command: Command) {
        current = current.copy(values = current.values - command)
    }

    protected fun firmware(text: String) {
        current = current.copy(values = current.values + (Command.FIRMWARE_VERSION to Value.Text(text)))
    }

    /** The row key of a change and, for a level, its value. */
    protected fun SettingChange.level(key: String): Int? = if (this is SettingChange.Level && this.key == key) value else null

    protected fun SettingChange.option(key: String): String? = if (this is SettingChange.Choice && this.key == key) option else null

    protected fun group(key: String, tab: SettingTab, settings: List<Setting>): SettingGroup? = if (settings.isEmpty()) null else SettingGroup(key, tab, settings)

    public companion object {
        public const val VOLUME: String = "walkers_volume"
        public const val VOLUME_LEFT: String = "walkers_volume_left"
        public const val VOLUME_RIGHT: String = "walkers_volume_right"
        public const val LISTENING: String = "walkers_listening"

        /** The Raptor's Listening Mode, which the app shows no card for (owner, 2026-12-24): the same control with a note that says so. */
        public const val LISTENING_HIDDEN: String = "walkers_listening_raptor"
        public const val AUTO_OFF: String = "walkers_auto_off"
        public const val SOUND_GROUP: String = "walkers_sound"
        public const val BALANCE_GROUP: String = "walkers_balance"
        public const val POWER_GROUP: String = "walkers_power"

        /** The app's Listening Mode names, in its order; each family sends its own number for them. */
        public val LISTENING_MODES: List<String> = listOf("universal", "clear_voice", "hf_boost", "power_boost")

        /** The app's Auto Off choices, in its order. */
        public val AUTO_OFF_CHOICES: List<String> = listOf("off", "h2", "h4", "h6")
    }
}

/**
 * The two ambient volumes of earbuds that keep one per ear, shown as the app shows them: an Ambient Volume (the higher of the two) that moves both and keeps the
 * difference, and, where the app has an Ear Balance, one slider per ear. The app keeps its balance as two offsets on the phone and sends the sums; PairFree reads the
 * sums from the earbuds, so nothing has to be stored.
 */
internal object WalkersVolume {
    fun ambient(left: Int, right: Int): Int = maxOf(left, right)

    /** Both sides when the Ambient Volume goes to [to]: each moves by the same step and stays within 0 to [max]. */
    fun moved(left: Int, right: Int, to: Int, max: Int): Pair<Int, Int> {
        val step = to - ambient(left, right)
        return (left + step).coerceIn(0, max) to (right + step).coerceIn(0, max)
    }

    fun rows(left: Int, right: Int, max: Int): Setting = Setting.Level(WalkersTalk.VOLUME, ambient(left, right).coerceIn(0, max), 0, max)

    fun balanceRows(left: Int, right: Int, max: Int): List<Setting> = listOf(
        Setting.Level(WalkersTalk.VOLUME_LEFT, left.coerceIn(0, max), 0, max),
        Setting.Level(WalkersTalk.VOLUME_RIGHT, right.coerceIn(0, max), 0, max),
    )

    /** The sides a change of one of the three sliders asks for, or null when it is none of them. */
    fun changed(change: SettingChange, left: Int, right: Int, max: Int, balance: Boolean): Pair<Int, Int>? {
        if (change !is SettingChange.Level) return null
        val v = change.value.coerceIn(0, max)
        return when (change.key) {
            WalkersTalk.VOLUME -> if (balance) moved(left, right, v, max) else v to v
            WalkersTalk.VOLUME_LEFT -> if (balance) v to right else null
            WalkersTalk.VOLUME_RIGHT -> if (balance) left to v else null
            else -> null
        }
    }
}
