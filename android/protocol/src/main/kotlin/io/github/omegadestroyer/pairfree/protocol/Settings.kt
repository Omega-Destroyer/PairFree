package io.github.omegadestroyer.pairfree.protocol

/** The tab a [SettingGroup] shows on. */
public enum class SettingTab { HOME, SOUND, CONTROLS, DEVICE }

/**
 * Settings a brand's earbuds offer beyond the ones the screens know by [Command]: the screens draw
 * them as rows (a switch, a choice, a level or a button) under the heading [key] names, on [tab].
 * Each brand's session builds its groups from the earbuds' state, and only with what the model has.
 * [eqSetup] marks the Sound controls needed to open the editor, shown above it or in place of the unavailable note.
 */
public data class SettingGroup(val key: String, val tab: SettingTab, val settings: List<Setting>, val eqSetup: Boolean = false)

/** One row of a [SettingGroup]. [key] names it for the screens' words and for the change that sets it. */
public sealed interface Setting {
    public val key: String

    /**
     * A switch. Not [enabled] while another setting rules it out. [blocked] keeps the row tappable but makes a tap show the row's
     * blocked note instead of sending a change, for a conflict the user has to clear first.
     */
    public data class Toggle(override val key: String, val on: Boolean, val enabled: Boolean = true, val blocked: Boolean = false) : Setting

    /**
     * One of [options], each a key for the screens' words. [value] can be an option the screens
     * show but cannot pick, such as one set in the brand's own app.
     */
    public data class Choice(override val key: String, val value: String?, val options: List<String>) : Setting

    /** A whole step from [min] to [max]. Not [enabled] while another setting rules it out (the screens grey it out). */
    public data class Level(override val key: String, val value: Int, val min: Int, val max: Int, val enabled: Boolean = true) : Setting

    /** A button; [active] while what it started is still going, when pressing it again stops it. */
    public data class Action(override val key: String, val active: Boolean = false) : Setting

    /**
     * A line of text the user types (a broadcast code), at most [maxLength] characters. The screens send it as a [SettingChange.Choice] whose option is the text.
     * For [secret] input leave [value] empty and mask the dialog. The entered text stays out of the published rows.
     */
    public data class Text(override val key: String, val value: String, val maxLength: Int, val secret: Boolean = false) : Setting

    /** A read-only device value, such as a sensor reading. */
    public data class Information(override val key: String, val value: String) : Setting

    /**
     * A file the user picks on this device and the earbuds take (an audio file for the earbuds' storage). The screens open their file chooser for names ending in
     * [extension] (lower case, no dot) and hold the file's name and bytes with [PickedFiles]. Not [enabled] while a transfer is going.
     * The screens send the file as a [SettingChange.Choice] whose option is the token [PickedFiles.hold] gave for its name and bytes.
     */
    public data class Pick(override val key: String, val extension: String, val enabled: Boolean = true) : Setting

    /**
     * Other devices sharing a multipoint channel with these earbuds (vivo's dual connection is the first brand to offer this): [entries] in the
     * order the earbuds list them. [thisDeviceId] names the entry that is this phone, where the earbuds' own list carries one for it; it is never
     * offered for removal (adding or dropping this phone goes through the group's own toggle instead). The screens draw one row per other entry
     * with its name and connected state, and a way to forget it ([SettingChange.Remove]).
     */
    public data class DeviceList(override val key: String, val entries: List<Entry>, val thisDeviceId: String? = null) : Setting {
        public data class Entry(val id: String, val name: String, val connected: Boolean)
    }

    /**
     * Up to [maxSlots] named presets the user edits as [bandCount] sliders from [min] to [max] and keeps on the earbuds themselves, not only on
     * the phone (vivo's ten-band "DeepX" custom sound effect is the first of these): [slots] in the order the earbuds report them, [activeId] the
     * one applied now (null while none of them is, or while a different kind of preset the earbuds also offer is active instead). The screens let
     * the user create a slot while [slots] is under [maxSlots], edit its sliders and name, apply it and delete it, each as a [SettingChange.Preset].
     */
    public data class Presets(
        override val key: String,
        val slots: List<Slot>,
        val activeId: String?,
        val min: Int,
        val max: Int,
        val bandCount: Int,
        val maxSlots: Int,
    ) : Setting {
        public data class Slot(val id: String, val name: String, val values: List<Int>)
    }
}

/**
 * The Bluetooth audio codec the earbuds say they are playing, shown read only on the Device tab. Android does not tell apps the codec,
 * but the earbuds decode the sound and some brands' own apps ask them. [name] is the codec's own name, or [OTHER].
 */
public object CodecInUse {
    public const val KEY: String = "codec_in_use"

    /** A codec the brand's app does not name. */
    public const val OTHER: String = "other"

    public fun group(name: String): SettingGroup = SettingGroup(KEY, SettingTab.DEVICE, listOf(Setting.Information(KEY, name)))
}

/**
 * The files the user picked for [Setting.Pick] rows, held until the brand's session takes them. The screens read a chosen file and [hold] it, then send the token as the
 * option of a [SettingChange.Choice]; the session [take]s the file by that token. A file is taken once.
 */
@OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
public object PickedFiles {
    // hold() runs from the screen's picker callback; take() from a brand session, possibly on another thread (the
    // conversation coroutine). This module stays free of java.* (it is also built as Kotlin/Native for desktop, which
    // has no java.util.concurrent and no @Synchronized), so a held compare-and-set loop replaces the whole immutable
    // map rather than locking a mutable one.
    private class State(val held: Map<String, Pair<String, ByteArray>>, val counter: Int)

    private val state = kotlin.concurrent.atomics.AtomicReference(State(emptyMap(), 0))

    /** Keeps [bytes] under [name] and returns the token to send. At most [MAX_HELD] at once: a pick nobody ever
     * takes (the connection dropped, the session has no handler for that key) must not hold its bytes forever. */
    public fun hold(name: String, bytes: ByteArray): String {
        while (true) {
            val old = state.load()
            val token = "file:${old.counter + 1}"
            var held = old.held + (token to (name to bytes))
            if (held.size > MAX_HELD) held = held - held.keys.first()
            if (state.compareAndSet(old, State(held, old.counter + 1))) return token
        }
    }

    /** The name and bytes held under [token], which are then forgotten; null for a token that is not held. */
    public fun take(token: String): Pair<String, ByteArray>? {
        while (true) {
            val old = state.load()
            val entry = old.held[token] ?: return null
            if (state.compareAndSet(old, State(old.held - token, old.counter))) return entry
        }
    }

    private const val MAX_HELD = 8
}

/** A change to a [Setting] from the screens. */
public sealed interface SettingChange {
    public val key: String

    public data class Toggle(override val key: String, val on: Boolean) : SettingChange

    public data class Choice(override val key: String, val option: String) : SettingChange

    public data class Level(override val key: String, val value: Int) : SettingChange

    public data class Press(override val key: String) : SettingChange

    /** Forgets [id] from a [Setting.DeviceList]. */
    public data class Remove(override val key: String, val id: String) : SettingChange

    /** What [SettingChange.Preset] does with the slot [id] names (empty while [action] is [PresetAction.CREATE], which assigns a fresh one). */
    public enum class PresetAction { CREATE, SAVE, SELECT, DELETE }

    /** A change to a [Setting.Presets] slot: [name] and [values] for [PresetAction.CREATE] and [PresetAction.SAVE], [id] alone for [PresetAction.SELECT] and [PresetAction.DELETE]. */
    public data class Preset(override val key: String, val id: String, val action: PresetAction, val name: String = "", val values: List<Int> = emptyList()) : SettingChange
}

/**
 * Restarting and powering off the earbuds: actions in the [GROUP] group on the Device tab, which the screen sends only after
 * the user confirms (owner, 2026-11-03). Each brand's session offers the ones its vendor's app has.
 */
public object PowerActions {
    public const val GROUP: String = "power"
    public const val RESTART: String = "restart"
    public const val POWER_OFF: String = "power_off"
}
