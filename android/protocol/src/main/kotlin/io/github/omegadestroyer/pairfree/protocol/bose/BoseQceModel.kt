package io.github.omegadestroyer.pairfree.protocol.bose

/**
 * The three Bose models Bose QC Earbuds 3.0.4 configures (its SDK's `device/config/Bose.java`), with what differs between them.
 * All three use the same three serial services. [names] are what the device may report over RPC, [code] is PairFree's model
 * name, [spatial] says whether the app gives the model spatial audio, and [earbuds] whether there is a second earbud to relay to.
 */
public enum class BoseQceModel(public val code: String, public val earbuds: Boolean, public val spatial: Boolean, private val names: Set<String>) {
    BRUSSELS("Bose QuietComfort Earbuds (2024)", true, true, setOf("brussels", "bose quietcomfort earbuds", "quietcomfort earbuds")),
    STROMAE("Bose QC Earbuds II", true, true, setOf("stromae", "bose qc 2 earbuds", "bose qc earbuds ii")),
    NC700("Bose NC 700 Headphones", false, false, setOf("nc700", "bose nc700", "bose nc 700 headphones"));

    /** The app's motion sensor calibration and its lasting low latency: the two models with spatial audio. */
    public val calibrates: Boolean get() = spatial
    public val keepsLatency: Boolean get() = spatial
    /** The app's system sound options and Auracast: the QC Earbuds II alone. */
    public val systemSounds: Boolean get() = this == STROMAE
    public val auracast: Boolean get() = this == STROMAE

    public companion object {
        /** The model for the name the device reported, or null for a name none of the three configs has. */
        public fun of(reported: String?): BoseQceModel? {
            val name = reported?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { name in it.names }
        }
    }
}
