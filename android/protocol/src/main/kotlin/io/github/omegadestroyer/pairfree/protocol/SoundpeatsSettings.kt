package io.github.omegadestroyer.pairfree.protocol

/**
 * SOUNDPEATS settings the official app has (data/soundpeats/commands.json) that the screens draw as brand rows rather
 * than with controls of their own: the sound effects, the panoramic sound mode, the volume balance and limit, adaptive
 * noise cancelling, privacy mode, fall detection and the light. Like every SOUNDPEATS feature, each shows once its GET
 * has answered (the connect reads ask for all of them). A setting the model offers only with LDAC off
 * ([blockedByLdac]) is shown off and not changeable while LDAC is on, as on the Device tab.
 */
public object SoundpeatsSettings {
    private val SOUND_SWITCHES = listOf(
        Command.DYNAMIC_EQ, Command.DYNAMIC_BASS, Command.MOVIE_MODE, Command.SPATIAL_AUDIO, Command.DOLBY,
        Command.ADAPTIVE_VOLUME, Command.PERSONAL_VOLUME,
    )
    private val DEVICE_SWITCHES = listOf(Command.PRIVACY_MODE, Command.FALL_DETECTION, Command.LIGHT_EFFECT)

    /** The volume limit's range: SOUNDPEATS 2.5.3 accepts replies from 50 to 100. */
    private const val LIMIT_MIN = 50
    private const val PERCENT_MAX = 100

    private val ALL: Set<Command> = (
        SOUND_SWITCHES + DEVICE_SWITCHES +
            listOf(Command.PANORAMIC_SOUND, Command.VOLUME_BALANCE, Command.HEARING_PROTECTION, Command.ANC_ENV_ADAPTIVE, Command.SPATIAL_AUDIO_MODE, Command.DOLBY_MODE)
        ).toSet()

    /** The state values [groups] reads: a screen can keep its rows until one of these changes. */
    public val stateCommands: Set<Command> = ALL + Command.LDAC + Command.FIRMWARE_VERSION + Command.PHONE_CODEC

    /** A row's key: the command's id, marked as SOUNDPEATS' so it never meets another brand's row of the same name. */
    public fun key(command: Command): String = "sp_" + command.id

    /** The rows for what the earbuds have answered, grouped by tab. */
    public fun groups(state: EarbudState, model: Model?): List<SettingGroup> = buildList {
        val hidden = model?.hidden.orEmpty()
        val sound = buildList {
            for (c in SOUND_SWITCHES - hidden) {
                val on = state.switch(c) ?: continue
                add(Setting.Toggle(key(c), on, enabled = on || !state.blockedByLdac(c, model)))
                // Music or Movie mode, shown while the effect is on, as the app does (the mode is sent only then).
                val modeCommand = when (c) { Command.SPATIAL_AUDIO -> Command.SPATIAL_AUDIO_MODE; Command.DOLBY -> Command.DOLBY_MODE; else -> null }
                if (on && modeCommand != null) {
                    val labels = modeCommand.labels
                    add(Setting.Choice(key(modeCommand), labels[state.number(modeCommand) ?: 1], labels.sortedValues()))
                }
            }
            state.number(Command.PANORAMIC_SOUND)?.takeIf { Command.PANORAMIC_SOUND !in hidden }?.let { v ->
                val labels = Command.PANORAMIC_SOUND.labels
                add(Setting.Choice(key(Command.PANORAMIC_SOUND), labels[v], labels.sortedValues()))
            }
            state.number(Command.VOLUME_BALANCE)?.takeIf { Command.VOLUME_BALANCE !in hidden }?.let { add(Setting.Level(key(Command.VOLUME_BALANCE), it.coerceIn(0, PERCENT_MAX), 0, PERCENT_MAX)) }
            state.number(Command.HEARING_PROTECTION)?.takeIf { Command.HEARING_PROTECTION !in hidden }?.let {
                add(Setting.Level(key(Command.HEARING_PROTECTION), it.coerceIn(LIMIT_MIN, PERCENT_MAX), LIMIT_MIN, PERCENT_MAX))
            }
        }
        if (sound.isNotEmpty()) add(SettingGroup("sound_effects", SettingTab.SOUND, sound))
        state.number(Command.PHONE_CODEC)?.let { add(CodecInUse.group(codecName(it))) }
        state.switch(Command.ANC_ENV_ADAPTIVE)?.let {
            add(SettingGroup("noise_adaptive", SettingTab.HOME, listOf(Setting.Toggle(key(Command.ANC_ENV_ADAPTIVE), it))))
        }
        val device = (DEVICE_SWITCHES - hidden).mapNotNull { c -> state.switch(c)?.let { Setting.Toggle(key(c), it) } }
        if (device.isNotEmpty()) add(SettingGroup("other", SettingTab.DEVICE, device))
        // Every SOUNDPEATS model's table has the reboot (03 16); the screen asks the user to confirm first.
        if (state.firmware != null) add(SettingGroup(PowerActions.GROUP, SettingTab.DEVICE, listOf(Setting.Action(PowerActions.RESTART))))
    }

    /**
     * The actions a gesture can be set to: cycling the noise modes only where the earbuds have noise control (issue #501: on a model without it the choice
     * made SOUNDPEATS' own app crash afterwards). An action already set stays in the list, so it can be read and changed.
     */
    public fun touchActions(state: EarbudState, current: Int?): List<Int> =
        CustomKeys.ACTIONS.keys.sorted().filter { it == current || CustomKeys.ACTIONS[it] != ANC_CYCLE || state.supports(Command.ANC_MODE) }

    private const val ANC_CYCLE = "anc_cycle"

    /** The values SOUNDPEATS 2.5.3 has constants for are LDAC (4), Opus (9) and "other" (0); the rest of 0 to 9 it does not name. */
    private fun codecName(value: Int): String = when (Command.PHONE_CODEC.labels[value]) {
        "ldac" -> "LDAC"
        "opus" -> "Opus"
        else -> CodecInUse.OTHER
    }

    /** The command and value a change to one of [groups]' rows sends, or null when the change is not one of them. */
    public fun change(change: SettingChange): Pair<Command, Int>? {
        val command = ALL.firstOrNull { key(it) == change.key } ?: return null
        return when (change) {
            is SettingChange.Toggle -> command to if (change.on) 1 else 0
            is SettingChange.Choice -> command.labels.entries.firstOrNull { it.value == change.option }?.let { command to it.key }
            is SettingChange.Level -> command to change.value
            is SettingChange.Press -> null
            is SettingChange.Remove, is SettingChange.Preset -> null
        }
    }
}
