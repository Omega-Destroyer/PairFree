package io.github.omegadestroyer.pairfree.linux

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.io.IOException

class LinuxSdpTest {
    @Test
    fun parsesCanonicalAndCompactServiceUuids() {
        val expected = ByteArray(16) { it.toByte() }

        assertContentEquals(expected, serviceUuidBytes("00010203-0405-0607-0809-0a0b0c0d0e0f"))
        assertContentEquals(expected, serviceUuidBytes("000102030405060708090a0b0c0d0e0f"))
    }

    @Test
    fun rejectsMalformedUuidAndBluetoothAddress() {
        assertFailsWith<IOException> { serviceUuidBytes("not-a-service") }
        assertFailsWith<IOException> { normalizeBluetoothAddress("AA:BB:CC:DD:EE") }
    }

    @Test
    fun normalizesBluetoothAddressPairs() {
        assertEquals("AA:BB:CC:DD:EE:FF", normalizeBluetoothAddress("aabbccddeeff"))
    }
}
