package io.github.omegadestroyer.pairfree.protocol.honor

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model

/** A property of the earbuds' own tables (`01 3A` read, `01 39` write): the service's and the property's index in the product's profile. */
public data class HonorProperty(val service: Int, val property: Int)

/** A gesture kept in a property: the row [key], where it is, and the words of the values the maker's app offers. */
public class HonorGesture internal constructor(public val key: String, public val at: HonorProperty, public val options: Map<Int, String>)

/** One HONOR product, as HONOR AI Space describes it (data/honor/devices.json, tools/import_honor_app.py). */
public class HonorProduct internal constructor(
    public val id: String,
    public val name: String,
    aliases: List<String>,
    public val form: Form,
    internal val features: Set<String>,
    public val noiseModes: List<Int> = emptyList(),
    /** The words of the noise cancelling strengths, by the level byte. */
    internal val levels: Map<Int, String> = emptyMap(),
    internal val awareness: HonorGesture? = null,
    /** The sounds by number: the name the maker's app shows. */
    internal val eq: Map<Int, String> = emptyMap(),
    internal val switches: Map<String, HonorProperty> = emptyMap(),
    /** While the key's switch is on, the listed switches cannot be turned on (the app greys them out). */
    internal val mutex: Map<String, List<String>> = emptyMap(),
    internal val gestures: List<HonorGesture> = emptyList(),
) {
    public val names: List<String> = listOf(name) + aliases
    public val model: Model = Model(id, names, "Honor MBB", fitKeepsAnc = true, form = form, reportOnly = has("report_only"))
    public val mayHaveEq: Boolean get() = eq.isNotEmpty()
    internal fun has(feature: String): Boolean = feature in features
}

public object HonorModels {
    public val all: List<HonorProduct> get() = HONOR_PRODUCTS

    public fun of(id: String?): HonorProduct? = all.firstOrNull { it.id == id }

    /** Every sound name the products offer, for the language file (tools/gen_vendor_strings.py). */
    public val eqNames: List<String> get() = all.flatMap { it.eq.values }.distinct()

    /** The kinds of thing HONOR's earbud and headphone names hold; its phones, watches and speakers do not. */
    private val KINDS = listOf("Earbuds", "Buds", "Headphones", "FlyPods", "FlyClip", "FlyOpen", "EarClip", "CuBuds", "Glasses")

    public fun fromName(name: String): HonorProduct? {
        val trimmed = name.trim()
        val unbranded = if (trimmed.startsWith("HONOR ", ignoreCase = true)) trimmed.drop(6) else trimmed
        return all.firstOrNull { product ->
            product.names.any { it.equals(trimmed, ignoreCase = true) || it.equals(unbranded, ignoreCase = true) || it.equals("HONOR $trimmed", ignoreCase = true) }
        }
    }

    /** A newer HONOR earbud or headphone than the table holds, as a product that is only read; null for any other name. */
    public fun unknown(name: String): HonorProduct? {
        val words = name.trim().split(' ', '-', '_')
        if (words.none { it.equals("HONOR", ignoreCase = true) } || words.none { word -> KINDS.any { it.equals(word, ignoreCase = true) } }) return null
        return HonorProduct(UNKNOWN, name.trim(), emptyList(), Form.EARBUDS, setOf("report_only"))
    }

    private const val UNKNOWN = "unknown"
}
