package io.github.omegadestroyer.pairfree.bluetooth

import io.github.omegadestroyer.pairfree.eq.TextStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LeAddressCacheTest {
    private class MapStore : TextStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private val brand = Brand.JBL
    private val otherBrand = Brand.SENNHEISER
    private val model = "JBL Endurance Peak 4"
    private val otherModel = "JBL Tune Flex 2"
    private val classic = "AA:BB:CC:DD:EE:FF"
    private val le = "11:22:33:44:55:66"

    @Test
    fun aPublicAddressIsKeptForThirtyDays() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.PUBLIC, now = 0)

        assertEquals(le, cache.get(brand, classic, model, now = 29 * DAY)?.address)
        assertNull(cache.get(brand, classic, model, now = 31 * DAY))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun aRandomAddressExpiresAfterTenMinutes() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.RANDOM, now = 0)

        assertEquals(le, cache.get(brand, classic, model, now = 10 * MINUTE)?.address)
        assertNull(cache.get(brand, classic, model, now = 10 * MINUTE + 1))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun anAnonymousAddressIsNotKept() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.ANONYMOUS, now = 0)

        assertTrue(store.map.isEmpty())
        assertNull(cache.get(brand, classic, model, now = 0))
    }

    @Test
    fun anotherModelDropsTheAddress() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.PUBLIC, now = 0)

        assertNull(cache.get(brand, classic, otherModel, now = 0))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun anotherBrandDropsTheAddress() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.PUBLIC, now = 0)

        assertNull(cache.get(otherBrand, classic, model, now = 0))
    }

    @Test
    fun aTextThatIsNotWhatItShouldBeIsDropped() {
        val store = MapStore()
        store.put("le_jbl_$classic", "not an entry")
        val cache = LeAddressCache(store)

        assertNull(cache.get(brand, classic, model, now = 0))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun theKeyIgnoresTheAddressCase() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic.lowercase(), model, le, LeAddressCache.AddressType.PUBLIC, now = 0)

        assertEquals(le, cache.get(brand, classic, model, now = 0)?.address)
    }

    @Test
    fun describeSaysWhenThereIsNoEntry() {
        assertEquals("LE memory: none", LeAddressCache(MapStore()).describe(brand, classic, model, now = 0))
    }

    @Test
    fun describeSaysTheTypeAndAge() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.RANDOM, now = 0)

        assertEquals("LE memory: random, 3 min old", cache.describe(brand, classic, model, now = 3 * MINUTE))
    }

    @Test
    fun describeSaysWhenTheEntryExpired() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.RANDOM, now = 0)

        assertEquals("LE memory: expired (random, 16 min old)", cache.describe(brand, classic, model, now = 16 * MINUTE))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun describeSaysWhenTheModelChanged() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.PUBLIC, now = 0)

        assertEquals("LE memory: invalid", cache.describe(brand, classic, otherModel, now = 0))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun removeDropsTheAddress() {
        val store = MapStore()
        val cache = LeAddressCache(store)
        cache.put(brand, classic, model, le, LeAddressCache.AddressType.PUBLIC, now = 0)
        cache.remove(brand, classic)

        assertNull(cache.get(brand, classic, model, now = 0))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 24 * 60 * MINUTE
    }
}
