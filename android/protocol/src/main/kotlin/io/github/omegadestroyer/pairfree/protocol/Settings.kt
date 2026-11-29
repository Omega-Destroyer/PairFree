package io.github.omegadestroyer.pairfree.protocol

/** The tab a [SettingGroup] shows on. */
public enum class SettingTab { HOME, SOUND, CONTROLS, DEVICE }

/**
 * Settings a brand's earbuds offer beyond the ones the screens know by [Command]: the screens draw
 * them as rows (a switch, a choice, a level or a button) under the heading [key] names, on [tab].
 * Each brand's session builds its groups from the earbuds' state, and only with what the model has.
 */
public data class SettingGroup(val key: String, val tab: SettingTab, val settings: List<Setting>)

/** One row of a [SettingGroup]. [key] names it for the screens' words and for the change that sets it. */
public sealed interface Setting {
    public val key: String

    /** A switch. Not [enabled] while another setting rules it out. */
    public data class Toggle(override val key: String, val on: Boolean, val enabled: Boolean = true) : Setting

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
     */
    public data class Text(override val key: String, val value: String, val maxLength: Int) : Setting

    /** A read-only device value, such as a sensor reading. */
    public data class Information(override val key: String, val value: String) : Setting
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

/** A change to a [Setting] from the screens. */
public sealed interface SettingChange {
    public val key: String

    public data class Toggle(override val key: String, val on: Boolean) : SettingChange

    public data class Choice(override val key: String, val option: String) : SettingChange

    public data class Level(override val key: String, val value: Int) : SettingChange

    public data class Press(override val key: String) : SettingChange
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
