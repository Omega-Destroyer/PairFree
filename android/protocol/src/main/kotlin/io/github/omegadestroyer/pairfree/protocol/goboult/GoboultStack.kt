package io.github.omegadestroyer.pairfree.protocol.goboult

import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value

/** The keys of GOBOULT's own rows and the option words they offer (data/goboult/rows.json names them all). */
public object GoboultKeys {
    public const val ANC_LEVEL: String = "goboult_anc_level"
    public const val TRANSPARENCY_LEVEL: String = "goboult_transparency_level"
    public const val NOISE_CLOSE: String = "goboult_noise_close"
    public const val NOISE_ANC: String = "goboult_noise_anc"
    public const val NOISE_TRANSPARENCY: String = "goboult_noise_transparency"
    public const val IN_EAR: String = "goboult_in_ear"
    public const val AUTO_ANSWER: String = "goboult_auto_answer"
    public const val LED: String = "goboult_led"
    public const val SPATIAL: String = "goboult_spatial"
    public const val LANGUAGE: String = "goboult_language"
    public const val MIC: String = "goboult_mic"
    public const val NAME: String = "goboult_name"
    public const val VOLUME: String = "goboult_volume"
    public const val HIGH: String = "goboult_high"
    public const val LOW: String = "goboult_low"
    public const val TUNE_BASS: String = "goboult_tune_bass"
    public const val TUNE_VOCAL: String = "goboult_tune_vocal"
    public const val TUNE_TREBLE: String = "goboult_tune_treble"
    public const val FIND: String = "goboult_find"
    public const val FIND_LEFT: String = "goboult_find_left"
    public const val FIND_RIGHT: String = "goboult_find_right"
    public const val RESTART: String = "goboult_restart"
    public const val CHARGING_LEFT: String = "goboult_charging_left"
    public const val CHARGING_RIGHT: String = "goboult_charging_right"
    public const val CHARGING_CASE: String = "goboult_charging_case"

    public val SIDES: List<String> = listOf("left", "right")
    public val PRESSES: List<String> = listOf("single", "double", "triple", "long")

    /** The light's three moments, by their number. */
    public val LIGHT_SCENES: Map<Int, String> = linkedMapOf(1 to "unpaired", 2 to "disconnected", 3 to "connected")

    public fun key(side: String, press: String): String = "goboult_key_${side}_$press"

    public fun light(scene: String): String = "goboult_light_$scene"
}

/**
 * What the two chip families share: the state the screens show, the rows the earbuds' answers make, the queues and the equalizer's surface. A row appears only once the earbuds have
 * answered for it (the app's maker's server says which each product has, which PairFree does not ask: docs/goboult/PROTOCOL.md). Not tried on any device.
 */
public abstract class GoboultStack {
    protected var current: EarbudState = EarbudState()
    public val state: EarbudState get() = current

    /** The last answer to each read, for the device report. */
    public val answered: MutableMap<String, ByteArray> = LinkedHashMap()
    public var log: ((String) -> Unit)? = null

    protected val rows: LinkedHashMap<String, Setting> = LinkedHashMap()
    internal val outbox: MutableList<ByteArray> = ArrayList()
    internal val reads: MutableList<ByteArray> = ArrayList()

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

    protected fun gameMode(on: Boolean): Boolean = value(Command.GAME_MODE, Value.Switch(on))

    public val groups: List<SettingGroup>
        get() {
            val out = ArrayList<SettingGroup>()
            fun group(key: String, tab: SettingTab, keys: List<String>) {
                val held = keys.mapNotNull { rows[it] }
                if (held.isNotEmpty()) out.add(SettingGroup(key, tab, held))
            }
            group(
                "goboult_noise", SettingTab.HOME,
                listOf(GoboultKeys.ANC_LEVEL, GoboultKeys.TRANSPARENCY_LEVEL, GoboultKeys.NOISE_CLOSE, GoboultKeys.NOISE_ANC, GoboultKeys.NOISE_TRANSPARENCY),
            )
            group(
                "goboult_sound", SettingTab.SOUND,
                listOf(GoboultKeys.SPATIAL, GoboultKeys.VOLUME, GoboultKeys.HIGH, GoboultKeys.LOW, GoboultKeys.TUNE_BASS, GoboultKeys.TUNE_VOCAL, GoboultKeys.TUNE_TREBLE),
            )
            group("goboult_buttons", SettingTab.CONTROLS, GoboultKeys.PRESSES.flatMap { p -> GoboultKeys.SIDES.map { GoboultKeys.key(it, p) } })
            group(
                "goboult_general", SettingTab.DEVICE,
                listOf(
                    GoboultKeys.IN_EAR, GoboultKeys.AUTO_ANSWER, GoboultKeys.LED, GoboultKeys.LANGUAGE, GoboultKeys.MIC, GoboultKeys.NAME,
                    GoboultKeys.FIND, GoboultKeys.FIND_LEFT, GoboultKeys.FIND_RIGHT, GoboultKeys.RESTART,
                    GoboultKeys.CHARGING_LEFT, GoboultKeys.CHARGING_RIGHT, GoboultKeys.CHARGING_CASE,
                ),
            )
            group("goboult_lights", SettingTab.DEVICE, GoboultKeys.LIGHT_SCENES.values.map { GoboultKeys.light(it) })
            return out
        }

    protected fun u8(b: ByteArray, at: Int): Int = b[at].toInt() and 0xFF
}
