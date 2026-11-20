package io.github.omegadestroyer.pairfree.protocol.fairbuds

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model

public enum class FairbudsModel(public val bluetoothName: String, public val family: String, public val form: Form) {
    ORIGINAL("Fairbuds", "BES", Form.EARBUDS),
    SECOND("Fairbuds 2", "AIROHA", Form.EARBUDS),
    XL("Fairbuds XL", "GAIA2", Form.HEADPHONES);

    public fun model(firmware: String?): Model {
        val build = firmware?.toIntOrNull()
        val code = when (this) {
            ORIGINAL -> when {
                firmware == null -> "FAIRBUDS_UNRESOLVED"
                originalRevision11(firmware) -> "FAIRBUDS_V1_1"
                else -> "FAIRBUDS"
            }
            SECOND -> "FAIRBUDS_V2"
            XL -> when {
                build == null -> "FAIRBUDS_XL"
                build <= FairbudsXlTalk.XL1_MAX_BUILD -> "FAIRBUDS_XL_V1"
                else -> "FAIRBUDS_XL_V2"
            }
        }
        return Model(code, listOf(bluetoothName), family, form = form)
    }

    private fun originalRevision11(firmware: String): Boolean {
        val parts = firmware.split('.')
        val major = parts.firstOrNull()?.toIntOrNull() ?: return false
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: return false
        return major > 6 || (major == 6 && minor > 5)
    }

    public companion object {
        public fun fromName(name: String): FairbudsModel? =
            entries.firstOrNull { it.bluetoothName.equals(name.trim(), ignoreCase = true) }
    }
}
