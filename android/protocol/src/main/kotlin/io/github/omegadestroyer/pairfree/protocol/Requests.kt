package io.github.omegadestroyer.pairfree.protocol

/** Builds the frames the app sends. */
public object Requests {
    /**
     * The GETs sent on connect: every read the app knows and that is safe to send unasked,
     * so one connect captures all a model supports for the device report. The same list as
     * tools/probe.py, in the same order; a test keeps the two in step. Commands marked
     * do-not-probe (for example `connect_classic`) are left out.
     */
    public val ON_CONNECT: List<Command> = listOf(
        Command.FIRMWARE_VERSION, Command.BATTERY_LEFT, Command.BATTERY_RIGHT, Command.BATTERY_CASE,
        Command.ANC_MODE, Command.ANC_LEVEL, Command.TRANSPARENCY_LEVEL, Command.ANC_ENV_ADAPTIVE,
        Command.GAME_MODE, Command.MULTIPOINT, Command.LDAC, Command.LE_AUDIO, Command.IN_EAR_DETECTION,
        Command.TOUCH_DISABLED, Command.CUSTOM_KEYS, Command.PROMPT_VOLUME, Command.AUTO_SHUTDOWN,
        Command.VOICE_LANGUAGE, Command.DYNAMIC_EQ, Command.DYNAMIC_BASS, Command.MOVIE_MODE,
        Command.SPATIAL_AUDIO, Command.PANORAMIC_SOUND, Command.DOLBY, Command.ADAPTIVE_VOLUME,
        Command.PERSONAL_VOLUME, Command.EAR_VOLUME_LEFT, Command.EAR_VOLUME_RIGHT, Command.LIGHT_EFFECT,
        Command.PRIVACY_MODE, Command.FALL_DETECTION, Command.WATER_DRAIN, Command.RESET_STATE,
        Command.FIND_LEFT, Command.FIND_RIGHT,
        Command.EARBUD_COLOR, Command.HEARING_PROTECTION, Command.VOLUME_BALANCE, Command.PHONE_CODEC,
    )

    public val BATTERY: List<Command> = listOf(Command.BATTERY_LEFT, Command.BATTERY_CASE, Command.BATTERY_RIGHT)

    /** Commands that must never go out without the user confirming in that moment (docs/ADDING_A_VENDOR.md). */
    private val NEEDS_CONFIRMATION: Set<Command> = setOf(Command.FACTORY_RESET, Command.REBOOT)

    public fun get(command: Command): ByteArray =
        Frame.build(requireNotNull(command.get) { "${command.id} has no GET" })

    /** A SET with the given payload bytes (each 0 to 255). Refuses factory reset and reboot. */
    public fun set(command: Command, vararg payload: Int): ByteArray {
        require(command !in NEEDS_CONFIRMATION) { "${command.id} needs an explicit user confirmation" }
        require(payload.all { it in 0..0xFF }) { "payload bytes must be 0 to 255" }
        return Frame.build(
            requireNotNull(command.set) { "${command.id} has no SET" },
            ByteArray(payload.size) { payload[it].toByte() },
        )
    }

    /**
     * The GET that shows whether a SET of [command] took effect: its own GET, or for
     * resetting the custom keys, the custom keys. Null when there is nothing to read.
     */
    public fun readBack(command: Command): Command? = when {
        command == Command.RESET_CUSTOM_KEYS -> Command.CUSTOM_KEYS
        // The effect modes have no GET: the switch's reply carries the mode as its third byte.
        command == Command.SPATIAL_AUDIO_MODE -> Command.SPATIAL_AUDIO
        command == Command.DOLBY_MODE -> Command.DOLBY
        command.get != null -> command
        else -> null
    }

    /** Asks a Qualcomm model which GAIA v3 features it has ([EarbudState.gaiaFeatures]). Read-only. */
    public fun gaiaFeatures(): ByteArray = Frame.build(Gaia.GET_FEATURES, vendor = Gaia.VENDOR)

    /**
     * Starts the ear tip fit test on a Qualcomm model, as the official app does: subscribe to
     * the fit feature's notifications, then start. The result arrives about 9 s later
     * ([EarbudState.fit]); the test stops by itself.
     */
    public fun fitTest(): List<ByteArray> = listOf(
        Frame.build(Gaia.REGISTER_NOTIFICATION, byteArrayOf(Gaia.FIT_FEATURE.toByte()), Gaia.VENDOR),
        Frame.build(Gaia.FIT_START, byteArrayOf(Gaia.FIT_START_PAYLOAD.toByte()), Gaia.VENDOR),
    )

    /**
     * Factory reset. The earbuds lose every setting. Build this only from a confirmation
     * the user has just accepted on screen, never from code on its own (docs/ADDING_A_VENDOR.md).
     */
    public fun factoryResetConfirmedByUser(): ByteArray =
        Frame.build(requireNotNull(Command.FACTORY_RESET.set))

    /**
     * Reboot (`03 16`, no payload): the earbuds restart and reconnect. Build this only from a confirmation the user has
     * just accepted on screen (owner, 2026-11-03: restarting is benign enough to offer that way).
     */
    public fun rebootConfirmedByUser(): ByteArray =
        Frame.build(requireNotNull(Command.REBOOT.set))
}
