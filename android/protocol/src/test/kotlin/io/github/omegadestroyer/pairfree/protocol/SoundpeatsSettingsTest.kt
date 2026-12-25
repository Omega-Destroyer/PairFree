package io.github.omegadestroyer.pairfree.protocol

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SoundpeatsSettingsTest {
    @Test
    fun onlyWhatTheEarbudsAnswered() {
        assertTrue(SoundpeatsSettings.groups(EarbudState(), null).isEmpty(), "nothing answered, nothing shown")
        val state = EarbudState(
            mapOf(
                Command.DYNAMIC_BASS to Value.Switch(true),
                Command.PANORAMIC_SOUND to Value.Number(2),
                Command.VOLUME_BALANCE to Value.Number(40),
                Command.HEARING_PROTECTION to Value.Number(20),
                Command.PRIVACY_MODE to Value.Switch(false),
                Command.ANC_ENV_ADAPTIVE to Value.Switch(true),
            ),
        )
        val groups = SoundpeatsSettings.groups(state, null).associateBy { it.key }
        assertEquals(setOf("sound_effects", "noise_adaptive", "other"), groups.keys)
        val sound = groups.getValue("sound_effects")
        assertEquals(SettingTab.SOUND, sound.tab)
        assertEquals(
            listOf(
                Setting.Toggle("sp_dynamic_bass", true),
                Setting.Choice("sp_panoramic_sound", "movie", listOf("normal", "music", "movie")),
                Setting.Level("sp_volume_balance", 40, 0, 100),
                Setting.Level("sp_hearing_protection", 50, 50, 100),
            ),
            sound.settings,
        )
        assertEquals(SettingTab.HOME, groups.getValue("noise_adaptive").tab)
        assertEquals(listOf(Setting.Toggle("sp_privacy_mode", false)), groups.getValue("other").settings)
    }

    /** Music or Movie mode of the spatial audio and Dolby effects (issue #127): the third byte of the switch's reply, shown while the switch is on, written to 03 59 or 03 54. */
    @Test
    fun theEffectModesComeFromTheSwitchReplyAndAreWrittenToTheirOwnCommands() {
        fun reply(command: Command, vararg payload: Int) = EarbudState().update(Frame.reply(command.get!! or Wire.REPLY_MASK, payload.joinToString("") { "%02x".format(it) }))
        val on = reply(Command.SPATIAL_AUDIO, 0, 1, 2)
        assertEquals(true, on.switch(Command.SPATIAL_AUDIO))
        assertEquals(2, on.number(Command.SPATIAL_AUDIO_MODE))
        assertEquals(
            listOf(Setting.Toggle("sp_spatial_audio", true), Setting.Choice("sp_spatial_audio_mode", "movie", listOf("music", "movie"))),
            SoundpeatsSettings.groups(on, null).single { it.key == "sound_effects" }.settings,
        )
        // on with no mode byte shows Music; off shows no mode row
        assertEquals(1, reply(Command.DOLBY, 0, 1).number(Command.DOLBY_MODE))
        val off = reply(Command.SPATIAL_AUDIO, 0, 0)
        assertNull(off.number(Command.SPATIAL_AUDIO_MODE))
        assertEquals(listOf(Setting.Toggle("sp_spatial_audio", false)), SoundpeatsSettings.groups(off, null).single { it.key == "sound_effects" }.settings)
        // the writes are the app's: 03 59 and 03 54 with 1 or 2, read back through the switch's own GET
        assertEquals(Command.SPATIAL_AUDIO_MODE to 1, SoundpeatsSettings.change(SettingChange.Choice("sp_spatial_audio_mode", "music")))
        assertEquals(Command.DOLBY_MODE to 2, SoundpeatsSettings.change(SettingChange.Choice("sp_dolby_mode", "movie")))
        assertEquals("ff0400010 00a035902".replace(" ", ""), Requests.set(Command.SPATIAL_AUDIO_MODE, 2).hex())
        assertEquals(Command.SPATIAL_AUDIO, Requests.readBack(Command.SPATIAL_AUDIO_MODE))
        assertEquals(Command.DOLBY, Requests.readBack(Command.DOLBY_MODE))
    }

    @Test
    fun theCodecInUseShowsOnceReported() {
        fun shown(v: Int) = SoundpeatsSettings.groups(EarbudState(mapOf(Command.PHONE_CODEC to Value.Number(v))), null)
            .single { it.key == CodecInUse.KEY }
        assertEquals(SettingTab.DEVICE, shown(4).tab)
        assertEquals(listOf(Setting.Information(CodecInUse.KEY, "LDAC")), shown(4).settings)
        assertEquals(listOf(Setting.Information(CodecInUse.KEY, "Opus")), shown(9).settings)
        assertEquals(listOf(Setting.Information(CodecInUse.KEY, CodecInUse.OTHER)), shown(0).settings)
    }

    @Test
    fun changesAreTheOfficialAppsCommands() {
        assertEquals(Command.DYNAMIC_BASS to 0, SoundpeatsSettings.change(SettingChange.Toggle("sp_dynamic_bass", false)))
        assertEquals(Command.PANORAMIC_SOUND to 1, SoundpeatsSettings.change(SettingChange.Choice("sp_panoramic_sound", "music")))
        assertEquals(Command.VOLUME_BALANCE to 55, SoundpeatsSettings.change(SettingChange.Level("sp_volume_balance", 55)))
        assertNull(SoundpeatsSettings.change(SettingChange.Toggle("sp_factory_reset", true)), "only the rows it builds")
        assertNull(SoundpeatsSettings.change(SettingChange.Toggle("dynamic_bass", true)), "another brand's row")
    }

    /**
     * The Connected screen keeps its SOUNDPEATS rows until one of [SoundpeatsSettings.stateCommands] changes. A command the rows read that is not in
     * the set would leave them stale (the codec in use was one): no other command's value may change what [SoundpeatsSettings.groups] returns.
     */
    @Test
    fun theRowsReadNothingOutsideTheKeptSet() {
        val base = mapOf(
            Command.DYNAMIC_BASS to Value.Switch(true),
            Command.PANORAMIC_SOUND to Value.Number(2),
            Command.LDAC to Value.Switch(true),
            Command.FIRMWARE_VERSION to Value.Text("FW"),
        )
        val models = listOf(null) + Models.ALL.take(40)
        for (model in models) {
            val before = SoundpeatsSettings.groups(EarbudState(base), model)
            for (command in Command.entries.filter { it !in SoundpeatsSettings.stateCommands }) {
                for (value in listOf(Value.Switch(true), Value.Switch(false), Value.Number(1), Value.Number(7))) {
                    val after = SoundpeatsSettings.groups(EarbudState(base + (command to value)), model)
                    assertEquals(before, after, "${command.name} = $value changes the rows of ${model?.code}, so it belongs in stateCommands")
                }
            }
        }
    }

    @Test
    fun theCodecInUseIsInTheKeptSet() {
        assertTrue(Command.PHONE_CODEC in SoundpeatsSettings.stateCommands)
    }

    /** Issue #501: the POP Clip2 answers movie mode and adaptive volume, but SOUNDPEATS' list for it names neither; and it has no noise control. */
    @Test
    fun aModelShowsOnlyTheSettingsItsFeatureListNames() {
        val clip2 = Models.find("S19", null)!!
        val state = EarbudState(mapOf(Command.MOVIE_MODE to Value.Switch(false), Command.SPATIAL_AUDIO to Value.Switch(false), Command.ADAPTIVE_VOLUME to Value.Switch(false)))
        val keys = SoundpeatsSettings.groups(state, clip2).flatMap { it.settings }.map { it.key }
        assertEquals(listOf("sp_spatial_audio"), keys)
        val anc = CustomKeys.ACTIONS.entries.single { it.value == "anc_cycle" }.key
        assertTrue(anc !in SoundpeatsSettings.touchActions(state, null))
        assertTrue(anc in SoundpeatsSettings.touchActions(state, anc))
    }
}
