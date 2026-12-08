package io.github.omegadestroyer.pairfree.bluetooth

/** One bonded device PairFree recognised, and whether Android knows it by its LE side alone. */
data class Bond(val paired: Paired, val leOnly: Boolean)

/**
 * Earbuds with LE Audio on are bonded twice on some phones (a Samsung S24 Ultra, issue #128): a classic bond and an LE bond under the same name. PairFree
 * opens the classic one (for Sony's LE Audio route too, over GATT on its address), and the LE twin fails to open in Classic Audio mode, so the twin is
 * left out of the list. An LE bond with no classic bond of the same name and brand stays: it is the only way to the earbuds.
 */
fun List<Bond>.withoutLeTwins(): List<Paired> =
    filter { b -> !b.leOnly || none { other -> !other.leOnly && other.paired.brand == b.paired.brand && other.paired.name.equals(b.paired.name, ignoreCase = true) } }
        .map { it.paired }
