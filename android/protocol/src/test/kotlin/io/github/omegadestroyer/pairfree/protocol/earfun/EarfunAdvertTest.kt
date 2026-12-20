package io.github.omegadestroyer.pairfree.protocol.earfun

import io.github.omegadestroyer.pairfree.protocol.AdvertPlacer
import io.github.omegadestroyer.pairfree.protocol.Maker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Placing a renamed EarFun pair (issue #428): the advert records here are SYNTHETIC, built from what EarFun Audio 20.1.61 reads (`BtEngine.scanResult`:
 * the paired address written out in the record, the product id after it, the record's last byte dropped; `DeviceType.matchPid`), with made-up
 * addresses. No recording of an EarFun advert exists yet.
 */
class EarfunAdvertTest {
    private val address = "70:5A:6F:12:34:56"
    private val bytes = address.split(":").map { it.toInt(16).toByte() }.toByteArray()

    private fun record(pid: List<Int>, before: Int = 5, after: Int = 3): ByteArray =
        ByteArray(before) { 0x11 } + bytes + pid.map { it.toByte() }.toByteArray() + ByteArray(after) { 0x22 }

    @Test
    fun theAirPro4IsPlacedByItsProductId() {
        val placer = AdvertPlacer(listOf(EarfunAdvertRule), listOf(address))
        placer.addRaw(record(listOf(69, 53)), "sender")
        val placement = placer.result().getValue(address)
        assertEquals(Maker.EARFUN, placement.maker)
        assertEquals("EarFun Air Pro 4", placement.name)
        assertEquals("EarFun Air Pro 4", EarfunModels.fromName(placement.name)?.name)
    }

    @Test
    fun theProductIdIsComparedAsAPrefix() {
        // The app compares as many bytes as the model's id has; what follows does not matter.
        assertEquals("EarFun Air Pro 4+", EarfunAdvertRule.modelName(record(listOf(69, 57, 9, 9)), address))
        assertEquals("EarFun Air Pro 3", EarfunAdvertRule.modelName(record(listOf(69, 51)), address))
    }

    @Test
    fun anUnknownProductIdOrAnotherPairIsNotPlaced() {
        assertNull(EarfunAdvertRule.modelName(record(listOf(1, 2)), address))
        assertTrue(EarfunAdvertRule.carries(record(listOf(1, 2)), address))
        assertNull(EarfunAdvertRule.modelName(record(listOf(69, 53)), "70:5A:6F:AA:AA:AA"))
        val placer = AdvertPlacer(listOf(EarfunAdvertRule), listOf(address))
        placer.addRaw(record(listOf(69, 53)).also { it[6] = 0 }, "stranger")
        assertTrue(placer.result().isEmpty())
    }

    @Test
    fun aProductIdTwoModelsShareIsNotGuessed() {
        // 65 49 belongs to two of EarFun's models, so the data gives it to neither.
        assertNull(EarfunAdvertRule.modelName(record(listOf(65, 49)), address))
        assertNull(EarfunModels.fromPid(byteArrayOf(65, 49)))
    }
}
