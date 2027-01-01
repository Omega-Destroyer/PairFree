package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeqBand
import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The high shelf and the peak against Denon Headphones' own libnative-peq.so, run in an emulator (data/denon/peq_vectors.json). */
class DenonPeqTest {
    private val cases = Json.parseToJsonElement(repoFile("data/denon/peq_vectors.json").readText()).jsonObject
        .getValue("cases").jsonArray.map { it.jsonObject }

    /** As the SDK passes them: frequency over Q in single precision, and Q taken back from that. */
    private fun bands(gains: List<Double>) = DenonAhEq.base.mapIndexed { i, b ->
        val q = b.hz / (b.hz / b.q)
        AirohaPeqBand(b.hz.toDouble(), gains[i].toFloat().toDouble(), q.toDouble(), highShelf = b.type == 4)
    }

    @Test
    fun coefficientsAndPeakMatchTheLibrary() {
        assertEquals(120, cases.size)
        var peaks = 0
        for (c in cases) {
            val gains = c.getValue("gains").jsonArray.map { it.jsonPrimitive.double }
            val r = AirohaPeq.coefficients(c.getValue("rate").jsonPrimitive.int.toDouble(), bands(gains), 0.0, AirohaPeq.Library.PEQ_Q)
            assertEquals(c.getValue("code").jsonPrimitive.int, r.code, c.toString())
            assertEquals(c.getValue("shorts").jsonArray.map { it.jsonPrimitive.int }, r.shorts!!.map { it.toInt() }, c.toString())
            c["peak100"]?.let {
                peaks++
                val peak = AirohaPeq.peakDb(bands(gains), 0.0, AirohaPeq.Library.PEQ_Q)
                assertEquals(it.jsonPrimitive.int, (peak * 100.0).toInt(), c.toString())
            }
        }
        assertTrue(peaks == 30)
    }
}
