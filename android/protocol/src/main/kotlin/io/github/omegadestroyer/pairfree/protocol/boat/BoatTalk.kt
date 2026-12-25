package io.github.omegadestroyer.pairfree.protocol.boat

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.Value
import kotlin.math.abs

/** The row keys and option words every boAt family shares (data/boat/rows.json names them all). */
public object BoatRowsKeys {
    public const val ANC_PROFILE: String = "boat_anc_profile"
    public const val ANC_STRENGTH: String = "boat_anc_strength"
    public const val SPATIAL: String = "boat_spatial"
    public const val SPATIAL_MODE: String = "boat_spatial_mode"
    public const val CEVA: String = "boat_ceva_spatial"
    public const val DOLBY: String = "boat_dolby"
    public const val DOLBY_PROFILE: String = "boat_dolby_profile"
    public const val MIMI: String = "boat_mimi"
    public const val GAME: String = "boat_game_mode"
    public const val IN_EAR: String = "boat_in_ear"
    public const val MULTIPOINT: String = "multipoint"
    public const val HEAD_TRACKING: String = "boat_head_tracking"
    public const val RECENTER: String = "boat_recenter"
    public const val CODEC: String = "boat_codec"
    public const val IN_EAR_PROMPT: String = "boat_in_ear_prompt"
    public const val SPEAKTHRU: String = "boat_speakthru"

    /** The find tone's row and its two mutes: the phone plays the sound, as boAt's Ring My Buds does, so nothing is sent. */
    public const val FIND: String = "find_phone"
    public const val FIND_MUTE_LEFT: String = "find_mute_left"
    public const val FIND_MUTE_RIGHT: String = "find_mute_right"

    /** A button's row: the side and the press. */
    public fun key(side: String, press: String): String = "boat_key_${side}_$press"

    public val SIDES: List<String> = listOf("left", "right")
    public val PRESSES: List<String> = listOf("single", "double", "triple", "long", "quad", "up", "down")
}

/**
 * What the five families of boAt's earbuds share: the state the screens show, the rows each family's answers make, the queues and the equalizer's surface. The rows appear only once the
 * earbuds have answered for them (boAt's app asks its server which a model has, which PairFree does not: docs/boat/PROTOCOL.md). Not tried on any device.
 */
public abstract class BoatTalk(public val model: BoatModel?) : SessionTalk<ByteArray>(), BandEq {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current

    /** The last answer to each read, for the device report. */
    public val answered: MutableMap<String, ByteArray> = LinkedHashMap()
    public var received: Int = 0
        protected set

    private val reads = ArrayList<ByteArray>()
    protected val outbox: MutableList<ByteArray> = ArrayList()
    private val rows = LinkedHashMap<String, Setting>()

    /** True when the table gives this product [flag], or when the product is not in the table. */
    protected fun has(flag: String): Boolean = model == null || flag in model.chip.split(',')

    /** The app's choices for one button of this product, or null when the app has none there. */
    protected fun buttonOptions(family: String, side: String, press: String, name: String? = model?.name): List<String>? = BoatButtons.options(family, name, side, press)

    /** True for headphones and neckbands, which report one battery. */
    protected val single: Boolean get() = model?.kind == "headphones" || model?.kind == "neckband"

    protected fun readBack(vararg messages: ByteArray) {
        reads.addAll(messages)
    }

    override fun takeReadBacks(): List<ByteArray> = reads.toList().also { reads.clear() }
    override fun takeOutbox(): List<ByteArray> = outbox.toList().also { outbox.clear() }
    override fun bytes(message: ByteArray): ByteArray = message
    override fun describe(message: ByteArray): String = message.hexLine()

    protected fun battery(command: Command, percent: Int): Boolean {
        if (percent !in 0..100) return false
        val next = current.values + (command to Value.Number(percent))
        val changed = next != current.values
        current = current.copy(values = next)
        return offerFind() || changed
    }

    private var finding = false
    private var mutedLeft = false
    private var mutedRight = false

    /** The find tone's row, once the earbuds have answered at all, for the products boAt's list gives Ring My Buds. */
    private fun offerFind(): Boolean {
        if (model == null || !has("find") || BoatRowsKeys.FIND in rows) return false
        return action(BoatRowsKeys.FIND)
    }

    private fun findChange(change: SettingChange): Boolean {
        if (BoatRowsKeys.FIND !in rows) return false
        when {
            change.key == BoatRowsKeys.FIND && change is SettingChange.Press -> finding = !finding
            change.key == BoatRowsKeys.FIND_MUTE_LEFT && change is SettingChange.Toggle && finding -> mutedLeft = change.on
            change.key == BoatRowsKeys.FIND_MUTE_RIGHT && change is SettingChange.Toggle && finding -> mutedRight = change.on
            else -> return false
        }
        put(Setting.Action(BoatRowsKeys.FIND, finding))
        // headphones have one sound, so no side to leave silent
        if (finding && !single) {
            toggle(BoatRowsKeys.FIND_MUTE_LEFT, mutedLeft)
            toggle(BoatRowsKeys.FIND_MUTE_RIGHT, mutedRight)
        } else {
            mutedLeft = false
            mutedRight = false
            rows.remove(BoatRowsKeys.FIND_MUTE_LEFT)
            rows.remove(BoatRowsKeys.FIND_MUTE_RIGHT)
        }
        return true
    }

    protected fun firmware(text: String): Boolean {
        val next = current.values + (Command.FIRMWARE_VERSION to Value.Text(text))
        val changed = next != current.values
        current = current.copy(values = next)
        return changed
    }

    /** The noise mode by its shared name: `off`, `anc` or `transparency`. */
    protected fun noise(name: String): Boolean {
        val number = Command.ANC_MODE.labels.entries.firstOrNull { it.value == name }?.key ?: return false
        val next = current.values + (Command.ANC_MODE to Value.Number(number))
        val changed = next != current.values
        current = current.copy(values = next)
        return changed
    }

    protected val noiseKnown: Boolean get() = Command.ANC_MODE in current.values

    private fun put(row: Setting): Boolean {
        val changed = rows[row.key] != row
        rows[row.key] = row
        return changed
    }

    protected fun toggle(key: String, on: Boolean): Boolean = put(Setting.Toggle(key, on))
    protected fun choice(key: String, value: String?, options: List<String>): Boolean = put(Setting.Choice(key, value, options))
    protected fun info(key: String, value: String): Boolean = put(Setting.Information(key, value))
    protected fun action(key: String): Boolean = put(Setting.Action(key))
    protected fun row(key: String): Setting? = rows[key]
    protected fun on(key: String): Boolean? = (rows[key] as? Setting.Toggle)?.on
    protected fun chosen(key: String): String? = (rows[key] as? Setting.Choice)?.value

    override val groups: List<SettingGroup>
        get() {
            val out = ArrayList<SettingGroup>()
            fun group(key: String, tab: SettingTab, keys: List<String>) {
                val held = keys.mapNotNull { rows[it] }
                if (held.isNotEmpty()) out.add(SettingGroup(key, tab, held))
            }
            group("boat_noise", SettingTab.HOME, listOf(BoatRowsKeys.ANC_PROFILE, BoatRowsKeys.ANC_STRENGTH))
            group(
                "boat_sound", SettingTab.SOUND,
                listOf(
                    BoatRowsKeys.SPATIAL, BoatRowsKeys.SPATIAL_MODE, BoatRowsKeys.CEVA, BoatRowsKeys.DOLBY, BoatRowsKeys.DOLBY_PROFILE, BoatRowsKeys.MIMI, BoatRowsKeys.CODEC,
                ),
            )
            group("boat_buttons", SettingTab.CONTROLS, BoatRowsKeys.PRESSES.flatMap { p -> BoatRowsKeys.SIDES.map { BoatRowsKeys.key(it, p) } })
            group(
                "boat_general", SettingTab.DEVICE,
                listOf(
                    BoatRowsKeys.GAME, BoatRowsKeys.IN_EAR, BoatRowsKeys.IN_EAR_PROMPT, BoatRowsKeys.MULTIPOINT, BoatRowsKeys.SPEAKTHRU, BoatRowsKeys.HEAD_TRACKING, BoatRowsKeys.RECENTER,
                    BoatRowsKeys.FIND, BoatRowsKeys.FIND_MUTE_LEFT, BoatRowsKeys.FIND_MUTE_RIGHT,
                ),
            )
            return out
        }

    /** The frames that set the noise mode [name], or null when the earbuds have none. */
    protected open fun noiseFrames(name: String): List<ByteArray>? = null

    /** The frames for a row changed to [value]: a Boolean for a switch, the option's name for a choice, null for a button. */
    protected abstract fun write(key: String, value: Any?): List<ByteArray>?

    override fun set(command: Command, value: Int): List<ByteArray>? {
        if (command != Command.ANC_MODE || !noiseKnown) return null
        val name = Command.ANC_MODE.labels[value] ?: return null
        val frames = noiseFrames(name) ?: return null
        noise(name)
        return frames
    }

    override fun change(change: SettingChange): List<ByteArray>? {
        if (findChange(change)) return emptyList()
        val held = rows[change.key] ?: return null
        return when (change) {
            is SettingChange.Toggle -> {
                if (held !is Setting.Toggle) return null
                val frames = write(change.key, change.on) ?: return null
                toggle(change.key, change.on)
                frames
            }
            is SettingChange.Choice -> {
                if (held !is Setting.Choice || change.option !in held.options) return null
                val frames = write(change.key, change.option) ?: return null
                choice(change.key, change.option, held.options)
                frames
            }
            is SettingChange.Press -> {
                if (held !is Setting.Action) return null
                write(change.key, null)
            }
            else -> null
        }
    }

    // The equalizer. Each family names its bands, range and presets and writes them; what the earbuds answered or were last sent is the report.

    override val eqRangeDb: Int get() = 5
    override val eqBandsHz: List<Int> get() = emptyList()
    override val eqPresetNames: List<String> get() = emptyList()

    /** True once the earbuds have answered for their equalizer (or take writes without a read), which is when the Sound tab offers it. */
    public var eqKnown: Boolean = false
        protected set
    private var heldPreset: String? = null
    private var heldGains: List<Int>? = null

    override val eq: Any? get() = if (eqKnown) eqReport else null

    override val eqReport: BandEqReport? get() = if (eqKnown) BandEqReport(heldPreset, heldGains) else null

    /** Notes what the equalizer holds now: a preset by name, a curve of the user's own, or neither. */
    protected fun holdEq(preset: String?, gains: List<Int>?): Boolean {
        val changed = !eqKnown || preset != heldPreset || gains != heldGains
        eqKnown = true
        heldPreset = preset
        heldGains = gains
        return changed
    }

    /** The frames that pick the preset [name], or null. */
    protected open fun presetFrames(name: String): List<ByteArray>? = null

    /** The frames that write the user's own curve, one gain per band, or null. */
    protected open fun customFrames(gains: List<Int>): List<ByteArray>? = null

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        if (!eqKnown || name !in eqPresetNames) return null
        val frames = presetFrames(name) ?: return null
        holdEq(name, eqPresetGains[name]?.map { it.toInt() })
        return frames
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? {
        if (!eqKnown || gains.size != eqBandsHz.size || gains.any { abs(it) > eqRangeDb }) return null
        val frames = customFrames(gains) ?: return null
        holdEq(null, gains)
        return frames
    }

    protected fun u8(b: ByteArray, at: Int): Int = b[at].toInt() and 0xFF

    protected fun same(a: ByteArray, list: List<ByteArray>): Boolean = list.any { it.contentEquals(a) }
}
