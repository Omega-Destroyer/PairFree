package io.github.omegadestroyer.pairfree.protocol.xiaomi

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun String.bytes() = replace(" ", "").let { s -> ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

/** Config 52's messages as `DeviceConfigBigDataTransfer` builds and reads them (the layouts are from the app's code; none is a capture). */
class XiaomiBigDataTest {
    @Test
    fun theControlMessagesAreTheAppsOwn() {
        assertEquals("000704010100 00002a".replace(" ", ""), XiaomiBigData.startRequest(XiaomiBigData.SCENE_PERSONAL_SPATIAL_AUDIO, XiaomiBigData.SOURCE_LEFT, 42).hex())
        assertEquals("000304 02 03".replace(" ", ""), XiaomiBigData.finish(4, 2).hex())
        assertEquals("0004 05 01 04 02".replace(" ", ""), XiaomiBigData.stop(5, 1, 2).hex())
        assertEquals("0005 04 02 05 03 00".replace(" ", ""), XiaomiBigData.requestStop(4, 2, 3).hex())
    }

    @Test
    fun aDataMessageCarriesItsSizeAndCrcAndReadsBack() {
        val data = "123456789".encodeToByteArray()
        assertEquals(0xCBF43926L, XiaomiBigData.crc32(data))
        val sent = XiaomiBigData.data(5, 1, 7, data)
        // length 9 + 11, scene 5, source 1, sub 2, flags 1 (CRC), sequence 7, size 9, the data, the CRC.
        assertEquals("0014 05 01 02 01 07 0009".replace(" ", "") + data.hex() + "cbf43926", sent.hex())
        val read = XiaomiBigData.parse(sent)!!
        assertEquals(XiaomiBigData.SUBCMD_TRANSPORT, read.subcommand)
        assertEquals(7, read.sequence)
        assertArrayEquals(data, read.data)
        assertTrue(read.crcOk)
        // A flipped data byte is told by the CRC.
        val damaged = sent.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertFalse(XiaomiBigData.parse(damaged)!!.crcOk)
        // The call status flags of `sendData`: uplink with a CRC is 3, downlink with a CRC 5.
        assertEquals(0x03, XiaomiBigData.FLAG_CRC or XiaomiBigData.FLAG_UPLINK)
        assertEquals(0x05, XiaomiBigData.FLAG_CRC or XiaomiBigData.FLAG_DOWNLINK)
    }

    @Test
    fun theEarbudsMessagesAreRead() {
        val start = XiaomiBigData.parse("0007 04 02 01 000000ff".replace(" ", "").bytes())!!
        assertEquals(255L, start.recordId)
        assertEquals(2, start.source)
        val stop = XiaomiBigData.parse("0004 04 01 04 09".replace(" ", "").bytes())!!
        assertEquals(9, stop.reason)
        assertEquals(XiaomiBigData.SUBCMD_TRANSPORT_COMPLETE, XiaomiBigData.parse("0003 04 01 03".replace(" ", "").bytes())!!.subcommand)
        // A message cut short, and a sub-command nobody knows, read as nothing.
        assertNull(XiaomiBigData.parse("0014 05 01 02 01 07 0009 1234".replace(" ", "").bytes()))
        assertNull(XiaomiBigData.parse("0003 04 01 09".replace(" ", "").bytes()))
        assertNull(XiaomiBigData.parse(ByteArray(3)))
    }
}
