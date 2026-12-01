package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model

public data class TechnicsProduct internal constructor(
    val name: String, val generation: Int, val form: Form, val ids: Set<Int>, val anc: Boolean, val legacy: Boolean,
    val aliases: List<String>,
) {
    public val model: Model get() =
        Model(name.lowercase(), listOf(name, "Technics $name") + aliases, "RACE $generation", fitKeepsAnc = true, form = form)
    internal val earbuds: Boolean get() = form == Form.EARBUDS
    internal val presets: Map<Int, String>
        get() = when {
            legacy -> BASIC + mapOf(3 to "Custom")
            generation == 2 -> BASIC + EXTRA + mapOf(3 to "Custom")
            generation == 3 -> directPresets + mapOf(3 to "Custom")
            else -> directPresets + mapOf(3 to "Custom", 10 to "Custom 2", 11 to "Custom 3")
        }

    private val directPresets get() = BASIC + EXTRA + mapOf(0 to "Direct", 9 to "SUPER BASS+")

    private companion object {
        val BASIC = mapOf(0 to "Off", 1 to "BASS+", 2 to "VOCAL")
        val EXTRA = mapOf(4 to "TREBLE+", 5 to "DYNAMIC")
    }
}

public object TechnicsModels {
    public const val SPP: String = "00000000-0000-0000-0099-aabbccddeeff"
    public val all: List<TechnicsProduct> get() = TECHNICS_CATALOG
    public val presetNames: Set<String> get() = all.flatMap { it.presets.values }.toSet()

    public fun byId(id: Int): TechnicsProduct? = all.firstOrNull { id in it.ids }
    public fun fromName(name: String): TechnicsProduct? {
        val model = name.trim().uppercase().removePrefix("LE-").removePrefix("TECHNICS ").removePrefix("LE-").removePrefix("EAH-")
        return all.firstOrNull { product ->
            (listOf(product.name) + product.aliases).any { it.removePrefix("EAH-") == model }
        }
    }
}
