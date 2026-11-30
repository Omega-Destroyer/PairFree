package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model

/** Dell Audio 1.2.0 product enum and product IDs from its LE discovery. */
public enum class DellProduct {
    WL3024, WL5024, WL7024, EB525, SL525, WL327, WL527, WL727, WL127;

    private val entry: DellEntry get() = DELL_CATALOG.getValue(name)
    public val productId: String get() = entry.id
    public val form: Form get() = entry.form
    public val hasNoise: Boolean get() = entry.noise

    internal val hasFindSound: Boolean get() = this == EB525 || this == WL327 || this == WL527
    internal val hasAdaptiveAnc: Boolean get() = this == WL527 || this == WL727
    internal val hasCustomAnc: Boolean get() = this == EB525 || hasAdaptiveAnc

    private val deviceType: String get() = when (form) {
        Form.EARBUDS -> "Earbuds"
        Form.SPEAKER -> "Speakerphone"
        Form.HEADPHONES -> "Headset"
    }

    public val bluetoothName: String get() = "Dell $deviceType $name"

    public val model: Model get() = Model(
        productId, listOf(bluetoothName, "Dell $name $deviceType", "Dell $name", name), "AIROHA_RACE", form = form,
    )

    public companion object {
        public fun fromName(name: String): DellProduct? =
            entries.firstOrNull { product ->
                val paired = name.trim().let { if (it.startsWith("LEA-", ignoreCase = true)) it.drop(4) else it }
                product.model.names.any { it.equals(paired, ignoreCase = true) }
            }

        public fun fromId(id: String?): DellProduct? =
            entries.firstOrNull { it.productId.equals(id, ignoreCase = true) }
    }
}
