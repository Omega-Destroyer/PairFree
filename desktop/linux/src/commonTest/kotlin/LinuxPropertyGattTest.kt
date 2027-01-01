package io.github.omegadestroyer.pairfree.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinuxPropertyGattTest {
    @Test
    fun characteristicFlagsSayWhatCanBeReadWrittenAndWatched() {
        val all = BluezCharacteristic("/dev/a", "uuid-a", 23, setOf("read", "write", "notify"))
        assertTrue(all.readable)
        assertTrue(all.writable)
        assertTrue(all.notifying)

        val writeOnly = BluezCharacteristic("/dev/b", "uuid-b", 23, setOf("write-without-response"))
        assertFalse(writeOnly.readable)
        assertTrue(writeOnly.writable)
        assertFalse(writeOnly.notifying)

        val indicate = BluezCharacteristic("/dev/c", "uuid-c", 23, setOf("read", "indicate"))
        assertTrue(indicate.readable)
        assertFalse(indicate.writable)
        assertTrue(indicate.notifying)

        val none = BluezCharacteristic("/dev/d", "uuid-d", 23)
        assertFalse(none.readable || none.writable || none.notifying)
    }

    @Test
    fun propertyCharacteristicsMatchAliasesCaseInsensitivelyAndSkipMissingOnes() {
        val audio = BluezCharacteristic("/dev/a", "4446cf5f-12f2-4c1e-afe1-b15797535ba8", 23, setOf("read", "write", "notify"))
        val battery = BluezCharacteristic("/dev/b", "2b6dbfdc-e5cd-4e52-868d-6ed971d771ec", 23, setOf("read"))
        val found = GattObjects(emptyList(), listOf(audio, battery))
        val aliases = mapOf(
            1 to "4446CF5F-12F2-4C1E-AFE1-B15797535BA8",
            2 to "2b6dbfdc-e5cd-4e52-868d-6ed971d771ec",
            9 to "99999999-9999-9999-9999-999999999999",
        )

        val selected = propertyCharacteristics(found, aliases)

        assertEquals(mapOf(1 to audio, 2 to battery), selected)
    }
}
