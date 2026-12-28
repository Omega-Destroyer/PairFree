package io.github.omegadestroyer.pairfree.protocol.edifier

/**
 * Edifier's own per-model menus for noise control and the equalizer
 * (`ProtocolConfigurations.getANC`/`getEQ`, `E:/Builds/research/edifier-2026-12-25/jadx-out/sources/com/edifier/
 * lib_edifier_device/config/ProtocolConfigurations.java`, read in full: `getANC` lines 298-408, 54 `groupIndex`
 * cases, 30 and 52 returning null; `getEQ` lines 411-610, 98 cases, 47 returning null). Each entry is the wire
 * index the app sends/expects (`AncSetRequest`/`EqSetRequest`'s and the read parse's own `index` byte, confirmed
 * in `CommandPayloadManager.getANC`/`getEQ` and `CommandParseManager`'s `anc_query`/`anc_set`/`eq_query` branches)
 * paired with the app's own `AncEnum`/`EqEnum` identifier name; [splitEnumLabel] turns that identifier into the
 * label PairFree shows, since the identifiers are already English words (`AncEnum.java`, `EqEnum.java`'s own
 * value/description pairs name each case in Chinese only for the description string, never read here). A
 * `groupIndex` this table does not list, or whose entry is empty, has no equalizer or noise-control menu on the
 * model that reported it (`ProtocolConfigurations`'s own `null` return for those cases). Some options also carry
 * a continuous gain (`AdjustableGain01`..`0B` beans in `ProtocolConfigurations`, a per-mode dB slider): PairFree
 * only sends the discrete mode switch, not that slider (`data/completeness.json` `edifier-anc-modes`/`edifier-eq`
 * note it as left for a later pass).
 */
internal object EdifierModeTables {
    /** [groupIndex] (`DeviceFunctionQueryResponse.ncGroupIndex`, byte 0 bits 0-3 of `device_function_query`'s reply) to its list of (wire index, `AncEnum` name). */
    val ANC_MODES: Map<Int, List<Pair<Int, String>>> = mapOf(
        1 to listOf(1 to "NoiseCancellationOff", 2 to "NoiseCancellation", 3 to "AmbientSound"),
        2 to listOf(1 to "AmbientSoundOff", 2 to "AmbientSound"),
        3 to listOf(1 to "NoiseCancellationOff", 2 to "NoiseCancellation", 3 to "AdjustableAmbientSound"),
        4 to listOf(1 to "Transparency", 2 to "Close"),
        5 to listOf(1 to "NoiseCancellationOff", 2 to "NoiseCancellationHigh", 3 to "NoiseCancellationMedium", 4 to "AdjustableAmbientSound"),
        6 to listOf(1 to "Standard", 2 to "NoiseCancellationHigh", 3 to "NoiseCancellationMedium", 4 to "AdjustableAmbientSound"),
        7 to listOf(1 to "NoiseCancellationOff", 2 to "NoiseCancellationOn"),
        8 to listOf(1 to "Standard", 2 to "NoiseCancellationHigh", 3 to "NoiseCancellationMedium", 4 to "AmbientSound", 5 to "AdjustableVoiceEnhancement", 6 to "WindReduction"),
        9 to listOf(1 to "Standard", 2 to "NoiseCancellation"),
        10 to listOf(1 to "Standard", 2 to "NoiseCancellationHigh", 3 to "NoiseCancellationMedium", 4 to "AmbientSound", 5 to "WindReduction"),
        11 to listOf(1 to "Standard", 2 to "NoiseCancellationMedium"),
        12 to listOf(1 to "NoiseCancellationOff", 2 to "NoiseCancellation", 3 to "AdjustableAmbientSound"),
        13 to listOf(1 to "Standard", 2 to "NoiseCancellation", 3 to "AdjustableAmbientSound", 4 to "VoiceEnhancement"),
        14 to listOf(1 to "NoiseCancellationOff", 2 to "AdjustableVoiceEnhancement", 3 to "NoiseCancellationMedium", 4 to "NoiseCancellationHigh", 5 to "NoiseCancellationAdaptive"),
        15 to listOf(1 to "NoiseCancellationHighMode", 2 to "NoiseCancellationMediumMode", 3 to "AdjustableAmbientSound", 4 to "StandardMode", 5 to "WindReductionMode"),
        16 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "WindReduction", 4 to "AdjustableAmbientSound", 5 to "NoiseCancellationOff"),
        17 to listOf(1 to "NoiseCancellationAdaptive", 2 to "AdjustableAmbientSound", 3 to "NoiseCancellationOff"),
        18 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "AdjustableAmbientSound", 4 to "NoiseCancellationOff"),
        19 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "NoiseCancellationLow", 4 to "AmbientSound", 5 to "WindReduction", 6 to "NoiseCancellationOff"),
        20 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationBroad", 3 to "AdjustableAmbientSound", 4 to "NoiseCancellationOff"),
        21 to listOf(1 to "NoiseCancellationMedium", 2 to "AdjustableAmbientSound", 3 to "WindReduction"),
        22 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationBroad", 3 to "WindReduction", 4 to "AdjustableAmbientSound", 5 to "NoiseCancellationOff"),
        23 to listOf(1 to "NoiseCancellationOn", 2 to "AdjustableAmbientSound", 3 to "NoiseCancellationOff"),
        24 to listOf(1 to "NoiseCancellation", 2 to "AdjustableAmbientSound", 3 to "WindReduction"),
        25 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "NoiseCancellationAdaptive", 4 to "WindReduction", 5 to "AdjustableAmbientSound", 6 to "NoiseCancellationOff"),
        26 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationLow", 3 to "WindReduction", 4 to "AdjustableAmbientSound", 5 to "NoiseCancellationOff"),
        27 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "NoiseCancellationBroad", 4 to "WindReduction", 5 to "AdjustableAmbientSound", 6 to "NoiseCancellationOff"),
        28 to listOf(1 to "NoiseCancellation", 2 to "AdjustableAmbientSound", 3 to "NoiseCancellationOff"),
        29 to listOf(1 to "NoiseCancellationAdaptive", 2 to "NoiseCancellationHigh", 3 to "NoiseCancellationMedium", 4 to "AmbientSound", 5 to "WindReduction", 6 to "NoiseCancellationOff"),
        // 30: ProtocolConfigurations.getANC returns null (no noise-control menu on this groupIndex).
        31 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "NoiseCancellationLow", 4 to "AdjustableAmbientSound", 5 to "WindReduction", 6 to "NoiseCancellationOff"),
        32 to listOf(1 to "NoiseCancellationAdaptive", 2 to "NoiseCancellationHigh", 3 to "NoiseCancellationMedium", 4 to "AmbientSound", 5 to "WindReduction", 6 to "NoiseCancellationOff"),
        33 to listOf(1 to "NoiseCancellationLow", 2 to "AmbientSound"),
        34 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "WindReduction", 4 to "AmbientSound", 5 to "NoiseCancellationOff"),
        35 to listOf(1 to "NoiseCancellation", 2 to "AmbientSound"),
        36 to listOf(1 to "NoiseCancellationAdaptive", 2 to "NoiseCancellation", 3 to "AmbientSound", 4 to "WindReduction", 5 to "NoiseCancellationOff"),
        37 to listOf(1 to "NoiseCancellationLow", 2 to "NoiseCancellationOff"),
        38 to listOf(1 to "NoiseCancellation", 2 to "NoiseCancellationOff"),
        39 to listOf(1 to "NoiseCancellationAdaptive", 2 to "NoiseCancellationOff"),
        40 to listOf(1 to "NoiseCancellationOn", 2 to "AmbientSound", 3 to "NoiseCancellationOff"),
        41 to listOf(1 to "NoiseCancellationAdaptive", 2 to "NoiseCancellationMedium", 3 to "AmbientSound", 4 to "WindReduction", 5 to "NoiseCancellationOff"),
        42 to listOf(1 to "NoiseCancellationMedium", 2 to "NoiseCancellationOff"),
        43 to listOf(1 to "NoiseCancellation", 2 to "AmbientSound", 3 to "WindReduction", 4 to "NoiseCancellationOff"),
        44 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "WindReduction", 4 to "AmbientSound", 5 to "NoiseCancellationOff"),
        45 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "NoiseCancellationAdaptive", 4 to "AmbientSound", 5 to "NoiseCancellationOff"),
        46 to listOf(1 to "NoiseCancellationAdaptive", 2 to "NoiseCancellationHigh", 3 to "NoiseCancellationMedium", 4 to "WindReduction", 5 to "AmbientSound", 6 to "NoiseCancellationOff"),
        47 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "WindReduction", 4 to "AmbientSound", 5 to "NoiseCancellationOff"),
        48 to listOf(1 to "NoiseCancellationAdaptive", 2 to "NoiseCancellationHigh", 3 to "NoiseCancellationMedium", 4 to "WindReduction", 5 to "AmbientSound", 6 to "NoiseCancellationOff"),
        49 to listOf(1 to "NoiseCancellation", 2 to "NoiseCancellationAdaptive", 3 to "AmbientSound", 4 to "NoiseCancellationOff"),
        50 to listOf(1 to "NoiseCancellation", 2 to "NoiseCancellationAdaptive", 3 to "AmbientSound", 4 to "NoiseCancellationOff"),
        51 to listOf(1 to "NoiseCancellationHigh", 2 to "NoiseCancellationMedium", 3 to "WindReduction", 4 to "AmbientSound", 5 to "NoiseCancellationOff"),
        // 52: ProtocolConfigurations.getANC returns null (no noise-control menu on this groupIndex).
        53 to listOf(1 to "NoiseCancellationAdaptive", 2 to "WindReduction", 3 to "AmbientSound", 4 to "NoiseCancellationOff"),
        54 to listOf(1 to "NoiseCancellation", 2 to "AmbientSound", 3 to "NoiseCancellationOff"),
    )

    /** [groupIndex] (`DeviceFunctionQueryResponse.eqGroupIndex`, byte 13 of `device_function_query`'s reply) to its list of (wire index, `EqEnum` name). */
    val EQ_MODES: Map<Int, List<Pair<Int, String>>> = mapOf(
        1 to listOf(0 to "Classic", 1 to "Popular", 2 to "Classical", 3 to "Rock"),
        2 to listOf(0 to "Classic", 1 to "Popular", 2 to "Classical", 3 to "Rock", 4 to "Dance", 5 to "Blues"),
        3 to listOf(0 to "Classic", 1 to "Popular", 2 to "Rock"),
        4 to listOf(0 to "Classic", 1 to "Popular", 2 to "Classical", 3 to "Rock", 4 to "Customized"),
        5 to listOf(0 to "LeftBalance", 1 to "RightBalance"),
        6 to listOf(0 to "Standard", 1 to "Surround", 2 to "Game"),
        7 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Audiophile"),
        8 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Surround", 3 to "Audiophile"),
        9 to listOf(0 to "Pure", 1 to "Hifi", 2 to "Stax"),
        10 to listOf(0 to "Classic", 1 to "Monitor", 2 to "Variable", 3 to "Vocal", 4 to "Customized"),
        11 to listOf(0 to "Space", 1 to "Game", 2 to "Pure", 3 to "Dynamic", 4 to "Audiophile"),
        12 to listOf(0 to "Music", 1 to "Game", 2 to "Movie", 3 to "Customized"),
        13 to listOf(0 to "Theater", 1 to "Game", 2 to "Customized"),
        14 to listOf(0 to "Music", 1 to "Game", 2 to "Movie"),
        15 to listOf(0 to "Music", 1 to "Movie", 2 to "Game", 3 to "Customized"),
        16 to listOf(0 to "Classic", 1 to "Monitor", 2 to "Variable", 3 to "Vocal", 4 to "Customized"),
        17 to listOf(0 to "Classic", 1 to "BassBoost"),
        18 to listOf(0 to "Classic", 1 to "Monitor", 2 to "Game", 3 to "Vocal", 4 to "Customized"),
        19 to listOf(0 to "Music", 1 to "Monitor", 2 to "Game", 3 to "Movie", 4 to "Customized"),
        20 to listOf(0 to "Classic", 1 to "Popular", 2 to "BassBoost"),
        21 to listOf(0 to "Movie", 1 to "Music", 2 to "News", 3 to "Game", 4 to "Customized"),
        22 to listOf(0 to "Original", 1 to "Dynamic", 2 to "Monitor", 3 to "Audiophile"),
        23 to listOf(0 to "Original", 1 to "Dynamic", 2 to "Electrostatic", 3 to "Audiophile"),
        24 to listOf(0 to "Classic", 1 to "Dynamic", 3 to "Customized"),
        25 to listOf(0 to "Classic", 1 to "HeavyBass", 2 to "Vocal", 3 to "Customized"),
        26 to listOf(0 to "Classic", 1 to "Popular", 2 to "Classical", 3 to "Rock", 4 to "Theater"),
        27 to listOf(0 to "Classic", 1 to "Classical", 2 to "HeavyBass", 3 to "Rock", 4 to "Audiophile"),
        28 to listOf(0 to "Music", 1 to "Game", 2 to "Movie", 3 to "Outdoor"),
        29 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost"),
        30 to listOf(0 to "Monitor", 1 to "Music", 2 to "Customized"),
        31 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "HeavyBass"),
        32 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "Audiophile"),
        33 to listOf(0 to "Popular", 1 to "Classical", 2 to "Rock", 3 to "Customized"),
        34 to listOf(0 to "Classic", 1 to "HeavyBass", 2 to "Vocal", 3 to "Customized"),
        35 to listOf(0 to "Classic", 1 to "Popular", 2 to "Classical", 3 to "Rock", 4 to "Theater", 5 to "Customized"),
        36 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "BassBoost", 4 to "TrebleBoost"),
        37 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "BassBoost", 4 to "TrebleBoost", 5 to "Audiophile"),
        38 to listOf(0 to "Concert", 1 to "Playhouse", 2 to "HifiLive"),
        39 to listOf(0 to "Movie", 1 to "Music", 2 to "News", 3 to "Game"),
        40 to listOf(0 to "Music", 1 to "Party", 2 to "Audiobook", 3 to "Movie", 4 to "Game", 5 to "Customized"),
        41 to listOf(0 to "Music", 1 to "FPS", 2 to "RTS", 3 to "Movie", 4 to "Customized"),
        42 to listOf(0 to "Classic", 1 to "HeavyBass", 2 to "Rock", 3 to "Audiophile"),
        43 to listOf(0 to "Standard", 1 to "Dynamic", 2 to "Electrostatic", 3 to "Audiophile"),
        44 to listOf(0 to "Music", 1 to "Movie", 2 to "Game", 3 to "Karaoke", 4 to "Customized"),
        45 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "HeavyBass", 4 to "Customized"),
        46 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 5 to "SpatialAudio"),
        // 47: ProtocolConfigurations.getEQ returns null (no equalizer menu on this groupIndex).
        48 to listOf(0 to "Music", 1 to "Game", 2 to "Movie", 3 to "Outdoor", 4 to "Customized"),
        49 to listOf(0 to "EDIFIER", 1 to "Classical", 2 to "Rock", 3 to "Customized"),
        50 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "Theater"),
        51 to listOf(0 to "EDIFIER", 1 to "Dynamic", 2 to "Customized"),
        52 to listOf(0 to "EDIFIER", 1 to "Classical", 2 to "Rock", 3 to "BassBoost", 4 to "Audiophile"),
        53 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "Customized"),
        54 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "SpatialAudio", 5 to "Customized"),
        55 to listOf(0 to "EDIFIER", 1 to "Dynamic", 2 to "Vocal", 3 to "BassBoost", 4 to "TrebleBoost", 5 to "Audiophile"),
        56 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "HeavyBass", 4 to "Audiophile"),
        57 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "SpatialAudio", 5 to "PrivacyProtection"),
        58 to listOf(0 to "Classic", 1 to "Popular", 2 to "Classical", 3 to "Rock", 4 to "SpatialAudio"),
        59 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "Audiophile"),
        60 to listOf(0 to "EDIFIER", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "Customized"),
        61 to listOf(0 to "Classic", 1 to "Popular", 2 to "Classical", 3 to "Rock", 4 to "Theater", 5 to "Customized"),
        62 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "Theater", 5 to "Customized"),
        63 to listOf(0 to "Music", 1 to "Party", 2 to "Audiobook", 3 to "Game", 4 to "Customized"),
        64 to listOf(0 to "EDIFIER", 1 to "Dynamic", 2 to "Vocal", 3 to "HeavyBass", 4 to "Audiophile"),
        65 to listOf(0 to "Music", 1 to "Game", 2 to "Movie", 3 to "VirtualSurround"),
        66 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "SpatialAudio", 5 to "Audiophile"),
        67 to listOf(0 to "Classic", 1 to "Variable", 2 to "Vocal", 3 to "Customized"),
        68 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "Soft", 4 to "SpatialAudio", 5 to "PrivacyProtection"),
        69 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "Soft", 4 to "SpatialAudio"),
        70 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "Soft", 4 to "SpatialAudio", 5 to "Audiophile"),
        71 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "Soft"),
        72 to listOf(0 to "Classic", 1 to "Monitor", 2 to "Variable", 3 to "Customized"),
        73 to listOf(0 to "EDIFIER", 1 to "Dynamic", 2 to "Vocal", 3 to "Theater", 4 to "Audiophile"),
        74 to listOf(0 to "EDIFIER", 1 to "BassBoost", 2 to "Vocal", 3 to "TrebleBoost", 4 to "Customized"),
        75 to listOf(0 to "BassBoost", 1 to "TrebleBoost", 2 to "Pure", 3 to "Dynamic", 4 to "Audiophile"),
        76 to listOf(0 to "Music", 1 to "Party", 2 to "Movie", 3 to "Game", 4 to "Karaoke", 5 to "Customized"),
        77 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "Soft", 4 to "SpatialAudio", 5 to "Customized"),
        78 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "Monitor", 4 to "Audiophile"),
        79 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "TrebleBoost", 4 to "BassBoost", 5 to "SpatialAudio", 6 to "Audiophile"),
        80 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "Soft", 4 to "PrivacyProtection", 5 to "Audiophile"),
        81 to listOf(0 to "Concert", 1 to "Playhouse", 2 to "HifiLive", 3 to "Movie", 4 to "FixedSurround"),
        82 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "Monitor"),
        83 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "Monitor", 4 to "BassBoost", 5 to "TrebleBoost", 6 to "Audiophile"),
        84 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "HeavyBass", 4 to "SpatialAudio", 5 to "Audiophile"),
        85 to listOf(0 to "Music", 1 to "Monitor", 2 to "Movie", 3 to "Game", 4 to "Customized"),
        86 to listOf(0 to "EDIFIER", 1 to "Dynamic", 2 to "Vocal", 3 to "BassBoost", 4 to "Audiophile"),
        87 to listOf(0 to "EDIFIER", 1 to "Dynamic", 2 to "BassBoost", 3 to "ClearVocal", 4 to "TrebleBoost", 5 to "Audiophile"),
        88 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "BassBoost", 4 to "Audiophile"),
        89 to listOf(0 to "Dynamic", 1 to "Classic", 2 to "BassBoost", 3 to "ClearVocal", 4 to "TrebleBoost"),
        90 to listOf(0 to "Classic", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "Dynamic", 5 to "Customized"),
        91 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "BassBoost", 4 to "PrivacyProtection", 5 to "Audiophile"),
        92 to listOf(0 to "Dynamic", 1 to "Original", 2 to "Vocal", 3 to "BassBoost", 4 to "SpatialAudio", 5 to "PrivacyProtection"),
        93 to listOf(0 to "EDIFIER", 1 to "BassBoost", 2 to "ClearVocal", 3 to "TrebleBoost", 4 to "HifiOriginal", 5 to "Audiophile"),
        94 to listOf(0 to "Pure", 1 to "Dynamic", 2 to "Vocal", 3 to "BassBoost", 4 to "TrebleBoost", 5 to "AiMelody", 6 to "HearingPersonalized"),
        95 to listOf(0 to "Music", 1 to "Game", 2 to "Movie", 3 to "WideSoundstage"),
        96 to listOf(0 to "BassBoost", 1 to "TrebleBoost", 2 to "Pure", 3 to "Dynamic"),
        97 to listOf(0 to "EDIFIER", 1 to "Dynamic", 2 to "Electrostatic", 3 to "BassBoost", 4 to "Audiophile"),
        98 to listOf(0 to "Knobs", 1 to "DspCustomized"),
    )

    /**
     * Turns an `AncEnum`/`EqEnum` identifier (already an English word, just PascalCase, for example
     * `"NoiseCancellationHigh"`) into a space-separated label, so PairFree need not hand-author a label string for
     * every one of the ~75 distinct identifiers across both tables. A run of capitals (an acronym the app itself
     * wrote as such, `"FPS"`, `"RTS"`, `"EDIFIER"`) is kept together rather than split letter by letter.
     */
    fun splitEnumLabel(name: String): String {
        if (name.isNotEmpty() && name.all { it.isUpperCase() || it.isDigit() }) return name
        return name
            .replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ")
            .replace(Regex("(?<=[A-Z])(?=[A-Z][a-z])"), " ")
    }

    /**
     * One of `ProtocolConfigurations.getAmbientLight`'s effects for a `groupIndex`: the wire's own `lightIndex`, the
     * `AmbientLightEnum` identifier (`splitEnumLabel`-ready), whether this is the one "ambient light switch" entry
     * every group ends with ([isSwitch]; `isLightSwitch` in the app), and, for every other entry, the brightness
     * range it offers ([brightMin]/[brightMax]/[brightStep], always a percentage in this table) and whether it also
     * offers a speed dial 1-10 ([hasSpeed]). Colour (a free RGB triple on most entries, a fixed Cold/Power choice on
     * a few) is read back from the device and resent unchanged rather than exposed as its own control this pass
     * (`edifier-lighting`); so is the separate ambient-light timer (`getAmbientLightTimers`, `ambient_light_timer`).
     */
    class AmbientLightEffect(val lightIndex: Int, val enumName: String, val isSwitch: Boolean, val brightMin: Int = 0, val brightMax: Int = 0, val brightStep: Int = 1, val hasSpeed: Boolean = false)

    /**
     * [groupIndex] (read from the device's own `ambient_light_query`/`_set` reply, byte 0: `DeviceFunctionQueryResponse`
     * carries no group for this feature, confirmed by reading its full 32-byte constructor) to the full effect list
     * `ProtocolConfigurations.getAmbientLight` gives that group (lines 759-1226, the only 4 cases: 19, 30, 32, 36;
     * every other groupIndex returns null, meaning no ambient light menu at all on the model that reported it).
     */
    val AMBIENT_LIGHT: Map<Int, List<AmbientLightEffect>> = mapOf(
        19 to listOf(
            AmbientLightEffect(1, "AtmosphereBreath", false, 20, 60, 20, true),
            AmbientLightEffect(2, "FantasyTide", false, 20, 60, 20, true),
            AmbientLightEffect(3, "PureStatic", false, 20, 60, 20, false),
            AmbientLightEffect(4, "ColorfulRipple", false, 20, 60, 20, false),
            AmbientLightEffect(5, "AtmosphereLightFlow", false, 20, 60, 20, true),
            AmbientLightEffect(6, "DynamicLightShadow", false, 20, 60, 20, false),
            AmbientLightEffect(7, "AtmosphereLightSwitch", true),
        ),
        30 to listOf(
            AmbientLightEffect(1, "BlueShadowFloating", false, 10, 100, 10, false),
            AmbientLightEffect(2, "DynamicLightShadow", false, 10, 100, 10, true),
            AmbientLightEffect(3, "ColorfulWaveTraverse", false, 10, 100, 10, false),
            AmbientLightEffect(4, "AtmosphereBreath", false, 10, 100, 10, true),
            AmbientLightEffect(5, "MonochromeFlow", false, 10, 100, 10, true),
            AmbientLightEffect(6, "DayNightFlow", false, 10, 100, 10, false),
            AmbientLightEffect(7, "ShadowFollowsLight", false, 10, 100, 10, false),
            AmbientLightEffect(8, "WhiteWallGlory", false, 10, 100, 10, false),
            AmbientLightEffect(9, "SparklingStar", false, 10, 100, 10, false),
            AmbientLightEffect(10, "PureStatic", false, 10, 100, 10, false),
            AmbientLightEffect(11, "FantasyTide", false, 10, 100, 10, true),
            AmbientLightEffect(12, "EmotionRhythm", false, 0, 0, 1, false),
            AmbientLightEffect(13, "ColorfulRipple", false, 10, 100, 10, false),
            AmbientLightEffect(14, "CrystalStrobe", false, 10, 100, 10, false),
            AmbientLightEffect(15, "BroadShadowMove", false, 10, 100, 10, false),
            AmbientLightEffect(16, "AtmosphereLightSwitch", true),
        ),
        32 to listOf(
            AmbientLightEffect(1, "AtmosphereBreath", false, 10, 100, 10, true),
            AmbientLightEffect(2, "FantasyTide", false, 10, 100, 10, true),
            AmbientLightEffect(3, "PureStatic", false, 10, 100, 10, false),
            AmbientLightEffect(4, "ColorfulRipple", false, 10, 100, 10, false),
            AmbientLightEffect(5, "AtmosphereLightFlow", false, 10, 100, 10, true),
            AmbientLightEffect(6, "DynamicLightShadow", false, 10, 100, 10, false),
            AmbientLightEffect(7, "AtmosphereLightSwitch", true),
        ),
        36 to listOf(
            AmbientLightEffect(1, "ConstantLight", false, 10, 100, 10, false),
            AmbientLightEffect(2, "Breath", false, 10, 100, 10, true),
            AmbientLightEffect(3, "Gradient", false, 10, 100, 10, true),
            AmbientLightEffect(4, "AtmosphereLightSwitch", true),
        ),
    )

    /**
     * `ProtocolConfigurations.getAmbientLightTimers()`: a fixed, non-groupIndex-parameterized list of 9 entries across two
     * groups (group 1, read from the timer's own `ambient_light_timer_query`/`_set` reply byte 0: Off/30/60/90/Custom;
     * group 2: Off/5/10/Custom). PairFree offers the named presets (wire index to minutes); the Custom entry of each
     * group (timeIndex 4 and 3) needs an arbitrary value, not a fixed choice, and is not offered this pass.
     */
    val AMBIENT_LIGHT_TIMERS: Map<Int, List<Pair<Int, Int>>> = mapOf(
        1 to listOf(0 to 0, 1 to 30, 2 to 60, 3 to 90),
        2 to listOf(0 to 0, 1 to 5, 2 to 10),
    )

    /** `ProtocolConfigurations.getAiAgentRole(2)`'s fixed 11-role list (lines 3010-3012; every other groupIndex returns null): wire index to `AiAgentRoleEnum` name. */
    val AI_AGENT_ROLES: List<Pair<Int, String>> = listOf(
        1 to "GeneralQuestionAnswering",
        2 to "EmotionalExpert",
        3 to "TravelBlogger",
        4 to "Copywriter",
        5 to "FitnessCoach",
        6 to "LearningPartner",
        7 to "StockExpert",
        8 to "EncyclopediaAssistant",
        9 to "HealthMaster",
        10 to "SeniorProgrammer",
        11 to "EducationExpert",
    )

    /** `ProtocolConfigurations.getAiTalkMode(0 or 1)`'s fixed 2-entry list (lines 2996-3001): wire index to `AiTalkModeEnum` name. */
    val AI_TALK_MODES: List<Pair<Int, String>> = listOf(0 to "Wakeup", 1 to "Continuous")

    /**
     * `ProtocolConfigurations.getWakeupRespond(1)`'s fixed 3-entry list (lines 3003-3008; `groupIndex` 0 returns null,
     * so this menu is offered only where the ai_agent_query reply's own mode-1 groupIndex byte reads 1): wire index
     * to `AiWakeupRespondEnum` name.
     */
    val AI_WAKEUP_RESPONDS: List<Pair<Int, String>> = listOf(1 to "VoiceAndScreen", 2 to "SoundAndScreen", 3 to "Screen")

    /** `ProtocolConfigurations.getHotNewsMode()`'s fixed 4-entry list: wire index to `HotNewsModeType` name. */
    val HOT_NEWS_MODES: List<Pair<Int, String>> = listOf(0 to "HotSearch", 1 to "Entertainment", 2 to "Life", 3 to "Society")

    /** `ProtocolConfigurations.getBassOutputRatio()`'s fixed 3-entry list: wire index to `BassOutputRatioType` name. */
    val BASS_OUTPUT_RATIOS: List<Pair<Int, String>> = listOf(0 to "OneToOne", 1 to "OneToTwo", 2 to "OneToThree")

    /** `BassOutputLevel`'s 3 values (`bean/enum/BassOutputLevel.java`): wire value to name. */
    val BASS_OUTPUT_LEVELS: List<Pair<Int, String>> = listOf(0 to "High", 1 to "Medium", 2 to "Low")

    /** `BassOutputSlope`'s 4 values (`bean/enum/BassOutputSlope.java`): wire value to its dB/octave magnitude. */
    val BASS_OUTPUT_SLOPES: List<Pair<Int, Int>> = listOf(0 to 6, 1 to 12, 2 to 18, 3 to 24)

    /**
     * Touch/gesture control (`ProtocolConfigurations.getControl`, `CommandIndex.getTapQuery`/`getTapSet` = EC 240/241,
     * `commandOffset`+240/241, read in full): keyed by the per-model groupIndex from `device_function_query`'s own `tap`
     * field (`DeviceFunctionQueryResponse.tap`, byte 16, `this.tap = payload[16] & 255`), each gesture (`ControlOptionEnum`,
     * read in full) maps to the list of actions (`ControlItemEnum`, the action's own literal index in this table, not the
     * enum's own `.getValue()`) that gesture can be set to on that model. Read mechanically from `getControl`'s ~1728-line body
     * (lines 1241-2969) by a script that resolved its per-groupIndex Kotlin source into this table (left/right sides of a TWS
     * pair use distinct gesture names, e.g. `LeftDouble`/`RightDouble`, so one flat map needs no separate per-side structure).
     * 10 of the 92 groupIndexes (17, 26, 31, 39, 42, 48, 49, 64, 71, 72) have no static item surviving once the
     * ones with live-cross-referenced sub-choices are excluded: each is an option (sometimes the gesture's only
     * assignable item, groupIndex 42's `NoFunction` aside) whose entire item list is the model's own live ANC,
     * Scene, EQ or ambient-light list, letting the user pick 2 or more of the model's own modes to cycle through
     * by touch; they are not in this table (open, `edifier-touch-control` in `data/completeness.json`,
     * `docs/edifier/PROTOCOL.md`). The other 7 groupIndexes this method lists but a first pass left out
     * (18, 21, 22, 33, 34, 36, 37) branch only on the exact groupIndex value for one fixed item (`SceneMode`
     * vs `GameMode`), fully static once resolved by hand; they are built here, 82 of 92 groupIndexes in all.
     */
    class TouchOption(val gesture: String, val items: List<Pair<Int, String>>)

    val TOUCH_CONTROL: Map<Int, List<TouchOption>> = mapOf(
        1 to listOf(
            TouchOption("LeftDouble", listOf(1 to "MonitorSwitch", 2 to "PlayPause", 3 to "PreviousSong", 4 to "VolumeUp", 5 to "VoiceAssistant")),
            TouchOption("RightDouble", listOf(1 to "MonitorSwitch", 2 to "PlayPause", 3 to "NextSong", 4 to "VolumeDown", 5 to "VoiceAssistant")),
        ),
        2 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PlayPause", 2 to "PreviousSong", 3 to "VolumeUp", 4 to "VoiceAssistant")),
            TouchOption("RightDouble", listOf(1 to "PlayPause", 2 to "NextSong", 3 to "VolumeDown", 4 to "VoiceAssistant")),
        ),
        3 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoiseCancellationCycle", 2 to "PlayPause", 3 to "PreviousSong", 4 to "VoiceAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoiseCancellationCycle", 2 to "PlayPause", 3 to "NextSong", 4 to "VoiceAssistant")),
        ),
        4 to listOf(
            TouchOption("LeftDouble", listOf(1 to "ModeSelect", 2 to "PreviousSong", 3 to "VolumeUp", 4 to "PlayPause", 5 to "VoiceAssistant")),
            TouchOption("RightDouble", listOf(1 to "ModeSelect", 2 to "NextSong", 3 to "VolumeDown", 4 to "PlayPause", 5 to "VoiceAssistant")),
        ),
        5 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PlayPause", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "VoiceAssistant", 5 to "GameSwitch")),
            TouchOption("LeftTriple", listOf(1 to "PlayPause", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "VoiceAssistant", 5 to "GameSwitch")),
            TouchOption("RightDouble", listOf(1 to "PlayPause", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "GameSwitch")),
            TouchOption("RightTriple", listOf(1 to "PlayPause", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "GameSwitch")),
        ),
        6 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PlayPause", 2 to "VolumeUp", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "GameSwitch", 6 to "ModeSelect")),
            TouchOption("LeftTriple", listOf(1 to "PlayPause", 2 to "VolumeUp", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "GameSwitch", 6 to "ModeSelect")),
            TouchOption("RightDouble", listOf(1 to "PlayPause", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "GameSwitch", 6 to "ModeSelect")),
            TouchOption("RightTriple", listOf(1 to "PlayPause", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "GameSwitch", 6 to "ModeSelect")),
        ),
        7 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PlayPause", 2 to "NoiseReductionMode", 3 to "VoiceAssistant")),
            TouchOption("LeftTriple", listOf(1 to "AudioEffectSwitch", 2 to "PreviousSong", 3 to "NextSong")),
            TouchOption("RightDouble", listOf(1 to "PlayPause", 2 to "NoiseReductionMode", 3 to "VoiceAssistant")),
            TouchOption("RightTriple", listOf(1 to "AudioEffectSwitch", 2 to "PreviousSong", 3 to "NextSong")),
        ),
        8 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PlayPause", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant", 7 to "ModeSelect")),
            TouchOption("LeftTriple", listOf(1 to "PlayPause", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant", 7 to "ModeSelect")),
            TouchOption("RightDouble", listOf(1 to "PlayPause", 2 to "VolumeDown", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant", 7 to "ModeSelect")),
            TouchOption("RightTriple", listOf(1 to "PlayPause", 2 to "VolumeDown", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant", 7 to "ModeSelect")),
        ),
        9 to listOf(
            TouchOption("LeftDouble", listOf(1 to "ModeSelect", 2 to "PreviousSong", 3 to "VolumeUp", 4 to "PlayPause", 5 to "VoiceAssistant", 6 to "GameMode")),
            TouchOption("LeftTriple", listOf(1 to "ModeSelect", 2 to "PreviousSong", 3 to "VolumeUp", 4 to "PlayPause", 5 to "VoiceAssistant", 6 to "GameMode")),
            TouchOption("RightDouble", listOf(1 to "ModeSelect", 2 to "NextSong", 3 to "VolumeDown", 4 to "PlayPause", 5 to "VoiceAssistant", 6 to "GameMode")),
            TouchOption("RightTriple", listOf(1 to "ModeSelect", 2 to "NextSong", 3 to "VolumeDown", 4 to "PlayPause", 5 to "VoiceAssistant", 6 to "GameMode")),
        ),
        10 to listOf(
            TouchOption("Double", listOf(1 to "PausePlay", 2 to "GameMode", 3 to "AudioEffectSwitch", 4 to "VoiceAssistant")),
            TouchOption("Triple", listOf(1 to "PausePlay", 2 to "GameMode", 3 to "AudioEffectSwitch", 4 to "VoiceAssistant")),
        ),
        11 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "VolumeDown", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "VolumeDown", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant")),
        ),
        12 to listOf(
            TouchOption("Double", listOf(1 to "ModeSelect", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "VoiceAssistant", 7 to "GameMode")),
            TouchOption("Triple", listOf(1 to "ModeSelect", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "VoiceAssistant", 7 to "GameMode")),
            TouchOption("Long", listOf(1 to "ModeSelect", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "VoiceAssistant", 7 to "GameMode")),
            TouchOption("CallOnlyDouble", listOf(1 to "NoSetting", 2 to "RejectCall", 3 to "CallMute")),
            TouchOption("CallOnlyTriple", listOf(1 to "NoSetting", 2 to "RejectCall", 3 to "CallMute")),
            TouchOption("CallOnlyLongS201", listOf(1 to "NoSetting", 2 to "RejectCall", 3 to "CallMute")),
        ),
        13 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "GameMode", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "GameMode", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "GameMode", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "GameMode", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "GameMode", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "GameMode", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt")),
        ),
        14 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "GameMode", 5 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "GameMode", 5 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "GameMode", 5 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "GameMode", 5 to "WakeUpVoiceAssistantAlt")),
        ),
        15 to listOf(
            TouchOption("Single", listOf(1 to "StandardMode", 2 to "NoiseCancellation", 3 to "AmbientSound")),
        ),
        16 to listOf(
            TouchOption("Single", listOf(1 to "DeepNoiseCancellation", 2 to "ComfortNoiseCancellation", 3 to "WindNoiseResistance", 4 to "AmbientSound", 5 to "NoiseCancellationOff")),
            TouchOption("Double", listOf(1 to "MusicMode", 2 to "GameMode", 3 to "TheaterMode")),
            TouchOption("Long", listOf(0 to "NoFunction", 1 to "VoiceAssistant")),
        ),
        18 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "VoiceAssistant", 5 to "SceneMode")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "VoiceAssistant", 5 to "SceneMode")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "SceneMode")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "SceneMode")),
        ),
        19 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        20 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeAdjustment", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeAdjustment", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeAdjustment", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeAdjustment", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeAdjustment", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeAdjustment", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        21 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "VoiceAssistant", 5 to "SceneMode")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "VoiceAssistant", 5 to "SceneMode")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "SceneMode")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "SceneMode")),
        ),
        22 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "VoiceAssistant", 5 to "GameMode")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "VolumeUp", 3 to "PreviousSong", 4 to "VoiceAssistant", 5 to "GameMode")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "GameMode")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "VolumeDown", 3 to "NextSong", 4 to "VoiceAssistant", 5 to "GameMode")),
        ),
        23 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant")),
        ),
        24 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        25 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        27 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        28 to listOf(
            TouchOption("Double", listOf(2 to "GameMode", 3 to "VoiceAssistant", 4 to "EarTipSwitch")),
            TouchOption("Single", listOf(2 to "GameMode", 3 to "VoiceAssistant", 4 to "EarTipSwitch")),
        ),
        29 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt", 7 to "GameMode")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt", 7 to "GameMode")),
            TouchOption("LeftLong", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt", 7 to "GameMode")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt", 7 to "GameMode")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt", 7 to "GameMode")),
            TouchOption("RightLong", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "WakeUpVoiceAssistantAlt", 7 to "GameMode")),
        ),
        30 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "GameSwitch", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "GameSwitch", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "GameSwitch", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "GameSwitch", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "GameSwitch", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "GameSwitch", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "WakeUpVoiceAssistantAlt")),
        ),
        32 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        33 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        34 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        36 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        37 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        38 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        40 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "GameMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        41 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
        ),
        43 to listOf(
            TouchOption("Single", listOf(1 to "NoFunction")),
        ),
        44 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        45 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "PreviousSong", 2 to "NextSong", 3 to "VolumeUp", 4 to "VolumeDown", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        46 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
        ),
        47 to listOf(
            TouchOption("Double", listOf(1 to "PausePlay", 2 to "ConnectMode", 3 to "SceneMode")),
            TouchOption("Triple", listOf(1 to "PausePlay", 2 to "ConnectMode", 3 to "SceneMode")),
            TouchOption("Single", listOf(1 to "PausePlay", 2 to "ConnectMode", 3 to "SceneMode")),
        ),
        50 to listOf(
            TouchOption("LeftDouble", listOf(1 to "StartTranslateDialog", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "StartTranslateDialog", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "StartTranslateDialog", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "StartTranslateDialog", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        51 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "GameMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "GameMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "GameMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "GameMode", 9 to "WakeUpVoiceAssistantAlt")),
        ),
        52 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 9 to "SceneMode", 10 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 9 to "SceneMode", 10 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 9 to "SceneMode", 10 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 9 to "SceneMode", 10 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 9 to "SceneMode", 10 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "StartTranslateDialog", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 9 to "SceneMode", 10 to "WakeUpVoiceAssistantAlt")),
        ),
        53 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        54 to listOf(
            TouchOption("Double", listOf(1 to "NoFunction", 2 to "WakeUpVoiceAssistantAlt", 3 to "TakePhoto")),
        ),
        55 to listOf(
            TouchOption("Double", listOf(1 to "PausePlay", 2 to "SceneMode", 3 to "BluetoothModeSwitch")),
            TouchOption("Triple", listOf(1 to "PausePlay", 2 to "SceneMode", 3 to "BluetoothModeSwitch")),
            TouchOption("Single", listOf(1 to "PausePlay", 2 to "SceneMode", 3 to "BluetoothModeSwitch")),
        ),
        56 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "VoiceAssistant", 9 to "TakePhoto")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "VoiceAssistant", 9 to "TakePhoto")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "VoiceAssistant", 9 to "TakePhoto")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "VoiceAssistant", 9 to "TakePhoto")),
        ),
        57 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "AiAssistant", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeAdjustment", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "AiAssistant", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeAdjustment", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "AiAssistant", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeAdjustment", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "AiAssistant", 3 to "PausePlay", 4 to "PreviousSong", 5 to "NextSong", 6 to "VolumeAdjustment", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
        ),
        58 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "TakePhoto")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "TakePhoto")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "TakePhoto")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "GameMode", 6 to "VoiceAssistant", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "TakePhoto")),
        ),
        59 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "NoiseReductionMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "NoiseReductionMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "NoiseReductionMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "NoiseReductionMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
        ),
        60 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
        ),
        61 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "GameMode", 5 to "VoiceAssistant")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "GameMode", 5 to "VoiceAssistant")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "GameMode", 5 to "TakePhoto")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "PreviousSong", 3 to "NextSong", 4 to "GameMode", 5 to "VoiceAssistant")),
        ),
        62 to listOf(
            TouchOption("Double", listOf(1 to "PausePlay", 2 to "ModeSelect", 3 to "AudioEffectSwitch")),
            TouchOption("Triple", listOf(1 to "PausePlay", 2 to "ModeSelect", 3 to "AudioEffectSwitch")),
            TouchOption("Single", listOf(1 to "PausePlay", 2 to "ModeSelect", 3 to "AudioEffectSwitch")),
        ),
        63 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PreviousSong", 3 to "NextSong", 4 to "VolumeUp", 5 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        65 to listOf(
            TouchOption("LeftSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("RightSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 7 to "VolumeUp", 8 to "VolumeDown", 9 to "AiAssistant")),
        ),
        66 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "WakeUpVoiceAssistantAlt", 8 to "GameMode")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "WakeUpVoiceAssistantAlt", 8 to "GameMode")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "WakeUpVoiceAssistantAlt", 8 to "GameMode")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "WakeUpVoiceAssistantAlt", 8 to "GameMode")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "WakeUpVoiceAssistantAlt", 8 to "GameMode")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "WakeUpVoiceAssistantAlt", 8 to "GameMode")),
        ),
        67 to listOf(
            TouchOption("Double", listOf(1 to "PausePlay", 2 to "BluetoothModeSwitch", 3 to "BatteryReport")),
            TouchOption("Triple", listOf(1 to "PausePlay", 2 to "BluetoothModeSwitch", 3 to "BatteryReport")),
            TouchOption("Single", listOf(1 to "PausePlay", 2 to "BluetoothModeSwitch", 3 to "BatteryReport")),
        ),
        68 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "SceneMode", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
        ),
        69 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "EqSwitch", 3 to "NextSong")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "EqSwitch", 3 to "NextSong")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "EqSwitch", 3 to "NextSong")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "EqSwitch", 3 to "NextSong")),
        ),
        70 to listOf(
            TouchOption("Double", listOf(1 to "SceneMode", 2 to "ConnectMode", 3 to "LightEffectSwitch")),
            TouchOption("Triple", listOf(1 to "SceneMode", 2 to "ConnectMode", 3 to "LightEffectSwitch")),
            TouchOption("Single", listOf(1 to "SceneMode", 2 to "ConnectMode", 3 to "LightEffectSwitch")),
        ),
        73 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 8 to "WakeUpVoiceAssistantAlt")),
        ),
        74 to listOf(
            TouchOption("LeftDouble", listOf(1 to "PausePlay", 2 to "EqSwitch", 3 to "NoiseReductionMode")),
            TouchOption("LeftTriple", listOf(1 to "PausePlay", 2 to "EqSwitch", 3 to "NoiseReductionMode")),
            TouchOption("RightDouble", listOf(1 to "PausePlay", 2 to "EqSwitch", 3 to "NoiseReductionMode")),
            TouchOption("RightTriple", listOf(1 to "PausePlay", 2 to "EqSwitch", 3 to "NoiseReductionMode")),
        ),
        75 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "VoiceAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "VoiceAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "VoiceAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameMode", 8 to "VoiceAssistant")),
        ),
        76 to listOf(
            TouchOption("LeftSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "NoiseReductionMode", 8 to "SceneMode", 9 to "WakeUpVoiceAssistantAlt")),
        ),
        77 to listOf(
            TouchOption("Single", listOf(1 to "NoFunction")),
            TouchOption("Double", listOf(1 to "NoFunction")),
        ),
        78 to listOf(
            TouchOption("LeftSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("LeftSlide", listOf(1 to "SlideVolumeOff", 2 to "SlideVolumeOn")),
            TouchOption("RightSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "NoiseReductionMode", 6 to "SceneMode", 7 to "WakeUpVoiceAssistantAlt")),
            TouchOption("RightSlide", listOf(1 to "SlideVolumeOff", 2 to "SlideVolumeOn")),
        ),
        79 to listOf(
            TouchOption("Single", listOf(1 to "NoiseReductionMode", 2 to "SceneMode")),
            TouchOption("Double", listOf(1 to "NoiseReductionMode", 2 to "SceneMode")),
        ),
        80 to listOf(
            TouchOption("Double", listOf(1 to "SceneMode", 2 to "VoiceAssistant", 3 to "TransparencySwitch")),
            TouchOption("Triple", listOf(1 to "SceneMode", 2 to "VoiceAssistant", 3 to "TransparencySwitch")),
        ),
        81 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "SceneMode", 9 to "AiAssistant")),
        ),
        82 to listOf(
            TouchOption("Single", listOf(2 to "MusicOrGameOrDolby")),
            TouchOption("Double", listOf(2 to "MusicOrGameOrDolby")),
        ),
        83 to listOf(
            TouchOption("Single", listOf(1 to "NoFunction", 3 to "SceneMode")),
            TouchOption("Double", listOf(1 to "NoFunction", 3 to "SceneMode")),
        ),
        84 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
        ),
        86 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 9 to "AiAssistant")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "SceneMode", 9 to "AiAssistant")),
        ),
        87 to listOf(
            TouchOption("Single", listOf(1 to "NoFunction")),
        ),
        88 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 7 to "GameSwitch", 8 to "AiAssistant")),
        ),
        89 to listOf(
            TouchOption("Double", listOf(1 to "SceneMode", 2 to "VoiceAssistant")),
            TouchOption("Triple", listOf(1 to "SceneMode", 2 to "VoiceAssistant")),
        ),
        90 to listOf(
            TouchOption("Single", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
            TouchOption("Double", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
            TouchOption("Triple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
            TouchOption("Long", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
        ),
        91 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "VolumeUp", 7 to "VolumeDown", 8 to "AiAssistant")),
        ),
        92 to listOf(
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 5 to "VolumeUp", 6 to "VolumeDown", 8 to "GameMode", 9 to "AiAssistant")),
        ),
        96 to listOf(
            TouchOption("LeftSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "SceneMode", 7 to "AiAssistant")),
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "SceneMode", 7 to "AiAssistant")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "SceneMode", 7 to "AiAssistant")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "SceneMode", 7 to "AiAssistant")),
            TouchOption("LeftSlide", listOf(1 to "SlideVolumeOff", 2 to "SlideVolumeOn")),
            TouchOption("RightSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "SceneMode", 7 to "AiAssistant")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "SceneMode", 7 to "AiAssistant")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "SceneMode", 7 to "AiAssistant")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong", 6 to "SceneMode", 7 to "AiAssistant")),
            TouchOption("RightSlide", listOf(1 to "SlideVolumeOff", 2 to "SlideVolumeOn")),
        ),
        97 to listOf(
            TouchOption("LeftSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong")),
            TouchOption("LeftDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong")),
            TouchOption("LeftTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong")),
            TouchOption("LeftLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong")),
            TouchOption("LeftSlide", listOf(1 to "SlideVolumeOff", 2 to "SlideVolumeOn")),
            TouchOption("RightSingle", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong")),
            TouchOption("RightDouble", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong")),
            TouchOption("RightTriple", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong")),
            TouchOption("RightLong", listOf(1 to "NoFunction", 2 to "PausePlay", 3 to "PreviousSong", 4 to "NextSong")),
            TouchOption("RightSlide", listOf(1 to "SlideVolumeOff", 2 to "SlideVolumeOn")),
        ),
    )

    /** `ControlOptionEnum`'s own wire value per gesture name, read in full (`ControlOptionEnum.java`). */
    val TOUCH_GESTURE_VALUES: Map<String, Int> = mapOf(
        "LeftDouble" to 1, "RightDouble" to 2, "LeftTriple" to 3, "RightTriple" to 4, "Double" to 5, "Triple" to 6, "Long" to 7, "LeftLong" to 8, "RightLong" to 9, "Single" to 10, "LeftSlide" to 11, "RightSlide" to 12, "CallLeftDouble" to 17, "CallRightDouble" to 18, "CallLeftTriple" to 19, "CallRightTriple" to 20, "CallOnlyDouble" to 21, "CallOnlyTriple" to 22, "CallOnlyLongS201" to 23, "CallLeftLong" to 24, "CallRightLong" to 25, "KeyLightEffect" to 26, "ScreenModeSwitch" to 27, "LeftSingle" to 28, "RightSingle" to 29, "HeadsetPowerKeySingle" to 30, "HeadsetPowerKeyDouble" to 31
    )
}
