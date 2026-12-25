package io.github.omegadestroyer.pairfree.protocol.hoco

import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/** The keys of HOCO's own rows and the option words they offer (data/hoco/rows.json names them all). */
public object HocoKeys {
    public const val NAME: String = "hoco_name"
    public const val FIND: String = "hoco_find"
    public const val FIND_LEFT: String = "hoco_find_left"
    public const val FIND_RIGHT: String = "hoco_find_right"
    public const val RESTART: String = "hoco_restart"
    public const val CHARGING_LEFT: String = "hoco_charging_left"
    public const val CHARGING_RIGHT: String = "hoco_charging_right"
    public const val CHARGING_CASE: String = "hoco_charging_case"
    public const val WEAR_DETECTION: String = "hoco_wear_detection"
    public const val SLEEP_MODE: String = "hoco_sleep_mode"
    public const val SLEEP_TIMER: String = "hoco_sleep_timer"
    public const val SLEEP_PLAYING: String = "hoco_sleep_playing"

    public val SIDES: List<String> = listOf("left", "right")
    public val PRESSES: List<String> = listOf("single", "double", "triple", "long")

    public fun key(side: String, press: String): String = "hoco_key_${side}_$press"
}

/**
 * What HOCO's two chip families share: the state the screens show, the rows the earbuds' answers make, the queues and the equalizer's surface. A row appears only once the
 * earbuds have answered for it, as the vendor app's own per-product server table decides which row shows (docs/hoco/PROTOCOL.md section 7); where the product id is known
 * (JieLi's settings attribute 6) the hand-picked exceptions of [HocoProducts] hide what the app hides despite the earbuds answering. Not tried on any device.
 */
public abstract class HocoStack {
    protected var current: EarbudState = EarbudState()
    public val state: EarbudState get() = current

    /** The last answer to each read, for the device report. */
    public val answered: MutableMap<String, ByteArray> = LinkedHashMap()
    public var log: ((String) -> Unit)? = null

    protected val rows: LinkedHashMap<String, Setting> = LinkedHashMap()
    internal val outbox: MutableList<ByteArray> = ArrayList()
    internal val reads: MutableList<ByteArray> = ArrayList()

    /** The product the server's list names, once the pid is known (JieLi only; Bluetrum carries none: data/completeness.json, hoco-bluetrum-product-id). */
    public open val product: HocoProduct? get() = null

    /** The one read-only message that tells whether the earbuds speak this family. */
    public abstract fun probe(): ByteArray

    /** What to ask once the earbuds have answered the probe. */
    public abstract fun initial(): List<ByteArray>

    public abstract fun poll(): List<ByteArray>

    public abstract fun allowed(message: ByteArray): Boolean

    public abstract fun feed(bytes: ByteArray): Fed

    public abstract fun set(command: Command, value: Int): List<ByteArray>?

    public abstract fun change(change: SettingChange): List<ByteArray>?

    /** The name the report gives this family. */
    public abstract val name: String

    // The equalizer.

    public open val eqBandsHz: List<Int> get() = emptyList()
    public abstract val eqRangeDb: Int
    public open val eqPresetNames: List<String> get() = emptyList()
    public open val eqPresetGains: Map<String, List<Double>> get() = emptyMap()

    public var eqKnown: Boolean = false
        protected set
    private var heldPreset: String? = null
    private var heldGains: List<Int>? = null

    public val eqReport: BandEqReport? get() = if (eqKnown) BandEqReport(heldPreset, heldGains) else null

    protected fun holdEq(preset: String?, gains: List<Int>?): Boolean {
        val changed = !eqKnown || preset != heldPreset || gains != heldGains
        eqKnown = true
        heldPreset = preset
        heldGains = gains
        return changed
    }

    public open fun presetFrames(name: String): List<ByteArray>? = null

    public open fun customFrames(gains: List<Int>): List<ByteArray>? = null

    // Rows.

    protected fun put(row: Setting): Boolean {
        val changed = rows[row.key] != row
        rows[row.key] = row
        return changed
    }

    protected fun toggle(key: String, on: Boolean, enabled: Boolean = true): Boolean = put(Setting.Toggle(key, on, enabled))
    protected fun choice(key: String, value: String?, options: List<String>): Boolean = put(Setting.Choice(key, value, options))
    protected fun level(key: String, value: Int, min: Int, max: Int): Boolean = put(Setting.Level(key, value.coerceIn(min, max), min, max))
    protected fun action(key: String, active: Boolean = false): Boolean = put(Setting.Action(key, active))
    protected fun info(key: String, value: String): Boolean = put(Setting.Information(key, value))
    protected fun text(key: String, value: String, maxLength: Int): Boolean = put(Setting.Text(key, value, maxLength))
    protected fun drop(key: String): Boolean = rows.remove(key) != null

    protected fun battery(command: Command, percent: Int): Boolean {
        if (percent !in 0..100) return false
        return value(command, Value.Number(percent))
    }

    protected fun value(command: Command, v: Value): Boolean {
        val next = current.values + (command to v)
        val changed = next != current.values
        current = current.copy(values = next)
        return changed
    }

    protected fun dropValue(command: Command): Boolean {
        val next = current.values - command
        val changed = next != current.values
        current = current.copy(values = next)
        return changed
    }

    /** The noise mode by its shared name: `off`, `anc` or `transparency`. */
    protected fun noise(name: String): Boolean {
        val number = Command.ANC_MODE.labels.entries.firstOrNull { it.value == name }?.key ?: return false
        return value(Command.ANC_MODE, Value.Number(number))
    }

    protected fun noiseValues(names: List<String>): Boolean {
        val numbers = names.mapNotNull { n -> Command.ANC_MODE.labels.entries.firstOrNull { it.value == n }?.key }.sorted()
        val next = numbers.takeIf { it.isNotEmpty() }
        val changed = next != current.noiseModeValues
        current = current.copy(noiseModeValues = next)
        return changed
    }

    protected fun firmware(text: String): Boolean = value(Command.FIRMWARE_VERSION, Value.Text(text))

    public val groups: List<SettingGroup>
        get() {
            val out = ArrayList<SettingGroup>()
            fun group(key: String, tab: SettingTab, keys: List<String>) {
                val held = keys.mapNotNull { rows[it] }
                if (held.isNotEmpty()) out.add(SettingGroup(key, tab, held))
            }
            group("hoco_buttons", SettingTab.CONTROLS, HocoKeys.PRESSES.flatMap { p -> HocoKeys.SIDES.map { HocoKeys.key(it, p) } })
            group("hoco_sleep", SettingTab.DEVICE, listOf(HocoKeys.SLEEP_MODE, HocoKeys.SLEEP_TIMER, HocoKeys.SLEEP_PLAYING))
            group(
                "hoco_general", SettingTab.DEVICE,
                listOf(
                    HocoKeys.WEAR_DETECTION, HocoKeys.NAME, HocoKeys.FIND, HocoKeys.FIND_LEFT, HocoKeys.FIND_RIGHT, HocoKeys.RESTART,
                    HocoKeys.CHARGING_LEFT, HocoKeys.CHARGING_RIGHT, HocoKeys.CHARGING_CASE,
                ),
            )
            return out
        }

    protected fun u8(b: ByteArray, at: Int): Int = b[at].toInt() and 0xFF
}
