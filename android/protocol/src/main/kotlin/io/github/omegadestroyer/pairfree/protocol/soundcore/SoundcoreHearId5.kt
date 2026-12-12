package io.github.omegadestroyer.pairfree.protocol.soundcore

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.nextDown
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The preference test the Soundcore app calls HearID 5 (docs/soundcore/PROTOCOL.md, "HearID 5"), read from the Soundcore app 5.0.35's `libhid_app.so`: seven rounds in
 * which the listener hears two equalizer curves over their own music and says which they prefer. The curves are the library's own tables ([HearId5Tables]), picked by
 * a staged search: three duels between a flat curve and the bass, mid and high "families" (a winner-stays dueling bandit over the four), three duels inside the family
 * that won (SAVAGE, a dueling bandit that counts the comparisons it still needs), and a last duel of the result against the flat curve. A repeated test starts from what
 * the earlier ones settled (the family and its curves, the counts), and its curves get finer from the second test on.
 *
 * Ported behaviour, not the library's code: the algorithms are the published ones (winner-stays dueling bandits; SAVAGE; double Thompson sampling) and the numbers
 * are the ones the library holds. The random draws follow libc++'s `std::mt19937` and its distributions, so with a seed the rounds are the library's, which
 * `HearId5Test` checks against recordings of the library (`data/soundcore/hearid5_vectors.json`). Not tried on earbuds.
 */
private typealias F = SoundcoreFilter

public object HearId5Tables {
    private val TABLES: Map<String, List<SoundcoreFilter>> = mapOf(
        "flat" to listOf(F(1, 0.0f, 70.647f, 0.707f), F(1, 0.0f, 1208.2f, 0.707f), F(1, 0.0f, 13035.0f, 0.707f)),
        "LFP" to listOf(F(1, 1.6f, 56.787f, 1.085f), F(1, 4.81f, 85.538f, 0.376f)),
        "LFP2" to listOf(F(1, 1.6f, 56.787f, 1.085f), F(1, 4.81f, 85.538f, 0.406f), F(1, -0.91f, 301.08f, 2.851f), F(1, 1.01f, 2485.1f, 0.8f), F(1, 1.17f, 4785.0f, 0.8f)),
        "LFP3" to listOf(F(1, 1.6f, 56.787f, 1.085f), F(1, 4.81f, 85.538f, 0.406f), F(1, -0.91f, 301.08f, 2.851f), F(1, 2.8f, 17037.0f, 0.25f)),
        "LFP4" to listOf(F(1, 1.6f, 56.787f, 1.085f), F(1, 4.81f, 85.538f, 0.406f), F(1, -0.91f, 301.08f, 2.851f), F(1, 1.57f, 2485.1f, 0.9f), F(1, 1.82f, 4785.0f, 0.45f)),
        "LFP5" to listOf(F(1, 1.6f, 56.787f, 1.085f), F(1, 4.81f, 85.538f, 0.406f), F(1, -0.91f, 301.08f, 2.851f), F(1, -1.95f, 9410.5f, 1.823f), F(2, 5.84f, 11588.0f, 0.44f)),
        "LFP6" to listOf(F(1, 1.6f, 56.787f, 1.085f), F(1, 4.81f, 85.538f, 0.406f), F(1, -0.91f, 301.08f, 2.851f), F(1, 1.43f, 2485.1f, 0.8f), F(1, 1.65f, 4785.0f, 0.55f), F(1, -1.0f, 8766.7f, 1.886f), F(2, 2.0f, 11712.0f, 0.65f)),
        "LFP7" to listOf(F(1, 1.6f, 56.787f, 1.085f), F(1, 4.81f, 85.538f, 0.406f), F(1, -0.91f, 301.08f, 2.851f), F(1, 1.18f, 4442.6f, 1.22f), F(1, -1.95f, 9410.5f, 2.623f), F(2, 3.8f, 11588.0f, 0.45f)),
        "MFP" to listOf(F(1, 0.63f, 127.08f, 0.8f), F(1, 1.01f, 1223.0f, 0.789f), F(1, 1.2f, 2453.1f, 0.8f), F(1, 1.81f, 4016.4f, 0.438f)),
        "MFP2" to listOf(F(1, 1.38f, 56.475f, 0.8f), F(1, 0.73f, 78.0f, 0.9f), F(1, -2.18f, 157.54f, 1.223f), F(1, 1.23f, 1223.0f, 0.789f), F(1, 1.64f, 2453.1f, 0.8f), F(1, 1.81f, 4016.4f, 0.438f)),
        "MFP3" to listOf(F(1, 1.52f, 583.97f, 0.567f), F(1, 2.46f, 1679.0f, 1.045f), F(1, 1.2f, 2453.1f, 0.7f), F(1, 1.81f, 4016.4f, 0.438f), F(2, 2.4f, 7673.2f, 0.7f)),
        "MFP4" to listOf(F(1, 1.38f, 56.475f, 0.8f), F(1, 0.73f, 78.0f, 0.9f), F(1, -1.5f, 299.13f, 1.612f), F(1, 1.81f, 2453.1f, 0.7f), F(1, 1.81f, 4016.4f, 0.438f)),
        "MFP5" to listOf(F(1, 1.81f, 578.09f, 0.567f), F(1, 2.46f, 1679.0f, 1.045f), F(1, 1.2f, 2453.1f, 0.7f), F(1, 1.95f, 4715.4f, 0.438f), F(2, 2.4f, 7673.2f, 0.75f)),
        "MFP6" to listOf(F(1, 1.37f, 60.036f, 0.6f), F(1, 0.99f, 87.585f, 1.5f), F(1, -1.74f, 243.82f, 0.962f), F(1, 1.25f, 1534.9f, 1.049f), F(1, 1.81f, 2453.1f, 1.1f), F(1, 2.37f, 5210.4f, 0.438f), F(1, 1.0f, 15577.0f, 0.2f)),
        "MFP7" to listOf(F(0, 1.8f, 116.85f, 0.8f), F(1, 1.81f, 578.09f, 0.467f), F(1, 2.46f, 1679.0f, 0.945f), F(1, 1.2f, 2453.1f, 0.8f), F(1, 1.95f, 4715.4f, 0.438f), F(2, 2.4f, 7673.2f, 0.75f)),
        "HFP" to listOf(F(1, -0.75f, 9687.6f, 3.022f), F(1, 4.13f, 17866.0f, 0.205f)),
        "HFP2" to listOf(F(1, 1.14f, 132.9f, 0.8f), F(1, -1.7f, 456.72f, 1.133f), F(1, -0.75f, 9687.6f, 3.022f), F(1, 4.13f, 17866.0f, 0.205f)),
        "HFP3" to listOf(F(1, 1.34f, 92.258f, 0.7f), F(1, -1.7f, 456.72f, 0.933f), F(1, 1.37f, 6662.1f, 0.303f), F(1, -0.75f, 9687.6f, 3.022f), F(1, 4.13f, 17866.0f, 0.205f)),
        "HFP4" to listOf(F(0, 1.41f, 138.74f, 0.8f), F(1, -1.48f, 310.68f, 1.097f), F(1, -0.75f, 9687.6f, 3.022f), F(1, 4.13f, 17866.0f, 0.205f)),
        "HFP5" to listOf(F(1, 1.99f, 4357.4f, 0.574f), F(1, -0.75f, 9687.6f, 3.022f), F(1, 4.0f, 15024.0f, 0.201f)),
        "HFP6" to listOf(F(0, 1.27f, 138.74f, 0.8f), F(1, -1.71f, 337.0f, 1.53f), F(1, 1.79f, 1698.5f, 0.8f), F(1, -0.75f, 9687.6f, 3.022f), F(1, 3.59f, 17866.0f, 0.205f)),
        "HFP7" to listOf(F(0, 1.43f, 71.586f, 0.8f), F(1, 1.7f, 3264.1f, 0.574f), F(2, 2.14f, 6248.0f, 0.7f), F(1, -0.75f, 9687.6f, 2.622f), F(1, 4.0f, 15024.0f, 0.201f)),
        "harman" to listOf(F(0, 1.2f, 105.0f, 0.7f), F(1, -2.0f, 438.0f, 0.18f), F(1, 4.0f, 3480.0f, 0.55f), F(2, -6.0f, 10000.0f, 0.7f)),
    )

    /** The curve of a table by its library name (`flat`, `LFP`, `LFP2` ... `harman`). */
    public fun curve(name: String): List<SoundcoreFilter> = TABLES.getValue(name)

    /** The names the library gives a result: Flat, Bass to Bass7, Mid to Mid7, Hi to Hi7 and Harman, in the library's order. */
    private val NAMES: List<Pair<String, List<SoundcoreFilter>>> = listOf(
        "Flat" to curve("flat"),
        "Bass" to curve("LFP"), "Bass2" to curve("LFP2"), "Bass3" to curve("LFP3"), "Bass4" to curve("LFP4"), "Bass5" to curve("LFP5"), "Bass6" to curve("LFP6"), "Bass7" to curve("LFP7"),
        "Mid" to curve("MFP"), "Mid2" to curve("MFP2"), "Mid3" to curve("MFP3"), "Mid4" to curve("MFP4"), "Mid5" to curve("MFP5"), "Mid6" to curve("MFP6"), "Mid7" to curve("MFP7"),
        "Hi" to curve("HFP"), "Hi2" to curve("HFP2"), "Hi3" to curve("HFP3"), "Hi4" to curve("HFP4"), "Hi5" to curve("HFP5"), "Hi6" to curve("HFP6"), "Hi7" to curve("HFP7"),
        "Harman" to curve("harman"),
    )

    /** The library's name for [curve], or `custom` where none of its tables is it. */
    public fun nameOf(curve: List<SoundcoreFilter>): String = NAMES.firstOrNull { matches(it.second, curve) }?.first ?: "custom"

    /** Two curves are the same where they have as many filters and each one's frequency, gain and Q are within 0.1 and its type is equal (`single_PEQ_Action::operator==`). */
    public fun matches(a: List<SoundcoreFilter>, b: List<SoundcoreFilter>): Boolean =
        a.size == b.size && a.indices.all { i ->
            val x = a[i]
            val y = b[i]
            kotlin.math.abs(x.hz - y.hz) < 0.1f && kotlin.math.abs(x.gainDb - y.gainDb) < 0.1f && kotlin.math.abs(x.q - y.q) < 0.1f && x.type == y.type
        }

    internal val FLAT: List<SoundcoreFilter> get() = curve("flat")
    internal val HARMAN: List<SoundcoreFilter> get() = curve("harman")
}

/** libc++'s `std::mt19937` and the draws the library makes from it, so a seed gives the library's numbers. */
internal class HearIdRng(seed: Long) {
    private val mt = IntArray(624)
    private var at = 624

    init {
        mt[0] = seed.toInt()
        for (i in 1 until 624) mt[i] = 1812433253 * (mt[i - 1] xor (mt[i - 1] ushr 30)) + i
    }

    /** The next 32-bit output, as an unsigned number. */
    fun next(): Long {
        if (at >= 624) twist()
        var y = mt[at++]
        y = y xor (y ushr 11)
        y = y xor ((y shl 7) and 0x9d2c5680.toInt())
        y = y xor ((y shl 15) and 0xefc60000.toInt())
        y = y xor (y ushr 18)
        return y.toLong() and 0xFFFFFFFFL
    }

    private fun twist() {
        for (i in 0 until 624) {
            val y = (mt[i] and 0x80000000.toInt()) or (mt[(i + 1) % 624] and 0x7fffffff)
            var v = mt[(i + 397) % 624] xor (y ushr 1)
            if (y and 1 != 0) v = v xor 0x9908b0df.toInt()
            mt[i] = v
        }
        at = 0
    }

    /** `uniform_int_distribution<int>(a, b)`: the low bits of one output, drawn again while they are out of range. */
    fun uniformInt(a: Int, b: Int): Int {
        val range = b.toLong() - a + 1
        if (range == 1L) return a
        var w = 32 - range.toInt().countLeadingZeroBits() - 1
        if (range and (0xFFFFFFFFL ushr (32 - w)) != 0L) w++
        val mask = if (w >= 32) 0xFFFFFFFFL else (1L shl w) - 1
        var u: Long
        do {
            u = next() and mask
        } while (u >= range)
        return (u + a).toInt()
    }

    /** `std::shuffle`: from the front, each place swaps with one drawn from what is left. */
    fun <T> shuffle(list: MutableList<T>) {
        var d = list.size - 1
        if (d < 1) return
        for (first in 0 until list.size - 1) {
            val i = uniformInt(0, d)
            if (i != 0) {
                val t = list[first]
                list[first] = list[first + i]
                list[first + i] = t
            }
            d--
        }
    }

    /** `generate_canonical<double, 53>`: two outputs make a 64-bit number below one. */
    fun canonical(): Double {
        val lo = next()
        val hi = next()
        val sum = ULong.MIN_VALUE + lo.toULong() + (hi.toULong() shl 32)
        val r = sum.toDouble() / 18446744073709551616.0
        return if (r >= 1.0) 1.0.nextDown() else r
    }

    fun bernoulli(p: Double): Boolean = canonical() < p

    private fun exponential(): Double = -ln(1.0 - canonical())

    /** `gamma_distribution<double>(alpha, 1)` as libc++ draws it. */
    fun gamma(alpha: Double): Double {
        val x: Double
        if (alpha == 1.0) {
            x = exponential()
        } else if (alpha > 1.0) {
            val b = alpha - 1.0
            val c = 3.0 * alpha - 0.75
            var v: Double
            while (true) {
                val u = canonical()
                v = canonical()
                val w = u * (1 - u)
                if (w != 0.0) {
                    val y = sqrt(c / w) * (u - 0.5)
                    val cand = b + y
                    if (cand >= 0) {
                        val z = 64 * w * w * w * v * v
                        if (z <= 1 - 2 * y * y / cand) {
                            return cand
                        }
                        if (ln(z) <= 2 * (b * ln(cand / b) - y)) return cand
                    }
                }
            }
        } else {
            var cand: Double
            while (true) {
                val u = canonical()
                val es = exponential()
                if (u <= 1 - alpha) {
                    cand = u.pow(1 / alpha)
                    if (cand <= es) return cand
                } else {
                    val e = -ln((1 - u) / alpha)
                    cand = (1 - alpha + alpha * e).pow(1 / alpha)
                    if (cand <= e + es) return cand
                }
            }
        }
        return x
    }
}

/** The vector helpers the agents share: libc++'s sorted-set operations on index lists. */
private fun indicesOfMax(values: DoubleArray): List<Int> {
    val max = values.max()
    return values.indices.filter { values[it] == max }
}

private fun borda(matrix: Array<DoubleArray>): DoubleArray = DoubleArray(matrix.size) { i -> matrix[i].indices.filter { it != i }.sumOf { matrix[i][it] } }

/**
 * The winner-stays dueling bandit (`wsw_dueling`) over the four families: counts of how often each arm beat each other, the advantage of each arm
 * (its wins less its losses), and rounds that end when an arm's advantage has reached `(K - 1) * (round + 1)`.
 */
internal class WswAgent(val k: Int, private val rng: HearIdRng) {
    var n = Array(k) { IntArray(k) { 2 } }
    var w = Array(k) { IntArray(k) { 1 } }
    var p = Array(k) { DoubleArray(k) { 0.5 } }
    var adv = IntArray(k)
    var bordaScores = DoubleArray(k)
    var winner = -1
    var last1 = -1
    var last2 = -1
    var round = 0
    var counter = 0
    var total = 0
    var complete = false

    init {
        refresh()
    }

    /** Recomputes everything the counts decide: the preference matrix, the advantages and the Borda scores. */
    fun refresh() {
        for (i in 0 until k) for (j in 0 until k) p[i][j] = w[i][j].toDouble() / n[i][j].toDouble()
        adv = IntArray(k) { i -> w[i].sum() - (0 until k).sumOf { w[it][i] } }
        bordaScores = borda(p)
    }

    /** [i] beat [j] (a tie when [tie]: both count one win). */
    fun update(i: Int, j: Int, tie: Boolean) {
        if (tie) {
            n[i][j] += 2
            n[j][i] += 2
            w[i][j] += 1
            w[j][i] += 1
        } else {
            n[i][j] += 1
            n[j][i] += 1
            w[i][j] += 1
        }
        refresh()
        complete = roundComplete()
        total++
    }

    private fun roundComplete(): Boolean {
        if (adv.max() != (k - 1) + (k - 1) * round) return false
        round++
        counter = 0
        val target = round * (k - 1)
        val at = adv.indexOfFirst { it == target }
        if (at < 0) return false
        winner = at
        last1 = at
        return true
    }

    private fun argMaxExcept(values: IntArray, ex: Int): List<Int> {
        val d = DoubleArray(values.size) { values[it].toDouble() }
        if (ex in indicesOfMax(d)) d[ex] = -Double.MAX_VALUE
        return indicesOfMax(d)
    }

    private fun randPick(list: List<Int>): Int {
        val copy = list.toMutableList()
        rng.shuffle(copy)
        return copy[0]
    }

    /** The two arms to duel next. */
    fun selectArms(): Pair<Int, Int> {
        val arm1: Int
        val arm2: Int
        if (adv.max() == round * (k - 1) + counter) {
            val ties = adv.indices.filter { adv[it] == adv.max() }
            arm1 = when {
                counter > 0 && last1 in ties -> last1
                counter > 0 && last2 in ties -> last2
                winner >= 0 && winner in ties -> winner
                else -> ties[rng.uniformInt(0, ties.size - 1)]
            }
            val rest = argMaxExcept(adv, arm1).filter { it != arm1 }
            arm2 = when {
                counter > 0 && last1 in rest -> last1
                counter > 0 && last2 in rest -> last2
                else -> randPick(rest)
            }
            last1 = arm1
            last2 = arm2
            counter++
        } else {
            arm1 = bordaWinner()
            arm2 = randPick(argMaxExcept(adv, arm1))
            last1 = arm1
            last2 = arm2
        }
        return arm1 to arm2
    }

    /** The arm with the best Borda score; of those tied, one that never lost a duel is preferred. */
    fun bordaWinner(): Int {
        val ties = indicesOfMax(bordaScores)
        if (ties.size < 2) return ties[0]
        val lost = (0 until k).filter { i -> p[i].any { it < 0.5 } }
        val rest = ties.filter { it !in lost }
        return if (rest.isNotEmpty()) randPick(rest) else randPick(ties)
    }
}

/**
 * SAVAGE over a family's three curves (`savage_dueling`): it keeps how often each pair was compared and how often the first beat the second, asks for the pair
 * compared least, drops arms whose Borda score cannot reach half the arms, and stops when the best one's lower bound is above half.
 */
internal class SavageAgent(val k: Int, private val rng: HearIdRng) {
    private val horizon = 1000
    private val delta = 0.01
    var n = Array(k) { IntArray(k) { 2 } }
    var w = Array(k) { IntArray(k) { 1 } }
    var mask = Array(k) { i -> IntArray(k) { j -> if (j > i) 1 else 0 } }
    var p = Array(k) { DoubleArray(k) { 0.5 } }
    var done = false
    var best = -1
    var round = 0
    private var conf = Array(k) { DoubleArray(k) }
    private var upper = Array(k) { DoubleArray(k) }

    init {
        bounds()
    }

    /** The confidence widths and the upper bound of the preference matrix (`c`, `_add_matrices`). */
    fun bounds() {
        val logTerm = log2((k * (k - 1) * horizon / delta).toFloat().toDouble()).toFloat()
        conf = Array(k) { i -> DoubleArray(k) { j -> if (n[i][j] > 0) sqrt(logTerm.toDouble() / (n[i][j] shl 1).toDouble()) else 0.0 } }
        upper = Array(k) { i -> DoubleArray(k) { j -> p[i][j] + conf[i][j] } }
    }

    fun bordaScores(): DoubleArray = borda(p)

    private fun argMaxRandom(values: DoubleArray): Int {
        val ties = indicesOfMax(values)
        if (ties.isEmpty()) return 0
        return ties[rng.uniformInt(0, ties.size - 1)]
    }

    fun update(i0: Int, j0: Int, tie: Boolean) {
        if (done) {
            round++
            return
        }
        var win = i0
        var lose = j0
        if (tie) {
            if (rng.bernoulli(p[i0][j0])) {
                lose = j0
            } else {
                win = j0
                lose = i0
            }
        }
        n[win][lose]++
        n[lose][win]++
        w[win][lose]++
        for (i in 0 until k) for (j in 0 until k) if (n[i][j] > 0) p[i][j] = w[i][j].toDouble() / n[i][j].toDouble()
        bounds()
        independenceTest()
        done = stopCriterion()
        best = argMaxRandom(borda(p))
        round++
    }

    private fun activeRows(): List<Int> = (0 until k).filter { i -> mask[i].any { it != 0 } }
    private fun activeCols(): List<Int> = (0 until k).filter { j -> (0 until k).any { mask[it][j] != 0 } }

    private fun independenceTest() {
        val bound = borda(upper)
        val low = (0 until k).filter { bound[it] < k / 2.0 }
        val active = (activeRows() + activeCols()).distinct().sorted()
        for (arm in active.filter { it in low }) {
            for (j in 0 until k) mask[arm][j] = 0
            for (i in 0 until k) mask[i][arm] = 0
        }
    }

    private fun stopCriterion(): Boolean {
        if (activeRows().isEmpty() || activeCols().isEmpty()) return true
        val scores = borda(p)
        val top = scores.max()
        val first = scores.indexOfFirst { it == top }
        best = first
        val lower = Array(k) { i -> DoubleArray(k) { j -> p[i][j] - conf[i][j] } }
        return k / 2.0 < borda(lower)[first]
    }

    /** The pair to compare next: the least compared of those still active, one of them drawn when several are as few. */
    fun selectArms(): Pair<Int, Int> {
        if (done) {
            if (best == -1) best = argMaxRandom(borda(p))
            return best to best
        }
        var maxCount = 0
        for (i in 0 until k) for (j in 0 until k) if (n[i][j] > maxCount) maxCount = n[i][j]
        val adjusted = Array(k) { i -> IntArray(k) { j -> if (mask[i][j] == 0) maxCount + 1 else n[i][j] * mask[i][j] } }
        val least = adjusted.minOf { it.min() }
        val pairs = ArrayList<Pair<Int, Int>>()
        for (i in 0 until k) for (j in 0 until k) if (adjusted[i][j] == least) pairs.add(i to j)
        return pairs[rng.uniformInt(0, pairs.size - 1)]
    }

    /** Double Thompson sampling: each pair's preference is drawn from Beta(wins + 1, losses + 1), and the two arms with the highest summed draws duel. */
    fun selectArmsThompson(): Pair<Int, Int> {
        if (done) {
            if (best == -1) best = argMaxRandom(borda(p))
            return best to best
        }
        val theta = Array(k) { DoubleArray(k) }
        for (i in 0 until k) {
            for (j in i + 1 until k) {
                val x = rng.gamma(w[i][j].toDouble() + 1.0)
                val y = rng.gamma(w[j][i].toDouble() + 1.0)
                val t = x / (x + y)
                theta[i][j] = t
                theta[j][i] = 1.0 - t
            }
        }
        val score = DoubleArray(k) { i -> (0 until k).filter { it != i }.sumOf { theta[i][it] } }
        val order = (0 until k).sortedByDescending { score[it] }
        return order[0] to order[1]
    }

    fun borda(): DoubleArray = borda(p)

    /** The arm with the highest Borda score, one of the tied drawn (`borda_winner`). */
    fun bordaWinner(): Int = argMaxRandom(borda(p))
}

/** What the listener says of a pair: the curve they heard first, the second, or no difference. */
public enum class HearId5Choice { FIRST, SECOND, SAME }

/** One round's two curves, in the order the listener hears them. */
public class HearId5Pair(public val first: List<SoundcoreFilter>, public val second: List<SoundcoreFilter>)

/**
 * What the earlier tests settled, which a later test starts from; [encode] and [decode] keep it as text on the phone. [count] is the number of answers so far,
 * [tests] how often a test ended, [level] how fine the curves are (it rises as the same family keeps winning), [current] the curve kept and [last] the one before it.
 */
public class HearId5Profile internal constructor(
    public val count: Int,
    public val tests: Int,
    public val level: Int,
    public val current: List<SoundcoreFilter>,
    public val last: List<SoundcoreFilter>,
    public val savedAt: Long,
    internal val winner1: Int,
    internal val winner2: Int,
    internal val wsw: List<Int>,
    internal val groupArms: List<List<SoundcoreFilter>>,
    internal val group: List<Int>,
) {
    /** The library's name for the curve kept: Flat, Bass..., Mid..., Hi..., Harman. */
    public val name: String get() = HearId5Tables.nameOf(current)

    public fun encode(): String {
        fun curve(c: List<SoundcoreFilter>) = c.joinToString(";") { "${it.type},${it.gainDb.toRawBits()},${it.hz.toRawBits()},${it.q.toRawBits()}" }
        return listOf(
            "H5", "1", count, tests, level, savedAt, winner1, winner2,
            curve(current), curve(last), wsw.joinToString(","), groupArms.joinToString("/") { curve(it) }, group.joinToString(","),
        ).joinToString(" ")
    }

    public companion object {
        public val EMPTY: HearId5Profile = HearId5Profile(0, 0, 0, HearId5Tables.FLAT, HearId5Tables.FLAT, 0, 0, 0, emptyList(), emptyList(), emptyList())

        /** The profile [text] holds, or null when it is not one. */
        public fun decode(text: String?): HearId5Profile? {
            val t = text?.split(' ') ?: return null
            if (t.size != 13 || t[0] != "H5" || t[1] != "1") return null
            return try {
                fun curve(s: String): List<SoundcoreFilter> = if (s.isEmpty()) emptyList() else s.split(';').map {
                    val f = it.split(',')
                    SoundcoreFilter(f[0].toInt(), Float.fromBits(f[1].toInt()), Float.fromBits(f[2].toInt()), Float.fromBits(f[3].toInt()))
                }
                fun ints(s: String): List<Int> = if (s.isEmpty()) emptyList() else s.split(',').map { it.toInt() }
                HearId5Profile(
                    t[2].toInt(), t[3].toInt(), t[4].toInt(), curve(t[8]), curve(t[9]), t[5].toLong(), t[6].toInt(), t[7].toInt(),
                    ints(t[10]), if (t[11].isEmpty()) emptyList() else t[11].split('/').map { curve(it) }, ints(t[12]),
                )
            } catch (_: RuntimeException) {
                null
            }
        }
    }
}

/**
 * One run of the test. [seed] is the library's random seed (-1: each agent gets its own from [random]); the order in which a pair is heard is [random]'s too, as in the
 * library, which draws a coin for it each time. [next] gives the round's pair, [answer] takes the listener's choice, and after [ROUNDS] answers [result] is the curve to keep.
 */
public class HearId5Test(profile: HearId5Profile? = null, private val random: Random = Random.Default, private val seed: Int = -1) {
    private var count = profile?.count ?: 0
    private var tests = profile?.tests ?: 0
    private var level = profile?.level ?: 0
    private var current = profile?.current?.takeIf { it.isNotEmpty() } ?: HearId5Tables.FLAT
    private val last = current
    private var winner1 = profile?.winner1 ?: 0
    private var winner2 = profile?.winner2 ?: 0
    private var stage = if (level > 0) 6 else 1
    private val counts = IntArray(6)
    private val streak = IntArray(2)
    private var done = false
    private var swapped = false
    private var left = HearId5Tables.FLAT
    private var right = HearId5Tables.FLAT
    private var answered = 0
    private var result: List<SoundcoreFilter>? = null
    private var currentGroup = 0

    private val families = listOf(HearId5Tables.FLAT, HearId5Tables.curve("LFP"), HearId5Tables.curve("MFP"), HearId5Tables.curve("HFP"))
    private val bases = listOf(
        listOf(HearId5Tables.FLAT, HearId5Tables.HARMAN, HearId5Tables.HARMAN),
        listOf("LFP", "LFP4", "LFP5").map { HearId5Tables.curve(it) },
        listOf("MFP", "MFP4", "MFP5").map { HearId5Tables.curve(it) },
        listOf("HFP", "HFP4", "HFP5").map { HearId5Tables.curve(it) },
    )
    private val wsw = WswAgent(4, agentRng())
    private val arms = HashMap<Int, List<List<SoundcoreFilter>>>()
    private val agents = HashMap<Int, SavageAgent>()

    /** The round the listener is on, 1 to [ROUNDS]. */
    public val round: Int get() = minOf(answered + 1, ROUNDS)

    /** True once the last round is answered. */
    public val finished: Boolean get() = answered >= ROUNDS

    private fun agentRng(): HearIdRng = HearIdRng(if (seed >= 0) seed.toLong() else random.nextInt().toLong() and 0xFFFFFFFFL)

    init {
        for (g in 0..3) {
            arms[g] = bases[g]
            agents[g] = SavageAgent(3, agentRng())
        }
        if (profile != null) restore(profile)
    }

    private fun restore(profile: HearId5Profile) {
        val t = profile.wsw
        if (t.size == 40) {
            wsw.winner = t[0]
            wsw.last1 = t[1]
            wsw.last2 = t[2]
            wsw.round = t[3]
            wsw.counter = t[4]
            wsw.total = t[5]
            wsw.complete = t[6] != 0
            for (i in 0 until 16) {
                wsw.n[i / 4][i % 4] = t[8 + i]
                wsw.w[i / 4][i % 4] = t[24 + i]
            }
            wsw.refresh()
        }
        if (winner1 !in 0..3 || profile.groupArms.size != 3) return
        if (level >= 2 && winner1 in 1..3) {
            arms[winner1] = refined(winner1, winner2, profile.groupArms)
            // The library's code for the middle family's third curve from the fourth test on builds its agent without the seed (`_refresh_PEQ_Actions_level3`), so that
            // agent draws from a random generator whatever the seed is. Kept, so a seeded run is not the library's there.
            val unseeded = level >= 3 && winner1 == 2 && winner2 == 2
            agents[winner1] = SavageAgent(3, if (unseeded) HearIdRng(random.nextInt().toLong() and 0xFFFFFFFFL) else agentRng())
        }
        // The library loads a saved family's counts only into an agent that holds the same curves (`Dueling_Agent::load_state_from_json`), in the saved order; the
        // refined curves of a later test are not the saved ones, so from the third test on the family starts again.
        val now = arms.getValue(winner1)
        if (!profile.groupArms.all { saved -> now.any { HearId5Tables.matches(it, saved) } }) return
        arms[winner1] = profile.groupArms
        val g = profile.group
        if (g.size == 3 + 27) {
            val agent = agents.getValue(winner1)
            agent.done = g[0] != 0
            agent.best = g[1]
            agent.round = g[2]
            for (i in 0 until 9) {
                agent.n[i / 3][i % 3] = g[3 + i]
                agent.w[i / 3][i % 3] = g[12 + i]
                agent.mask[i / 3][i % 3] = g[21 + i]
            }
            for (i in 0 until 3) for (j in 0 until 3) agent.p[i][j] = agent.w[i][j].toDouble() / agent.n[i][j].toDouble()
            agent.bounds()
        }
    }

    /**
     * The curves of family [g] from the third test on: the one the last test chose ([arm]) with two finer ones of the family
     * (`_refresh_PEQ_Actions_level2` for the third test, `_level3` from the fourth, which also keeps the curves of the last test's family).
     */
    private fun refined(g: Int, arm: Int, previous: List<List<SoundcoreFilter>>): List<List<SoundcoreFilter>> {
        val prefix = listOf("", "LFP", "MFP", "HFP")[g]
        val base = if (level >= 3) previous[arm.coerceIn(0, 2)] else bases[g][arm.coerceIn(0, 2)]
        val extra = if (level >= 3) listOf("2" to "3", "4" to "6", "5" to "7")[arm.coerceIn(0, 2)] else listOf("2" to "3", "2" to "6", "3" to "7")[arm.coerceIn(0, 2)]
        return listOf(base, HearId5Tables.curve(prefix + extra.first), HearId5Tables.curve(prefix + extra.second))
    }

    private fun indexIn(list: List<List<SoundcoreFilter>>, curve: List<SoundcoreFilter>): Int = list.indexOfFirst { HearId5Tables.matches(it, curve) }

    private fun familyArms() = arms.getValue(currentGroup)
    private fun familyAgent() = agents.getValue(currentGroup)

    /** The pair of this stage before the order is drawn (`take_action`); a stage keeps the left curve of the stage before where the library does. */
    private fun action(): Pair<List<SoundcoreFilter>, List<SoundcoreFilter>> {
        when (stage) {
            1 -> {
                left = HearId5Tables.FLAT
                right = families[1]
            }
            2 -> {
                if (streak[0] > 0) {
                    streak[0] = 0
                    left = families[1]
                }
                right = families[2]
            }
            3 -> {
                if (streak[1] > 0) {
                    streak[1] = 0
                    left = families[2]
                }
                right = families[3]
            }
            4 -> {
                val (a, b) = familyAgent().selectArms()
                left = familyArms()[a]
                right = familyArms()[b]
            }
            5 -> {
                left = HearId5Tables.FLAT
                val winner = familyArms()[familyAgent().bordaWinner()]
                right = if (HearId5Tables.matches(winner, HearId5Tables.FLAT)) HearId5Tables.HARMAN else winner
            }
            6 -> {
                val (a, b) = wsw.selectArms()
                left = families[a]
                right = families[b]
            }
            7 -> {
                val (a, b) = if (winner1 == 0) familyAgent().selectArms() else familyAgent().selectArmsThompson()
                left = familyArms()[a]
                right = familyArms()[b]
            }
            else -> {
                left = HearId5Tables.FLAT
                right = HearId5Tables.HARMAN
            }
        }
        return left to right
    }

    /** The round's pair in the order the listener hears them: the stage's pair, or its two curves swapped on a coin. */
    public fun next(): HearId5Pair {
        val (l, r) = action()
        swapped = random.nextBoolean()
        return if (swapped) HearId5Pair(r, l) else HearId5Pair(l, r)
    }

    /** The listener's answer for the pair [next] gave. */
    public fun answer(choice: HearId5Choice) {
        // The library works with the stage's own left and right, not with the order they were heard in.
        val leftWon = if (swapped) choice == HearId5Choice.SECOND else choice == HearId5Choice.FIRST
        val reward = when (choice) {
            HearId5Choice.SAME -> 0.5
            else -> if (leftWon) 0.0 else 1.0
        }
        update(reward)
        answered++
        if (done) {
            tests++
            if (stage == 5) {
                result = action().second
                current = result!!
            }
        }
    }

    private fun duel(update: (Int, Int, Boolean) -> Unit, list: List<List<SoundcoreFilter>>, reward: Double) {
        val l = indexIn(list, left)
        val r = indexIn(list, right)
        when {
            reward < 0.5 -> update(l, r, false)
            reward > 0.5 -> update(r, l, false)
            else -> update(l, r, true)
        }
    }

    private fun update(reward: Double) {
        count++
        when (stage) {
            1, 2, 3 -> {
                val s = stage - 1
                counts[s]++
                if (s < 2) streak[s] = if (reward > 0.5) streak[s] + 1 else 0
                duel({ i, j, tie -> wsw.update(i, j, tie) }, families, reward)
                stage++
                if (stage == 4) {
                    winner1 = indexIn(families, families[wsw.bordaWinner()])
                    currentGroup = winner1
                }
            }
            4 -> {
                counts[3]++
                duel({ i, j, tie -> familyAgent().update(i, j, tie) }, familyArms(), reward)
                if (counts[3] > 2) {
                    winner2 = indexIn(familyArms(), familyArms()[familyAgent().bordaWinner()])
                    stage = 5
                }
            }
            6 -> {
                counts[4]++
                duel({ i, j, tie -> wsw.update(i, j, tie) }, families, reward)
                if (counts[4] > 2) {
                    stage = 7
                    winner1 = indexIn(families, families[wsw.bordaWinner()])
                    currentGroup = winner1
                }
            }
            7 -> {
                counts[5]++
                duel({ i, j, tie -> familyAgent().update(i, j, tie) }, familyArms(), reward)
                if (counts[5] > 2) {
                    stage = 5
                    winner2 = indexIn(familyArms(), familyArms()[familyAgent().bordaWinner()])
                }
            }
        }
        if (stage == 5) {
            done = true
            levelUpdate()
        }
    }

    private fun levelUpdate() {
        val up = if (level == 0) true else wsw.round > 0 && 1.5 < familyAgent().borda().max()
        if (up) level++
    }

    /** The curve to keep, or null before the last answer. */
    public fun result(): List<SoundcoreFilter>? = if (finished) result else null

    /** The curve the listener had before this test, which the result is compared with. */
    public fun before(): List<SoundcoreFilter> = last

    /** What a later test starts from, to be kept when the result is saved at [savedAt] (seconds since 1970). */
    public fun profile(savedAt: Long): HearId5Profile {
        val w = listOf(wsw.winner, wsw.last1, wsw.last2, wsw.round, wsw.counter, wsw.total, if (wsw.complete) 1 else 0, 0) +
            (0 until 16).map { wsw.n[it / 4][it % 4] } + (0 until 16).map { wsw.w[it / 4][it % 4] }
        val a = agents[winner1]
        val state = if (a == null) {
            emptyList()
        } else {
            listOf(if (a.done) 1 else 0, a.best, a.round) + (0 until 9).map { a.n[it / 3][it % 3] } + (0 until 9).map { a.w[it / 3][it % 3] } + (0 until 9).map { a.mask[it / 3][it % 3] }
        }
        return HearId5Profile(count, tests, level, current, last, savedAt, winner1, winner2, w, arms[winner1].orEmpty(), state)
    }

    public companion object {
        /** The rounds of a test: three between the families, three inside the winner and the result against the flat curve. */
        public const val ROUNDS: Int = 7
    }
}

/**
 * HearID 5 on the earbuds: which models the Soundcore app opens it for, and what it writes (`A3875HearId5PreferenceVM.sendEqDataToDevice` and its siblings, then
 * `Cmm2BtDeviceManager.O5`, `CmmBtCmdService.m6`, the `03 8A` of [SoundcoreNormalizedEqualizer]). A curve being tried goes with the HearID switch on and state 2, the one kept
 * with state 1 and the time the test ended, and leaving the test with state 3 and a single empty filter. Not tried on earbuds.
 */
public object SoundcoreHearId5 {
    /** The AeroFit 2 Pro, the Liberty 5 Pro pair, the AeroClip 2, the P42i, the Liberty Buds 2, the Q31i and the Space 2 Pro: the models whose Soundcore screens hold HearID 5 (`HearId5Utils`, `A3875HearId5PreferenceActivity`). */
    public val MODELS: Set<String> = setOf("A3875", "D1203", "D1204", "D1105", "D1205", "D1206", "D1404", "D1406")

    public const val TRIAL: Int = 2
    public const val KEPT: Int = 1
    public const val LEFT: Int = 3

    public fun supports(model: String?): Boolean = model in MODELS

    /** The position of the preset the earbuds hold, which every write passes on (`getEqDetails().getEqIndex()`); the custom position where the state has none. */
    internal fun position(model: String, state: SoundcoreState?): Int {
        if (state == null) return SoundcoreNormalizedEqualizer.CUSTOM
        if (model == "A3875") {
            val b = state.field("equalizer")
            if (b != null && b.size >= 2) return (b[0].toInt() and 0xFF) or ((b[1].toInt() and 0xFF) shl 8)
            return SoundcoreNormalizedEqualizer.CUSTOM
        }
        return SoundcoreNormalizedEqualizer.position(state) ?: SoundcoreNormalizedEqualizer.CUSTOM
    }

    /** The write of [curve] in [hearIdState] ([TRIAL], [KEPT] or [LEFT]), stamped [time] (seconds since 1970). */
    public fun write(model: String, state: SoundcoreState?, curve: List<SoundcoreFilter>, hearIdState: Int, time: Long): SoundcorePacket =
        SoundcorePacket(SoundcoreCommand.EQ_NORMALIZED, SoundcoreNormalizedEqualizer.body(position(model, state), true, hearIdState, time, curve))

    /** Leaving the test: state 3 with one empty filter, which gives the earbuds back their own equalizer. */
    public fun leave(model: String, state: SoundcoreState?, time: Long): SoundcorePacket =
        SoundcorePacket(
            SoundcoreCommand.EQ_NORMALIZED,
            SoundcoreNormalizedEqualizer.body(position(model, state), false, LEFT, time, listOf(SoundcoreFilter(0, 0f, 0f, 0f))),
        )
}
