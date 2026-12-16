package io.github.omegadestroyer.pairfree.bluetooth

/** One bonded device PairFree recognised, and whether it is the LE side of earbuds that are also bonded classically (see [isLeSide]). */
data class Bond(val paired: Paired, val leOnly: Boolean)

/**
 * Whether a bond is the LE side of earbuds, by what Android knows of it. Android's device type is not enough: a phone that calls both bonds of a
 * pair of LE Audio earbuds "classic and LE" kept both in the list (issue #128, a WF-1000XM5 listed twice on 0.24.1). A bond is an LE side when
 * Android types it LE, or when its services are LE Audio's (volume control, coordinated set, audio stream and broadcast, published capabilities) and
 * none of the classic audio profiles (A2DP, AVRCP, hands-free, headset), which the classic bond of the same earbuds always has.
 */
fun isLeSide(deviceTypeLe: Boolean, uuids: List<String>): Boolean {
    if (deviceTypeLe) return true
    val shorts = uuids.mapNotNull { shortUuid(it) }
    return shorts.any { it in LE_AUDIO_SERVICES } && shorts.none { it in CLASSIC_AUDIO_SERVICES }
}

/** The 16-bit form of a UUID on the Bluetooth base, or null for any other. */
private fun shortUuid(uuid: String): Int? {
    val u = uuid.lowercase()
    if (!u.startsWith("0000") || !u.endsWith("-0000-1000-8000-00805f9b34fb") || u.length != 36) return null
    return u.substring(4, 8).toIntOrNull(16)
}

private val LE_AUDIO_SERVICES = setOf(0x1844, 0x1846, 0x184E, 0x184F, 0x1850, 0x1853, 0x1854)
private val CLASSIC_AUDIO_SERVICES = setOf(0x1108, 0x110A, 0x110B, 0x110C, 0x110D, 0x110E, 0x111E, 0x111F, 0x1203)

/**
 * Earbuds with LE Audio on are bonded twice on some phones (a Samsung S24 Ultra, issue #128): a classic bond and an LE bond under the same name. PairFree
 * opens the classic one (for Sony's LE Audio route too, over GATT on its address), and the LE twin fails to open in Classic Audio mode, so the twin is
 * left out of the list. An LE bond with no classic bond of the same name and brand stays: it is the only way to the earbuds.
 */
fun List<Bond>.withoutLeTwins(): List<Paired> =
    filter { b -> !b.leOnly || none { other -> !other.leOnly && other.paired.brand == b.paired.brand && other.paired.name.equals(b.paired.name, ignoreCase = true) } }
        .map { it.paired }
