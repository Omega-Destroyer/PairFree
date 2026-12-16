package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * HearID 5 (the AeroFit 2 Pro, the Liberty 5 Pro pair and the other `03 8A` models whose Soundcore app has it), a port of the app's native preference agent.
 * `data/soundcore/hearid5_vectors.json` holds runs of that library on an arm64 emulator (seed, the answers of each test and the pairs it gave, which a test here must
 * reproduce, with the profile carried from one test to the next). The coin that orders a pair is the library's own and is not seeded, so a pair is compared without its order.
 */
class SoundcoreHearId5Test {
    /** The answers of a policy: `H` picks the curve with the larger key, `L` the smaller, `T` says no difference (the keys are the recording's: filter count, then the first frequency). */
    private fun key(c: List<SoundcoreFilter>) = c.size * 1_000_000.0 + c[0].hz

    private fun play(t: HearId5Test, policy: String): List<List<String>> {
        val pairs = ArrayList<List<String>>()
        for (ch in policy) {
            val pair = t.next()
            pairs.add(listOf(HearId5Tables.nameOf(pair.first), HearId5Tables.nameOf(pair.second)).sorted())
            val ka = key(pair.first)
            val kb = key(pair.second)
            t.answer(
                when (ch) {
                    'T' -> HearId5Choice.SAME
                    'H' -> if (kb > ka) HearId5Choice.SECOND else HearId5Choice.FIRST
                    else -> if (kb < ka) HearId5Choice.SECOND else HearId5Choice.FIRST
                },
            )
        }
        return pairs
    }

    @Test
    fun theTablesAndTheirNames() {
        assertEquals("Flat", HearId5Tables.nameOf(HearId5Tables.curve("flat")))
        assertEquals("Bass6", HearId5Tables.nameOf(HearId5Tables.curve("LFP6")))
        assertEquals("Hi7", HearId5Tables.nameOf(HearId5Tables.curve("HFP7")))
        assertEquals("Harman", HearId5Tables.nameOf(HearId5Tables.curve("harman")))
        // A curve within 0.1 of a table's is that table's; one that is not is custom.
        val near = HearId5Tables.curve("MFP5").map { SoundcoreFilter(it.type, it.gainDb + 0.05f, it.hz, it.q) }
        assertEquals("Mid5", HearId5Tables.nameOf(near))
        assertEquals("custom", HearId5Tables.nameOf(HearId5Tables.curve("MFP5").map { SoundcoreFilter(it.type, it.gainDb + 0.5f, it.hz, it.q) }))
    }

    @Test
    fun theGeneratorIsLibcxxsMersenneTwister() {
        // std::mt19937 seeded with 5489 gives 3499211612 first and 4123659995 second (the C++ standard's own check is the 10000th, 4123659995 for the second).
        val r = HearIdRng(5489)
        assertEquals(3499211612L, r.next())
        assertEquals(581869302L, r.next())
        var last = 0L
        val z = HearIdRng(5489)
        repeat(10000) { last = z.next() }
        assertEquals(4123659995L, last)
        // uniform_int_distribution draws one output's low bits and again while they are out of range.
        val u = HearIdRng(1)
        val draws = List(50) { u.uniformInt(0, 3) }
        assertTrue(draws.all { it in 0..3 } && draws.toSet().size == 4)
        assertEquals(5, HearIdRng(1).uniformInt(5, 5))
    }

    @Test
    fun theLibraryRunsAreReproduced() {
        val root = Json.parseToJsonElement(repoFile("data/soundcore/hearid5_vectors.json").readText()).jsonObject
        val chains = root.getValue("chains").jsonArray.map { it.jsonObject }
        assertTrue(chains.size >= 2)
        for (chain in chains) {
            val seed = chain.getValue("seed").jsonPrimitive.int
            var profile: HearId5Profile? = null
            for ((n, s) in chain.getValue("sessions").jsonArray.map { it.jsonObject }.withIndex()) {
                val policy = s.getValue("policy").jsonPrimitive.content
                val want = s.getValue("pairs").jsonArray.map { p -> p.jsonArray.map { it.jsonPrimitive.content } }
                val t = HearId5Test(HearId5Profile.decode(profile?.encode()), Random(n + 1), seed)
                assertEquals(want, play(t, policy), "seed $seed, test ${n + 1}, policy $policy")
                assertTrue(t.finished)
                assertEquals(s.getValue("result").jsonPrimitive.content, HearId5Tables.nameOf(t.result()!!), "result of test ${n + 1}, seed $seed")
                profile = t.profile(1_000L + n)
                assertEquals(s.getValue("level").jsonPrimitive.int, profile.level, "level after test ${n + 1}, seed $seed")
            }
        }
    }

    @Test
    fun aTestHasSevenRoundsAndKeepsTheResult() {
        val t = HearId5Test(null, Random(5), 9)
        assertEquals(1, t.round)
        assertNull(t.result())
        play(t, "HHHHHHH")
        assertTrue(t.finished)
        assertNotNull(t.result())
        assertEquals(HearId5Test.ROUNDS, 7)
        val p = t.profile(77L)
        assertEquals(7, p.count)
        assertEquals(1, p.level)
        assertEquals(p.name, HearId5Tables.nameOf(t.result()!!))
        // The profile survives its text form, and the next test starts from the family the first one settled.
        val again = HearId5Profile.decode(p.encode())!!
        assertEquals(p.encode(), again.encode())
        assertEquals(p.current, again.current)
        assertNull(HearId5Profile.decode("nonsense"))
        val second = HearId5Test(again, Random(6), 9)
        val first = second.next()
        // Later tests begin with the families (stage six), not with flat against bass.
        assertTrue(first.first != HearId5Tables.curve("harman") || first.second != HearId5Tables.curve("harman"))
    }

    @Test
    fun theWireWriteMatchesTheApps() {
        val curve = HearId5Tables.curve("LFP")
        val bytes = SoundcoreNormalizedEqualizer.body(0xFEFE, true, 2, 0x01020304L, curve)
        assertEquals(9 + 13 * 2, bytes.size)
        assertEquals(listOf(0xFE, 0xFE, 1, 2, 4, 3, 2, 1, 2), bytes.take(9).map { it.toInt() and 0xFF })
    }
}
