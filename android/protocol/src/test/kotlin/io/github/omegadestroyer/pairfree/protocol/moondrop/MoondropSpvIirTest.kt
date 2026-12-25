package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The SPV biquad (docs/moondrop/PROTOCOL.md section 11) against the outputs the contributor ran from the app's library (`spv-equation-verification`). */
class MoondropSpvIirTest {
    @Test
    fun theEquationsGiveTheLibrarysWordsForEveryRecordedCase() {
        val vectors = Json.parseToJsonElement(repoFile("data/moondrop/research/verification.json").readText()).jsonObject
            .getValue("checks").jsonArray.map { it.jsonObject }
            .first { it.getValue("name").jsonPrimitive.content == "spv-equation-verification.json" }
            .getValue("observations").jsonObject.getValue("vectors").jsonArray.map { it.jsonObject }
        assertEquals(15, vectors.size)
        for (v in vectors) {
            val want = v.getValue("native_i32le").jsonArray.map { it.jsonPrimitive.content.toLong().toInt() }
            val got = MoondropSpvIir.words(v.getValue("frequency_hz").jsonPrimitive.double, v.getValue("q_or_shelf_slope").jsonPrimitive.double, v.getValue("gain_db").jsonPrimitive.double, v.getValue("filter").jsonPrimitive.int).toList()
            assertEquals(want, got, v.toString())
        }
    }
}
