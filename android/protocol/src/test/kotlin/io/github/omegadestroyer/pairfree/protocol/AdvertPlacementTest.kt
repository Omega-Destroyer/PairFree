package io.github.omegadestroyer.pairfree.protocol

import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunAdvertRule
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAdvert
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAdvertRule
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModel
import io.github.omegadestroyer.pairfree.protocol.jbl.JblModels
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyAdvertRule
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyModels
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyWire
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Placing renamed earbuds by their adverts (issue #393, docs/DESIGN.md, Finding the earbuds). The adverts here are SYNTHETIC: built from the
 * layouts the vendors' apps read (QCY 4.0.7 `Devicebind.refreshInfoFromAVData`, JBL's BroadcastParse as docs/jbl/PROTOCOL.md section 3 and
 * the existing test vector `data/qcy/test_vectors.json` "advert"), with made-up addresses; no recording of the T13 ANC 2's own advert exists yet.
 */
class AdvertPlacementTest {
    private val address = "AA:BB:CC:DD:EE:FF"

    /** A QCY advert of [vendorId] whose first earbud has [classic] and the other none, in the app's byte order. */
    private fun qcyAdvert(vendorId: Int, classic: String, battery: Boolean = true): ByteArray {
        val a = ByteArray(24)
        a[0] = (vendorId shr 8).toByte()
        a[1] = vendorId.toByte()
        if (battery) {
            a[5] = 60
            a[6] = 96
            a[7] = 43
        }
        val b = classic.split(':').map { it.toInt(16).toByte() }
        // Bytes 12, 11, 13, 16, 15, 14 hold the six address bytes in order.
        listOf(12, 11, 13, 16, 15, 14).forEachIndexed { i, at -> a[at] = b[i] }
        return a
    }

    @Test
    fun qcyAdvertPlacesTheRenamedT13Anc2() {
        // The T13 ANC 2 of issue #393 (vendor id 4776 as hex in its device report, saved in data/qcy/reports/T13ANC2_4776_0.1.0.2.txt), renamed "French Quack": its name says nothing, its advert says which model.
        val model = QcyModels.of(0x4776)
        assertNotNull(model)
        val placer = AdvertPlacer(listOf(QcyAdvertRule), listOf(address))
        placer.add(QcyWire.COMPANY, qcyAdvert(0x4776, address), "sender-1")
        val placement = placer.result().getValue(address)
        assertEquals(Maker.QCY, placement.maker)
        // The name the brand's code takes the model from.
        assertTrue(QcyModels.fromName(placement.name).any { it.vendorId == 0x4776 })
    }

    @Test
    fun anAdvertOfAnotherPairDoesNotPlace() {
        val placer = AdvertPlacer(listOf(QcyAdvertRule), listOf(address))
        placer.add(QcyWire.COMPANY, qcyAdvert(0x4776, "11:22:33:44:55:66"), "stranger")
        assertTrue(placer.result().isEmpty())
        val s = placer.summary()
        assertEquals(1, s.adverts)
        assertEquals(0, s.unknownModel)
        assertTrue(s.text().contains("1 adverts"))
    }

    @Test
    fun anAddressWithAnUnknownVendorIdIsCountedButNotPlaced() {
        val placer = AdvertPlacer(listOf(QcyAdvertRule), listOf(address))
        placer.add(QcyWire.COMPANY, qcyAdvert(0xFFFE, address), "sender-1")
        assertTrue(placer.result().isEmpty())
        assertEquals(1, placer.summary().unknownModel)
        // Only the first four bytes of the advert go in the summary.
        assertEquals(setOf("fffe0000"), placer.summary().unknownHeads)
        assertFalse(placer.summary().text().contains(address))
    }

    @Test
    fun theOtherEarbudsAddressPlacesToo() {
        // QCY's advert carries both earbuds' addresses; the pair the phone bonded with may be either.
        val a = qcyAdvert(0x4776, "11:22:33:44:55:66")
        listOf(19, 18, 20, 23, 22, 21).forEachIndexed { i, at -> a[at] = address.split(':')[i].toInt(16).toByte() }
        val placer = AdvertPlacer(listOf(QcyAdvertRule), listOf(address.lowercase()))
        placer.add(QcyWire.COMPANY, a, "s")
        assertEquals(1, placer.result().size)
    }

    @Test
    fun adNotUnderACompanyOfARuleIsIgnored() {
        val placer = AdvertPlacer(listOf(QcyAdvertRule), listOf(address))
        placer.add(0x004C, qcyAdvert(0x4776, address), "apple")
        assertTrue(placer.result().isEmpty())
        assertEquals(0, placer.summary().adverts)
        assertTrue(placer.summary().text().contains("no advert"))
    }

    @Test
    fun aWholeRecordIsCountedOnlyWhenItHoldsAPairedAddress() {
        val placer = AdvertPlacer(listOf(EarfunAdvertRule), listOf(address))
        placer.addRaw(ByteArray(31) { 1 }, "a stranger's speaker")
        assertEquals(0, placer.summary().adverts)
        placer.addRaw(ByteArray(2) + address.split(':').map { it.toInt(16).toByte() }.toByteArray() + ByteArray(3), "ours")
        assertEquals(1, placer.summary().adverts)
        assertEquals(mapOf(Maker.EARFUN to 1), placer.summary().perMaker)
    }

    @Test
    fun twoModelsForOneAddressPlaceNothing() {
        val other = QcyModels.ALL.first { it.vendorId != 0x4776 && QcyModels.fromName(it.name).size == 1 }
        val placer = AdvertPlacer(listOf(QcyAdvertRule), listOf(address))
        placer.add(QcyWire.COMPANY, qcyAdvert(0x4776, address), "a")
        placer.add(QcyWire.COMPANY, qcyAdvert(other.vendorId, address), "b")
        assertTrue(placer.result().isEmpty())
    }

    @Test
    fun everyQcyModelPlacesToAName() {
        // A model whose name the matcher cannot take back would be placed and then lost; every one the advert can name must round-trip.
        for (m in QcyModels.ALL) {
            val name = QcyAdvertRule.modelName(qcyAdvert(m.vendorId, address), address)
            assertNotNull(name, "vendor id ${m.vendorId} (${m.name})")
            assertTrue(QcyModels.fromName(name!!).any { it.vendorId == m.vendorId }, m.name)
        }
    }

    /** A classic JBL advert: product id, colour, two phone CRCs, then the address CRC (docs/jbl/PROTOCOL.md section 3). */
    private fun jblAdvert(model: JblModel, crc: Int): ByteArray {
        val pid = model.pids.first()
        return byteArrayOf(pid.toByte(), (pid shr 8).toByte(), 1, 0, 0, 0, 0, crc.toByte(), (crc shr 8).toByte())
    }

    @Test
    fun jblAdvertWithTheAddressCrcPlaces() {
        val model = JblModels.ALL.first { it.family != JblModel.Family.P4 && JblModels.fromName(it.name)?.name == it.name && JblModels.sameName(it).size == 1 }
        val crc = JblAdvert.crc16(JblAdvert.macBytes(address)!!)
        val placer = AdvertPlacer(listOf(JblAdvertRule), listOf(address))
        placer.add(JblAdvert.COMPANY, jblAdvert(model, crc), "s")
        val p = placer.result().getValue(address)
        assertEquals(Maker.JBL, p.maker)
        assertEquals(model.name, JblModels.fromName(p.name)?.name)
        // A phone's name CRC is not the earbuds' address: the same advert with another CRC places nothing.
        val wrong = AdvertPlacer(listOf(JblAdvertRule), listOf(address))
        wrong.add(JblAdvert.COMPANY, jblAdvert(model, crc xor 1), "s")
        assertTrue(wrong.result().isEmpty())
        assertNull(JblAdvertRule.modelName(ByteArray(4), address))
    }
}
