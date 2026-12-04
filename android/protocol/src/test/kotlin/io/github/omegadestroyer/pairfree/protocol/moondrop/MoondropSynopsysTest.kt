package io.github.omegadestroyer.pairfree.protocol.moondrop

import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Synopsys designer (docs/moondrop/PROTOCOL.md section 13) against the outputs the contributor ran from the app's library
 * (`data/moondrop/research/verification.json`, group `synopsys-equation-verification`); none is a capture from a product.
 */
class MoondropSynopsysTest {
    private val vectors: List<JsonObject> = Json.parseToJsonElement(repoFile("data/moondrop/research/verification.json").readText()).jsonObject
        .getValue("checks").jsonArray.map { it.jsonObject }
        .first { it.getValue("name").jsonPrimitive.content == "synopsys-equation-verification.json" }
        .getValue("observations").jsonObject.getValue("vectors").jsonArray.map { it.jsonObject }

    private fun words(r: MoondropSynopsys.Result?) = r?.let { listOf(it.b0, it.b1, it.b2, it.a0, it.a1) }

    @Test
    fun theDesignGivesTheLibrarysCoefficientsForNearlyEveryRecordedCase() {
        assertEquals(30, vectors.size)
        var exact = 0
        val wrong = mutableListOf<String>()
        for (v in vectors) {
            val n = v.getValue("native_coefficients").jsonObject
            val r = MoondropSynopsys.coefficients(
                v.getValue("sample_rate").jsonPrimitive.int, v.getValue("frequency_hz").jsonPrimitive.int,
                v.getValue("q").jsonPrimitive.double, v.getValue("gain_db").jsonPrimitive.double,
                v.getValue("filter").jsonPrimitive.int, v.getValue("bits").jsonPrimitive.int,
            )
            val want = listOf("B0", "B1", "B2", "A0", "A1").map { n.getValue(it).jsonPrimitive.int }
            val got = words(r)
            // The exponent is always exact; a coefficient may be one count away only in a 24-bit word (see MoondropSynopsys).
            assertEquals(v.getValue("native_gain_exponent").jsonPrimitive.int, r?.gain)
            if (got == want) exact++
            else if (v.getValue("bits").jsonPrimitive.int == 24 && got != null && got.indices.all { kotlin.math.abs(got[it] - want[it]) <= 1 }) wrong += "near"
            else wrong += "$v: want $want got $got"
        }
        assertEquals(emptyList<String>(), wrong.filter { it != "near" })
        assertEquals(30, exact + wrong.size)
        assertTrue(exact >= 26, "$exact of 30")
    }
}
