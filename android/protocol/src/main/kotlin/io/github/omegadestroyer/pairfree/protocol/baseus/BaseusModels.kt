package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model

public enum class BaseusTransport { GATT, RFCOMM_DIRECT, RFCOMM_789C }
public data class BaseusGatt(val service: String, val notify: String, val write: String, val discover: Boolean)
internal enum class BaseusEqMode { NONE, FILTER_ROWS, ID_ONLY, TWO_BANKS }
internal data class BaseusPreset(val id: Int, val name: String, val banks: List<String?>)
internal data class BaseusGesture(
    val slot: Int,
    val shared: Boolean,
    val actions: Set<Int>,
    val button: Int? = null,
    val children: Map<Int, List<Int>> = emptyMap(),
)

public class BaseusProduct internal constructor(
    public val name: String,
    aliases: List<String>,
    public val transport: BaseusTransport,
    public val gatt: BaseusGatt?,
    form: Form,
    internal val controls: Set<String>,
    internal val eqMode: BaseusEqMode,
    internal val alternateGrid: Boolean,
    internal val presets: List<BaseusPreset>,
    internal val gestures: List<BaseusGesture>,
    internal val modernEarbudPanel: Boolean,
) {
    public val model: Model = Model(name, listOf(name) + aliases, "Baseus BA", form = form)
    public val hasNoise: Boolean get() = "Noise control" in controls
    public val hasEq: Boolean get() = eqMode != BaseusEqMode.NONE || name == "Baseus Sleep SK1"
    public val sleepSpeaker: Boolean get() = name == "Baseus Sleep SK1"
    public val supported: Boolean get() = name != "Baseus Bowie Test"
}

public object BaseusModels {
    public val all: List<BaseusProduct> get() = BASEUS_PRODUCTS
    private val names by lazy {
        all.flatMap { product -> product.model.names.map { it.lowercase() to product } }
            .groupBy({ it.first }, { it.second })
    }

    /**
     * The product whose name the earbuds give: the app's catalogue name, or the same with the brand in front or taken off (the catalogue says "Bowie EZ10", the earbuds
     * advertise "Baseus Bowie EZ10": issue #228). An exact name is tried first.
     */
    public fun fromName(name: String): BaseusProduct? {
        val n = name.trim().lowercase()
        for (candidate in listOf(n, n.removePrefix("baseus ").trim(), "baseus $n")) {
            val found = names[candidate]?.distinct()?.singleOrNull()
            if (found != null) return found
        }
        return null
    }
}
