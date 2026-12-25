package io.github.omegadestroyer.pairfree.protocol.shokz

/**
 * What differs model to model in the Shokz app, read from its `AppConstant`, `CommonDeviceDataUtil`, `CustomEQUtil` and the button
 * screens (data/shokz/research/FINDINGS.md sections 2, 4 and 6): which service UUID the model answers on, its equalizer's named
 * presets (each a fixed curve the app sends along with the mode byte; "zeros" means the mode alone picks the sound on the earbuds'
 * side), its custom equalizer's band count, and its button and gesture options. Never copy one model's table to another.
 */
public object ShokzCatalog {
    // The app's two band-5 gain sets (AppConstant.EQ_*), named by the app's own gesture of Vocal/Bass/Treble.
    private val VOCAL_1 = listOf(-4, 0, 3, 2, 2)
    private val BASS_1 = listOf(2, 1, -2, -1, 0)
    private val TREBLE_1 = listOf(-1, 0, 0, 1, 3)
    private val VOCAL_2 = listOf(-6, -2, 4, 5, 1)
    private val BASS_2 = listOf(9, -7, 0, 0, 0)
    private val TREBLE_2 = listOf(0, 0, 1, 4, 5)
    private val ZEROS_5 = listOf(0, 0, 0, 0, 0)
    private val SWIM_DYZQ = listOf(2, 1, -2, -1, 0)

    public const val MODE_STANDARD: Int = 1
    public const val MODE_VOCAL: Int = 2
    public const val MODE_BASS: Int = 3
    public const val MODE_TREBLE: Int = 4
    public const val MODE_CUSTOM_1: Int = 5
    public const val MODE_CUSTOM_2: Int = 6
    public const val MODE_SWIMMING: Int = 7
    public const val MODE_CLASSIC: Int = 8
    public const val MODE_PRIVATE: Int = 9
    public const val MODE_VOLUME_BOOST: Int = 10
    public const val MODE_SWIMMING_VOCAL: Int = 12

    /** One named preset: the app's own words, the mode byte it writes, and the gains it sends with it ([ZEROS_5] when the mode alone matters). */
    public data class EqPreset(val name: String, val mode: Int, val gains: List<Int>)

    private fun preset(name: String, mode: Int, gains: List<Int>) = EqPreset(name, mode, gains)

    /** `ear, slot action code, the other ear's code`: both ears are written together from one option (the app's paired screens). */
    public data class ButtonOption(val left: Int, val right: Int)

    /** A button or gesture slot whose options write both ears from one choice. */
    public data class PairedSlot(val id: Int, val key: String, val options: List<ButtonOption>, val bothEars: Boolean = false)

    /** A slot whose left and right ears are set independently, each from its own option list (OpenDots 2, OpenDots Air, OpenFit Air 2). */
    public data class PerEarSlot(val id: Int, val key: String, val leftOptions: List<Int>, val rightOptions: List<Int>)

    /** Everything about one model beyond the shared commands. [family] is `'A'` (Shokz TLV) or `'B'` (OpenRun Pro's GAIA). */
    public data class Info(
        val family: Char,
        val uuid: String,
        val eqBands: Int = 5,
        val eqPresets: List<EqPreset> = emptyList(),
        val pairedButtons: List<PairedSlot> = emptyList(),
        val perEarButtons: List<PerEarSlot> = emptyList(),
        val swimShortcuts: Boolean = false,
    )

    private fun fef0(eqBands: Int = 5, eqPresets: List<EqPreset> = emptyList(), paired: List<PairedSlot> = emptyList(), perEar: List<PerEarSlot> = emptyList(), swim: Boolean = false) =
        Info('A', ShokzWire.FEF0, eqBands, eqPresets, paired, perEar, swim)
    private fun fc4a(eqBands: Int = 5, eqPresets: List<EqPreset> = emptyList(), paired: List<PairedSlot> = emptyList(), perEar: List<PerEarSlot> = emptyList(), swim: Boolean = false) =
        Info('A', ShokzWire.FC4A, eqBands, eqPresets, paired, perEar, swim)
    private fun spp(eqBands: Int = 5, eqPresets: List<EqPreset> = emptyList(), paired: List<PairedSlot> = emptyList(), swim: Boolean = false) =
        Info('A', ShokzWire.SPP, eqBands, eqPresets, paired, emptyList(), swim)

    // Action codes (NEW.getKeyCustomNameByValue): 0 none, 1 play/pause, 2 previous, 3 next, 4 volume up, 5 volume down, 6 voice assistant,
    // 7/11 answer or end a call, 8/10 reject a call, 12 noise control, 13 start/stop recording, 14 mark important, 15 metronome, 16 wake word.
    public val ACTION_NAMES: Map<Int, String> = mapOf(
        0 to "none", 1 to "play_pause", 2 to "previous", 3 to "next", 4 to "volume_up", 5 to "volume_down", 6 to "assistant",
        7 to "answer", 8 to "reject", 10 to "reject", 11 to "answer", 12 to "noise", 13 to "recording", 14 to "mark_important",
        15 to "metronome", 16 to "wake_word",
    )

    private fun pair(vararg p: Pair<Int, Int>) = p.map { ButtonOption(it.first, it.second) }

    public val MODELS: Map<String, Info> = mapOf(
        "OpenRun Pro" to Info('B', ShokzWire.SPP),

        "OpenFit" to spp(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("treble", MODE_TREBLE, TREBLE_1)),
            paired = listOf(
                PairedSlot(1, "double", pair(1 to 1, 1 to 3, 1 to 2, 1 to 6)),
                PairedSlot(2, "hold", pair(2 to 3, 5 to 4, 6 to 6)),
            ),
        ),
        "OpenFit SE" to spp(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("treble", MODE_TREBLE, TREBLE_1)),
            paired = listOf(
                PairedSlot(1, "double", pair(1 to 1, 1 to 3, 1 to 2, 1 to 6)),
                PairedSlot(2, "hold", pair(2 to 3, 5 to 4, 6 to 6)),
            ),
        ),
        "OpenFit Air" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_2), preset("bass", MODE_BASS, BASS_2), preset("treble", MODE_TREBLE, TREBLE_2)),
            paired = listOf(
                PairedSlot(1, "double", pair(1 to 3, 1 to 1, 1 to 2, 1 to 6, 0 to 0)),
                PairedSlot(2, "hold", pair(5 to 4, 2 to 3, 6 to 6, 0 to 0)),
            ),
        ),
        "OpenFit Air SE" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_2), preset("bass", MODE_BASS, BASS_2), preset("treble", MODE_TREBLE, TREBLE_2)),
        ),
        "OpenRun Pro 2" to fef0(
            eqPresets = listOf(
                preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_2), preset("bass", MODE_BASS, BASS_2), preset("treble", MODE_TREBLE, TREBLE_2),
                preset("classic", MODE_CLASSIC, ZEROS_5), preset("volume_boost", MODE_VOLUME_BOOST, ZEROS_5), preset("private", MODE_PRIVATE, ZEROS_5),
            ),
        ),
        "OpenMeet" to fef0(eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1))),
        "OpenSwim Pro" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("swimming", MODE_SWIMMING, ZEROS_5)),
            swim = true,
        ),
        "OpenTri" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("swimming", MODE_SWIMMING, ZEROS_5)),
            swim = true,
        ),
        "OpenSwim Pro 2" to fc4a(
            eqPresets = listOf(
                preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1),
                preset("swimming", MODE_SWIMMING, SWIM_DYZQ), preset("swimming_vocal", MODE_SWIMMING_VOCAL, ZEROS_5),
            ),
            swim = true,
        ),
        "OpenComm2 2025 Upgrade" to fef0(eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1))),
        "OpenComm2 (TOKYO MER edition)" to fef0(eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1))),
        "OpenMeet2" to fc4a(eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1))),

        "OpenFit 2" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("treble", MODE_TREBLE, TREBLE_2), preset("private", MODE_PRIVATE, ZEROS_5)),
            paired = listOf(
                PairedSlot(16, "click", pair(1 to 1, 0 to 0)),
                PairedSlot(17, "double", pair(3 to 3, 2 to 3, 2 to 2, 0 to 0)),
                PairedSlot(19, "triple", pair(2 to 2, 3 to 3, 0 to 0)),
                PairedSlot(18, "hold", pair(5 to 4, 4 to 5, 6 to 6, 0 to 0)),
            ),
        ),
        "OpenFit 2+" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("treble", MODE_TREBLE, TREBLE_2), preset("private", MODE_PRIVATE, ZEROS_5)),
            paired = listOf(
                PairedSlot(16, "click", pair(1 to 1, 0 to 0)),
                PairedSlot(17, "double", pair(3 to 3, 2 to 3, 2 to 2, 0 to 0)),
                PairedSlot(19, "triple", pair(2 to 2, 3 to 3, 0 to 0)),
                PairedSlot(18, "hold", pair(5 to 4, 4 to 5, 6 to 6, 0 to 0)),
            ),
        ),
        "OpenFit 2 SE" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("treble", MODE_TREBLE, TREBLE_2), preset("private", MODE_PRIVATE, ZEROS_5)),
            paired = listOf(
                PairedSlot(16, "click", pair(1 to 1, 0 to 0)),
                PairedSlot(17, "double", pair(3 to 3, 2 to 3, 2 to 2, 0 to 0)),
                PairedSlot(19, "triple", pair(2 to 2, 3 to 3, 0 to 0)),
                PairedSlot(18, "hold", pair(5 to 4, 4 to 5, 6 to 6, 0 to 0)),
            ),
        ),
        "OpenFit Pro" to fef0(
            eqBands = 10,
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("treble", MODE_TREBLE, TREBLE_2), preset("private", MODE_PRIVATE, ZEROS_5)),
            paired = listOf(
                PairedSlot(16, "click", pair(1 to 1, 0 to 0)),
                PairedSlot(17, "double", pair(3 to 3, 2 to 2, 6 to 6, 0 to 0)),
                PairedSlot(19, "triple", pair(2 to 2, 3 to 3, 6 to 6, 0 to 0)),
                PairedSlot(18, "hold", pair(12 to 12, 0 to 0)),
                PairedSlot(20, "click_hold", pair(5 to 4, 4 to 5, 0 to 0)),
            ),
        ),
        "OpenFit 2 AI" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("treble", MODE_TREBLE, TREBLE_1), preset("private", MODE_PRIVATE, ZEROS_5)),
            paired = listOf(
                PairedSlot(16, "click", pair(1 to 1, 0 to 0)),
                PairedSlot(17, "double", pair(3 to 3, 2 to 3, 2 to 2, 5 to 4, 4 to 5, 16 to 16, 0 to 0, 14 to 14)),
                PairedSlot(19, "triple", pair(2 to 2, 2 to 3, 3 to 3, 5 to 4, 4 to 5, 0 to 0)),
                PairedSlot(18, "hold", pair(13 to 13, 5 to 4, 4 to 5, 6 to 6, 0 to 0)),
                PairedSlot(20, "click_hold", pair(5 to 4, 0 to 0)),
            ),
        ),

        "OpenDots ONE" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("private", MODE_PRIVATE, ZEROS_5)),
            paired = listOf(
                PairedSlot(33, "double_tap", pair(1 to 1, 0 to 0)),
                PairedSlot(1, "double_pinch", pair(1 to 1, 0 to 0)),
                PairedSlot(34, "triple_tap", pair(2 to 3, 0 to 0)),
                PairedSlot(2, "long_pinch", pair(5 to 4, 6 to 6, 2 to 3, 0 to 0)),
            ),
        ),
        "OpenDots ONE SE" to fef0(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, VOCAL_1), preset("bass", MODE_BASS, BASS_1), preset("private", MODE_PRIVATE, ZEROS_5)),
            paired = listOf(
                PairedSlot(33, "double_tap", pair(1 to 1, 0 to 0)),
                PairedSlot(1, "double_pinch", pair(1 to 1, 0 to 0)),
                PairedSlot(34, "triple_tap", pair(2 to 3, 0 to 0)),
                PairedSlot(2, "long_pinch", pair(5 to 4, 6 to 6, 2 to 3, 0 to 0)),
            ),
        ),

        "OpenDots 2" to fc4a(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, ZEROS_5), preset("bass", MODE_BASS, ZEROS_5), preset("private", MODE_PRIVATE, ZEROS_5)),
            perEar = listOf(
                PerEarSlot(16, "pinch_1", listOf(1, 2, 3, 4, 5, 6, 0), listOf(1, 2, 3, 4, 5, 6, 0)),
                PerEarSlot(17, "pinch_2", listOf(2, 3, 1, 4, 5, 6, 0), listOf(3, 2, 1, 4, 5, 6, 0)),
                PerEarSlot(18, "pinch_hold", listOf(5, 4, 0), listOf(4, 5, 0)),
                PerEarSlot(33, "tap_2", listOf(1, 2, 3, 4, 5, 6, 0), listOf(1, 2, 3, 4, 5, 6, 0)),
                PerEarSlot(34, "tap_3", listOf(0, 2, 3, 4, 5, 6, 1), listOf(0, 2, 3, 4, 5, 6, 1)),
            ),
        ),
        "OpenDots Air" to fc4a(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, ZEROS_5), preset("bass", MODE_BASS, ZEROS_5), preset("private", MODE_PRIVATE, ZEROS_5)),
            perEar = listOf(
                PerEarSlot(16, "pinch_1", listOf(5, 2, 3, 1, 4, 6, 0), listOf(4, 2, 3, 1, 5, 6, 0)),
                PerEarSlot(17, "pinch_2", listOf(2, 3, 1, 4, 5, 6, 0), listOf(3, 2, 1, 4, 5, 6, 0)),
                PerEarSlot(33, "tap_2", listOf(1, 2, 3, 4, 5, 6, 0), listOf(1, 2, 3, 4, 5, 6, 0)),
                PerEarSlot(34, "tap_3", listOf(0, 2, 3, 1, 4, 5, 6), listOf(0, 2, 3, 1, 4, 5, 6)),
            ),
        ),
        "OpenFit Air 2" to fc4a(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, ZEROS_5), preset("bass", MODE_BASS, ZEROS_5), preset("private", MODE_PRIVATE, ZEROS_5)),
            perEar = listOf(
                PerEarSlot(16, "press_1", listOf(1, 2, 3, 6, 0), listOf(1, 2, 3, 6, 0)),
                PerEarSlot(17, "press_2", listOf(3, 1, 2, 6, 0), listOf(3, 1, 2, 6, 0)),
                PerEarSlot(19, "press_3", listOf(2, 1, 3, 6, 0), listOf(2, 1, 3, 6, 0)),
                PerEarSlot(18, "press_hold", listOf(5, 4, 1, 2, 3, 6, 0), listOf(4, 5, 1, 2, 3, 6, 0)),
            ),
        ),

        "OpenRun Air 2" to fc4a(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, ZEROS_5), preset("volume_boost", MODE_VOLUME_BOOST, ZEROS_5), preset("private", MODE_PRIVATE, ZEROS_5)),
            paired = listOf(
                PairedSlot(16, "press", pair(1 to 1, 0 to 0), bothEars = true),
                PairedSlot(17, "double_press", pair(3 to 3, 2 to 2, 6 to 6, 0 to 0), bothEars = true),
                PairedSlot(19, "triple_press", pair(2 to 2, 3 to 3, 6 to 6, 0 to 0), bothEars = true),
                PairedSlot(18, "long_press", pair(6 to 6, 0 to 0), bothEars = true),
            ),
        ),
        "OpenRun Pro 2s" to fc4a(
            eqPresets = listOf(preset("standard", MODE_STANDARD, ZEROS_5), preset("vocal", MODE_VOCAL, ZEROS_5), preset("bass", MODE_BASS, ZEROS_5), preset("treble", MODE_TREBLE, ZEROS_5), preset("classic", MODE_CLASSIC, TREBLE_2)),
            paired = listOf(
                PairedSlot(17, "double", pair(3 to 3, 15 to 15, 2 to 2, 6 to 6), bothEars = true),
                PairedSlot(19, "triple", pair(2 to 2, 15 to 15, 3 to 3, 6 to 6), bothEars = true),
                PairedSlot(18, "long", pair(15 to 15, 6 to 6, 2 to 2, 3 to 3), bothEars = true),
            ),
        ),
    )

    /** The model's info, or the generic family-A defaults when the device is not in [MODELS] (an unlisted model: FINDINGS.md says every recognised name needs its service UUID exactly, so an unknown one gets no family-A service to try). */
    public fun of(name: String?): Info? = name?.let { MODELS[it] }
}
