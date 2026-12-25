package io.github.omegadestroyer.pairfree.protocol.oneplus

/** One noise mode of a model: its protocol index, a key for its kind ("off", "noise_cancelling", "smart", ...) and its sub-modes. */
public data class OneplusNoise(val index: Int, val type: String, val children: List<OneplusNoise> = emptyList())

/** One equalizer preset: the byte HeyMelody writes for it and the name its English strings give. */
public data class OneplusPreset(val index: Int, val name: String)

/** A function a touch gesture can have: a key the screens know and the number a key assignment writes for it. */
public data class OneplusFunction(val key: String, val wire: Int)

/** A stem gesture of a model: its key ("single", "double", "triple", "hold"), the button action byte and the functions it may be given. */
public data class OneplusTouch(
    val gesture: String,
    val actionByte: Int,
    val functions: List<OneplusFunction>,
    val button: Int = 1,
    /** realme Link's gestures name the device type and side of their key record (`0401`: left 1, right 2, both 4); 0 for HeyMelody's, which are written for each earbud. */
    val deviceType: Int = 0,
    /** "left", "right" or "whole" for a realme Link gesture; empty for HeyMelody's, which have a row for each earbud. */
    val side: String = "",
)

/**
 * One OnePlus or OPPO earbuds model from HeyMelody's bundled catalog (data/oneplus/devices.json). [id] is the product id the earbuds
 * report (three bytes as hex); [names] are the Bluetooth names the catalog lists.
 */
public data class OneplusModel(
    val id: String,
    val name: String,
    val names: List<String>,
    val brand: String,
    val hidden: Boolean,
    val noise: List<OneplusNoise>,
    val presets: List<OneplusPreset>,
    val customEq: Boolean,
    val gameMode: Boolean,
    val touch: List<OneplusTouch> = emptyList(),
    /** The bands of a custom equalizer in Hz and how many custom equalizers the earbuds keep; empty and 0 without one. */
    val customFrequencies: List<Int> = emptyList(),
    val customSlots: Int = 0,
    /** True when a long press steps through a choice of the noise modes that is the same for both earbuds (`longPressType` 0 in the catalog). */
    val noiseCycle: Boolean = false,
    /** The spatial audio types the earbuds take (0 off, 1 fixed, 2 head tracking); empty without spatial audio. */
    val spatialTypes: List<Int> = emptyList(),
    /** True when the earbuds can be made to play a sound so they can be found. */
    val find: Boolean = false,
    /** The feature ids of the plain on/off switches the model has (`0403`, feature id and 0 or 1), from the catalog's flags. */
    val switches: List<Int> = emptyList(),
    /** The prompt volume bar's lowest and highest value (`0427` writes it, `0130` reads it); empty when the model has none. */
    val promptVolume: List<Int> = emptyList(),
    /** True when the model has the tap sensitivity bar (`042D` writes 1 to 5, `0133` reads it). */
    val tapLevel: Boolean = false,
    /** True when the model has the ear tip fit test (`fitDetection` in the catalog). */
    val fitTest: Boolean = false,
    /** True when HeyMelody shows its codec screen for the model (`highAudio` in the catalog): the chosen codec and the high-resolution switch together (`0114`, `0123`, `041A`). */
    val codecChoice: Boolean = false,
    /** True for a model of realme Link's tables (docs/oneplus/PROTOCOL.md, section 14): its channel is the standard serial port (`1101`) unless [selfService]. */
    val realme: Boolean = false,
    /** True when realme Link opens the protocol's own `079A` service for the model (`sppUUIDType` SELF_PROTOCOL) instead of the standard serial port. */
    val selfService: Boolean = false,
    /** The type byte of the noise writes: 1, or 2 for the models whose `noiseControlProtocol` is FREE_STYLE (realme Buds Air 3S, DIZO Buds Z Power). */
    val noiseWriteType: Int = 1,
    /** The bass screen: "single" (a switch and one level, realme Link's ITEM_DYNAMIC_LOW_SOUND), "bands3" (three levels, ITEM_DYNAMIC_SOUND_EFFECT) or empty. */
    val bass: String = "",
    /** True when the model has the volume enhancer screen (`0407`, realme Link's ITEM_SOUND_ENHANCE). */
    val volumeEnhancer: Boolean = false,
    /** True for the Airoha models of realme Link (`headset/ld`: realme Buds Air and Air Neo): RACE over Airoha's serial service, not the OPOv1 protocol ([RealmeAirTalk]). */
    val airoha: Boolean = false,
    /** True when the Airoha model has realme Link's dynamic bass switch (the PEQ index, [RealmeAirTalk]). */
    val dynamicBass: Boolean = false,
    /** For the serial models of realme Link (`headset/wm`: Buds Q, Qs, Q2, Q2 Neo, GoPods D, Wireless Pro) the family of items, "q", "qs", "q2" or "pro" ([RealmeWmTalk]); empty otherwise. */
    val wm: String = "",
    /** True when the hearing test begins with the ear scan (`earScan` in HeyMelody's catalog; every model with realme Link's Golden Sound). */
    val earScan: Boolean = false,
    /** How the hearing test asks: empty for HeyMelody's slider, "realme" for realme Link's finer slider, "ask" for its heard or not heard Hear ID. */
    val hearing: String = "",
) {
    /** True for the models that only their whole Bluetooth name picks: their names are short and begin the names of others ("realme Buds Q", "realme Buds Q2s"). */
    val exactName: Boolean get() = airoha || wm.isNotEmpty()
}

public object OneplusModels {
    public val ALL: List<OneplusModel> get() = ONEPLUS_MODELS

    /** The model for a product id the earbuds reported (case does not matter), preferring a listed model over a hidden one. */
    public fun byId(id: String): OneplusModel? = ALL.filter { it.id.equals(id, ignoreCase = true) }.let { l -> l.firstOrNull { !it.hidden } ?: l.firstOrNull() }

    /** The model whose catalog name is the whole Bluetooth [name] or the name with the owner's part around it, longest name first. */
    public fun fromName(name: String?): OneplusModel? {
        val n = normal(name ?: return null)
        // The Airoha models' names are short ("realme Buds Air"): only the whole name counts, or "realme Buds Air 7" would be taken for it.
        val matches = ALL.flatMap { m -> m.names.map { it to m } }.sortedByDescending { it.first.length }
        matches.firstOrNull { it.second.exactName && n == normal(it.first) }?.let { return it.second }
        val matches2 = matches.filter { !it.second.exactName }
        return matches.firstOrNull { name.equals(it.first, ignoreCase = true) }?.second
            ?: matches.firstOrNull { n == normal(it.first) }?.second
            ?: matches2.firstOrNull { n.contains(normal(it.first)) }?.second
    }

    /** The screens' [Model] for [name], or null when no catalog model has it. */
    public fun model(name: String): io.github.omegadestroyer.pairfree.protocol.Model? = fromName(name)?.let {
        io.github.omegadestroyer.pairfree.protocol.Model(it.name, listOf(it.name), when (it.brand) { "OPPO", "realme", "DIZO" -> it.brand; else -> "OnePlus" }, fitKeepsAnc = true, form = if (it.wm == "pro") io.github.omegadestroyer.pairfree.protocol.Form.HEADPHONES else io.github.omegadestroyer.pairfree.protocol.Form.EARBUDS)
    }

    private fun normal(s: String) = s.lowercase().replace(Regex("""[^a-z0-9+]+"""), " ").trim()
}
