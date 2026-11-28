package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LinuxBluetoothTest {
    @Test
    fun pairedAudioDeviceUsesSharedBrandIdentification() {
        val paired = BluezDeviceRecord(
            address = "AA:BB:CC:DD:EE:FF",
            name = "WH-1000XM4",
            paired = true,
            icon = "audio-headphones",
            uuids = emptyList(),
        ).toPaired()

        assertEquals(Brand.SONY, paired?.brand)
        assertEquals("AA:BB:CC:DD:EE:FF", paired?.address)
    }

    @Test
    fun audioServiceUuidIdentifiesDevicesWithoutAnAudioIcon() {
        val paired = BluezDeviceRecord(
            address = "AA:BB:CC:DD:EE:FF",
            name = "WH-1000XM4",
            paired = true,
            icon = null,
            uuids = listOf("0000110b-0000-1000-8000-00805f9b34fb"),
        ).toPaired()

        assertEquals(Brand.SONY, paired?.brand)
    }

    @Test
    fun unpairedOrNonAudioDevicesAreIgnored() {
        val record = BluezDeviceRecord(
            address = "AA:BB:CC:DD:EE:FF",
            name = "WH-1000XM4",
            paired = false,
            icon = "audio-headphones",
            uuids = emptyList(),
        )
        val nonAudio = record.copy(paired = true, icon = "input-keyboard")

        assertNull(record.toPaired())
        assertNull(nonAudio.toPaired())
    }
}
