package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun ByteArray.hex() = joinToString(" ") { "%02x".format(it) }

/**
 * Moondrop's Airoha equalizer (docs/moondrop/PROTOCOL.md section 12). The expected bytes are the ones the library of Moondrop's app returned when the
 * contributor ran it offline (`data/moondrop/research/verification.json`, group `airoha-equation-verification-final`); none is a capture from earbuds.
 */
class MoondropAirohaTest {
    private val vectors: List<JsonObject> = Json.parseToJsonElement(repoFile("data/moondrop/research/verification.json").readText()).jsonObject
        .getValue("checks").jsonArray.map { it.jsonObject }
        .first { it.getValue("name").jsonPrimitive.content == "airoha-equation-verification-final.json" }
        .getValue("observations").jsonObject.getValue("vectors").jsonArray.map { it.jsonObject }

    private fun bands(v: JsonObject) = (v.getValue("bands") as JsonArray).map {
        val b = it.jsonObject
        MoondropAiroha.Band(b.getValue("frequency_hz").jsonPrimitive.double, b.getValue("q").jsonPrimitive.double, b.getValue("gain_db").jsonPrimitive.double)
    }

    @Test
    fun theEquationsGiveTheLibrarysBytesForEveryRecordedCase() {
        assertEquals(18, vectors.size)
        for (v in vectors) {
            val fs = v.getValue("sample_rate").jsonPrimitive.int
            assertEquals(v.getValue("native_bytes").jsonPrimitive.content, MoondropAiroha.element(bands(v), fs).hex(), "$fs Hz ${v.getValue("bands")}")
        }
    }

    @Test
    fun theOneBandExampleOfTheProtocolNotesIsTheDocumentedVector() {
        val element = MoondropAiroha.element(listOf(MoondropAiroha.Band(1000.0, 1.0, 3.0)), 48_000)
        assertEquals("01 00 90 6b 00 22 08 9d 00 97 13 5c 00 ec b3 87 00 70 ac 72 00 9c 71 03 00 33", element.hex())
    }

    @Test
    fun theContainerHoldsFourElementsInChunksOfSixtyThree() {
        val bands = listOf(MoondropAiroha.Band(100.0, 0.7, 2.0), MoondropAiroha.Band(1000.0, 1.0, -3.0), MoondropAiroha.Band(8000.0, 1.0, 1.0))
        val container = MoondropAiroha.container(bands)
        // Element count 4, two zero bytes, then id and word count of the first element (ids 1, 2, 6, 9 in that order).
        assertEquals("04 00 00 00 01 00 21 00", container.copyOfRange(0, 8).hex())
        // 3 bands: 3 + 10 * 3 = 33 words each, so 4 elements of 4 + 66 bytes after the 4-byte head.
        assertEquals(4 + 4 * (4 + 66), container.size)
        val chunks = MoondropAiroha.chunks(container)
        assertEquals((container.size + 62) / 63, chunks.size)
        assertTrue(chunks.all { it.size == 64 })
        assertEquals(chunks.indices.toList(), chunks.map { it[0].toInt() })
        // The chunks put back together are the container, with zeros after it.
        val joined = chunks.flatMap { it.drop(1) }
        assertEquals(container.toList(), joined.take(container.size))
        assertTrue(joined.drop(container.size).all { it.toInt() == 0 })
    }

    @Test
    fun theBandsForTheScreenAreSevenByteRecordsAfterTheStartEndAndPreGain() {
        val ui = MoondropAiroha.uiData(listOf(MoondropAiroha.Band(1000.0, 1.0, 3.0, 13), MoondropAiroha.Band(60.0, 0.5, -1.5, 13)), -2.0)
        // start 0, end 1, pre-gain -120 (0xFF88), then 1000 Hz Q 4096 filter 13 gain 180; 60 Hz Q 2048 filter 13 gain -90.
        assertEquals("00 01 ff 88 03 e8 10 00 0d 00 b4 00 3c 08 00 0d ff a6", ui.hex())
    }
}
