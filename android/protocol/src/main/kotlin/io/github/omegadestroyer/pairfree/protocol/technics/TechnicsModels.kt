package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model

/**
 * One product of Audio Connect 5.0.1 (data/technics/devices.json). The `has...` values are the app's own per-model tests (`Constants`), by product name; what
 * depends on the earbuds' answer (the capability bytes of command 0) is decided in the session. A name with no table row is [TechnicsModels.UNKNOWN], which
 * gets only what every model has.
 */
public data class TechnicsProduct internal constructor(
    val name: String, val generation: Int, val form: Form, val ids: Set<Int>, val anc: Boolean, val legacy: Boolean,
    val aliases: List<String>,
) {
    public val model: Model get() =
        Model(name.lowercase(), listOf(name, "Technics $name") + aliases, "RACE $generation", fitKeepsAnc = true, form = form)
    internal val earbuds: Boolean get() = form == Form.EARBUDS
    internal val known: Boolean get() = ids.isNotEmpty()

    private fun any(vararg names: String): Boolean = name in names

    /** `getWithANCType`: the AZ40M2 has noise cancelling without a level, the AZ40 none at all. */
    internal val ancLevel: Boolean get() = known && anc && !any("EAH-AZ40M2")
    internal val ambientLevel: Boolean get() = known && !any("EAH-AZ40", "EAH-AZ40M2")

    /** The raw codes of the optimization screen (32 is 0 dB, two codes a dB), or null where the app has no such screen; [customised] is capability bit 2. */
    internal fun ancAdjust(customised: Boolean): IntRange? = when (name) {
        "EAH-A800", "EAH-AZ60" -> 20..36
        "EAH-AZ80", "EAH-AZ100" -> 24..40
        "EAH-AZ60M2" -> if (customised) 24..40 else 20..36
        "EAH-A1000" -> 26..34
        else -> null
    }

    internal val hasLed: Boolean get() = any("EAH-AZ70W", "EAH-A800", "EAH-AZ60", "EAH-AZ40")
    internal val hasFind: Boolean get() = known && earbuds
    internal val hasNoiseReduction: Boolean get() = any("EAH-A800", "EAH-AZ60", "EAH-AZ40", "EAH-AZ80", "EAH-AZ60M2", "EAH-AZ40M2", "EAH-AZ100")
    internal val hasJustMyVoice: Boolean get() = any("EAH-A800", "EAH-AZ60", "EAH-AZ40", "EAH-AZ80", "EAH-AZ60M2", "EAH-AZ100")
    internal val hasVoiceFocus: Boolean get() = any("EAH-AZ100")
    internal val hasWakeWord: Boolean get() = any("EAH-A800", "EAH-AZ60", "EAH-AZ80", "EAH-AZ60M2")
    /** The A800 has a wearing switch; the other wearing models always detect (the A1000 has no touch sensor either). */
    internal val wearType: Wear get() = when (name) {
        "EAH-A800" -> Wear.SWITCH
        "EAH-AZ80", "EAH-AZ60M2", "EAH-AZ100" -> Wear.ALWAYS
        "EAH-A1000" -> Wear.ALWAYS_NO_TOUCH
        else -> Wear.NONE
    }
    internal val multipointCount: Int get() = when {
        any("EAH-A800", "EAH-AZ60", "EAH-AZ40") -> 2
        any("EAH-AZ80", "EAH-AZ60M2", "EAH-AZ40M2", "EAH-AZ100", "EAH-A1000") -> 3
        else -> 1
    }
    internal val hasLdac: Boolean get() = known && !any("EAH-AZ70W", "EAH-AZ40")
    /** The A1000 has an LDAC switch of its own in place of the connection mode screen. */
    internal val ldacMenu: Boolean get() = any("EAH-A1000")
    internal val hasSpatial: Boolean get() = any("EAH-AZ100", "EAH-A1000")
    internal val hasAdaptive: Boolean get() = any("EAH-AZ100", "EAH-A1000")
    internal val hasColour: Boolean get() = known && generation >= 4
    internal val hasCaseBattery: Boolean get() = known && earbuds && generation >= 2
    internal val hasCaseVersion: Boolean get() = known && earbuds && generation >= 4
    internal val hasPrompts: Boolean get() = known && generation >= 3
    internal val hasRingtone: Boolean get() = hasPrompts && !any("EAH-A1000")
    internal val hasRegistered: Boolean get() = any("EAH-A1000")
    internal val hasBalance: Boolean get() = any("EAH-A1000")
    internal val hasTouchCustomise: Boolean get() = known && !any("EAH-A1000")
    internal val hasCallGuides: Boolean get() = any("EAH-AZ100")
    internal val hasCodecGuides: Boolean get() = any("EAH-AZ100", "EAH-A1000")
    internal val hasAlexa: Boolean get() = known && generation in 1..3
    /** The language can be set only on the first generation; later ones download a voice package from Panasonic, which is a firmware transfer. */
    internal val writesLanguage: Boolean get() = known && generation == 1

    internal val presets: Map<Int, String>
        get() = when {
            !known -> emptyMap()
            legacy -> BASIC + mapOf(3 to "Custom")
            generation == 2 -> BASIC + EXTRA + mapOf(3 to "Custom")
            generation == 3 -> directPresets + mapOf(3 to "Custom")
            else -> directPresets + mapOf(3 to "Custom", 10 to "Custom 2", 11 to "Custom 3")
        }

    private val directPresets get() = BASIC + EXTRA + mapOf(0 to "Direct", 9 to "SUPER BASS+")

    internal enum class Wear { NONE, SWITCH, ALWAYS, ALWAYS_NO_TOUCH }

    private companion object {
        val BASIC = mapOf(0 to "Off", 1 to "BASS+", 2 to "VOCAL")
        val EXTRA = mapOf(4 to "TREBLE+", 5 to "DYNAMIC")
    }
}

public object TechnicsModels {
    public const val SPP: String = "00000000-0000-0000-0099-aabbccddeeff"
    public val all: List<TechnicsProduct> get() = TECHNICS_CATALOG
    public val presetNames: Set<String> get() = all.flatMap { it.presets.values }.toSet()

    /** A product PairFree has no row for: noise control, ambient style, timer, assistant, codec and what the capability bytes add. */
    internal val UNKNOWN: TechnicsProduct = TechnicsProduct("Technics", 2, Form.EARBUDS, emptySet(), anc = true, legacy = false, aliases = emptyList())

    public fun byId(id: Int): TechnicsProduct? = all.firstOrNull { id in it.ids }
    public fun fromName(name: String): TechnicsProduct? {
        val model = name.trim().uppercase().removePrefix("LE-").removePrefix("TECHNICS ").removePrefix("LE-").removePrefix("EAH-")
        return all.firstOrNull { product ->
            (listOf(product.name) + product.aliases).any { it.removePrefix("EAH-") == model }
        }
    }

    /** True for a name with the maker's headphone code "EAH-", which every catalogue name of Audio Connect 5.0.1 has: a later product is likely to have it too. */
    public fun looksLikeHeadphone(name: String): Boolean = name.trim().uppercase().let { it.startsWith("EAH-") || it.startsWith("LE-EAH-") || it.contains(" EAH-") }
}
