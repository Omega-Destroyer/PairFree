package io.github.omegadestroyer.pairfree.bluetooth

import io.github.omegadestroyer.pairfree.eq.TextStore

/**
 * The LE address a scan found, kept in the app's settings so a reconnect can skip the scan. Android's
 * public address type tells public from random, not a random static address from a resolvable private one:
 * a public address lives for [PUBLIC_MS], a random one for [RANDOM_MS]. The value stays local; the address
 * is never put in a connection report or a log.
 */
internal class LeAddressCache(private val store: TextStore) {
    internal enum class AddressType { PUBLIC, RANDOM, ANONYMOUS, UNKNOWN }

    internal class Entry(val address: String, val type: AddressType)

    fun get(brand: Brand, classic: String, model: String?, now: Long = System.currentTimeMillis()): Entry? {
        val key = key(brand, classic)
        val text = store.get(key) ?: return null
        val parts = text.split('|', limit = 4)
        if (parts.size != 4) return forget(key)
        val address = parts[0]
        val type = runCatching { AddressType.valueOf(parts[1]) }.getOrNull()
        val at = parts[2].toLongOrNull()
        if (address.isBlank() || type == null || at == null || at < 0 || parts[3] != model.orEmpty() || type == AddressType.ANONYMOUS ||
            at > now + CLOCK_SLACK_MS || now - at > ttl(type)
        ) {
            return forget(key)
        }
        return Entry(address, type)
    }

    /** What the cache holds for [model], as a connection-report line; never the address itself. */
    fun describe(brand: Brand, classic: String, model: String?, now: Long = System.currentTimeMillis()): String {
        val key = key(brand, classic)
        val text = store.get(key) ?: return "LE memory: none"
        val parts = text.split('|', limit = 4)
        if (parts.size != 4) {
            store.remove(key)
            return "LE memory: unreadable"
        }
        val type = runCatching { AddressType.valueOf(parts[1]) }.getOrNull()
        val at = parts[2].toLongOrNull()
        if (parts[0].isBlank() || type == null || at == null || at < 0 || parts[3] != model.orEmpty()) {
            store.remove(key)
            return "LE memory: invalid"
        }
        if (type == AddressType.ANONYMOUS) {
            store.remove(key)
            return "LE memory: anonymous, not kept"
        }
        val age = now - at
        if (age < 0 || age > ttl(type)) {
            store.remove(key)
            return "LE memory: expired (${type.name.lowercase()}, ${(age / 60_000).coerceAtLeast(0)} min old)"
        }
        return "LE memory: ${type.name.lowercase()}, ${age / 60_000} min old"
    }

    fun put(brand: Brand, classic: String, model: String?, address: String, type: AddressType, now: Long = System.currentTimeMillis()) {
        val key = key(brand, classic)
        if (address.isBlank() || type == AddressType.ANONYMOUS) {
            store.remove(key)
            return
        }
        store.put(key, listOf(address, type.name, now.toString(), model.orEmpty()).joinToString("|"))
    }

    fun remove(brand: Brand, classic: String) = store.remove(key(brand, classic))

    private fun forget(key: String): Entry? {
        store.remove(key)
        return null
    }

    private fun key(brand: Brand, classic: String) = "le_${brand.name.lowercase()}_${classic.uppercase()}"

    private fun ttl(type: AddressType): Long = when (type) {
        AddressType.PUBLIC -> PUBLIC_MS
        AddressType.RANDOM, AddressType.UNKNOWN -> RANDOM_MS
        AddressType.ANONYMOUS -> 0
    }

    internal companion object {
        /** A random address may be a resolvable private one, which the earbuds rotate (often every 15 minutes). */
        const val RANDOM_MS = 10 * 60 * 1000L
        const val PUBLIC_MS = 30L * 24 * 60 * 60 * 1000
        private const val CLOCK_SLACK_MS = 60_000L
    }
}
