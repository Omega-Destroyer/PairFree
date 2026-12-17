package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model

public enum class BeyerRoute { SPP, SDK, SDK_STANDARD, LEGACY, BHP }
internal enum class BeyerEqFormat { BYTE, SHORT, MUSIC }
internal enum class BeyerKeys { NONE, EAR_V1, EAR_V2, MFB }
internal data class BeyerPreset(val id: Int, val name: String, val gains: List<Double> = emptyList())

public class BeyerProduct internal constructor(
    public val id: Int,
    public val name: String,
    public val route: BeyerRoute,
    public val form: Form,
    internal val aliases: List<String>,
    internal val gates: Map<String, Int> = emptyMap(),
    internal val hz: List<Int> = emptyList(),
    internal val step: Double = 1.0,
    internal val range: Int = 6,
    internal val eq: BeyerEqFormat = BeyerEqFormat.BYTE,
    internal val keys: BeyerKeys = BeyerKeys.NONE,
    internal val features: Set<String> = emptySet(),
    internal val presets: List<BeyerPreset> = emptyList(),
    internal val presetsV3: List<BeyerPreset> = emptyList(),
    internal val timers: List<Int> = emptyList(),
    internal val gestureActions: Map<Int, List<Int>> = emptyMap(),
) {
    public val current: Boolean get() = route in setOf(BeyerRoute.SPP, BeyerRoute.SDK, BeyerRoute.SDK_STANDARD)
    public val model: Model get() = Model(
        code = "${route.name.lowercase()}-$id",
        names = listOf(name) + aliases,
        family = route.name,
        form = form,
    )
    public val service: String get() = when (route) {
        BeyerRoute.SPP -> BeyerUuid.MODERN_SPP
        BeyerRoute.SDK -> BeyerUuid.MODERN_GAIA
        BeyerRoute.BHP -> BeyerUuid.LEGACY_GAIA
        BeyerRoute.SDK_STANDARD, BeyerRoute.LEGACY -> BeyerUuid.SPP
    }
}

public object BeyerModels {
    public val all: List<BeyerProduct> get() = BEYER_PRODUCTS
    public val presetNames: Set<String> get() =
        all.flatMap { it.presets + it.presetsV3 }.map { it.name }.toSet() +
            setOf("Original", "Bass boost", "Warm", "Smooth treble", "V-shape", "Speech", "Brilliance")
    public fun byType(id: Int): BeyerProduct? = all.firstOrNull { it.current && it.id == id }
    public fun byVariant(id: Int): BeyerProduct? = all.firstOrNull { it.route == BeyerRoute.BHP && it.id == id }

    public fun fromName(name: String): BeyerProduct? {
        val normalized = name.trim().lowercase().removePrefix("beyerdynamic ").trim()
        return all.firstOrNull { p -> p.name.lowercase() == normalized || p.aliases.any { it.lowercase() == normalized } }
    }

    public fun ownService(uuids: List<String>): String? =
        uuids.firstOrNull { it.equals(BeyerUuid.MODERN_SPP, true) || it.equals(BeyerUuid.MODERN_GAIA, true) }

    public fun ownRoute(uuid: String): BeyerRoute? = when (uuid.lowercase()) {
        BeyerUuid.MODERN_SPP -> BeyerRoute.SPP
        BeyerUuid.MODERN_GAIA -> BeyerRoute.SDK
        else -> null
    }
}
