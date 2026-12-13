package io.github.omegadestroyer.pairfree.bluetooth

import io.github.omegadestroyer.pairfree.eq.TextStore
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModels
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JblLeCacheTest {
    private class MapStore : TextStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) { map[key] = value }
        override fun remove(key: String) { map.remove(key) }
    }

    private val model = JblModels.fromName("JBL Endurance Peak 4")!!
    private val other = JblModels.fromName("JBL Tune Flex 2")!!
    private val classic = "AA:BB:CC:DD:EE:FF"
    private val le = "11:22:33:44:55:66"

    @Test
    fun aPublicAddressIsKeptForThirtyDays() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic, le, JblLeCache.AddressType.PUBLIC, now = 0)

        assertEquals(le, cache.get(model, classic, now = 29 * DAY)?.address)
        assertNull(cache.get(model, classic, now = 31 * DAY))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun aRandomAddressExpiresAfterTenMinutes() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic, le, JblLeCache.AddressType.RANDOM, now = 0)

        assertEquals(le, cache.get(model, classic, now = 10 * MINUTE)?.address)
        assertNull(cache.get(model, classic, now = 10 * MINUTE + 1))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun anAnonymousAddressIsNotKept() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic, le, JblLeCache.AddressType.ANONYMOUS, now = 0)

        assertTrue(store.map.isEmpty())
        assertNull(cache.get(model, classic, now = 0))
    }

    @Test
    fun anotherModelDropsTheAddress() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic, le, JblLeCache.AddressType.PUBLIC, now = 0)

        assertNull(cache.get(other, classic, now = 0))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun aTextThatIsNotWhatItShouldBeIsDropped() {
        val store = MapStore()
        store.put("jbl_le_$classic", "not an entry")
        val cache = JblLeCache(store)

        assertNull(cache.get(model, classic, now = 0))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun theKeyIgnoresTheAddressCase() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic.lowercase(), le, JblLeCache.AddressType.PUBLIC, now = 0)

        assertEquals(le, cache.get(model, classic, now = 0)?.address)
    }

    @Test
    fun describeSaysWhenThereIsNoEntry() {
        assertEquals("JBL memory: none", JblLeCache(MapStore()).describe(model, classic, now = 0))
    }

    @Test
    fun describeSaysTheTypeAndAge() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic, le, JblLeCache.AddressType.RANDOM, now = 0)

        assertEquals("JBL memory: random, 3 min old", cache.describe(model, classic, now = 3 * MINUTE))
    }

    @Test
    fun describeSaysWhenTheEntryExpired() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic, le, JblLeCache.AddressType.RANDOM, now = 0)

        assertEquals("JBL memory: expired (random, 16 min old)", cache.describe(model, classic, now = 16 * MINUTE))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun describeSaysWhenTheModelChanged() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic, le, JblLeCache.AddressType.PUBLIC, now = 0)

        assertEquals("JBL memory: invalid", cache.describe(other, classic, now = 0))
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun removeDropsTheAddress() {
        val store = MapStore()
        val cache = JblLeCache(store)
        cache.put(model, classic, le, JblLeCache.AddressType.PUBLIC, now = 0)
        cache.remove(classic)

        assertNull(cache.get(model, classic, now = 0))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 24 * 60 * MINUTE
    }
}
