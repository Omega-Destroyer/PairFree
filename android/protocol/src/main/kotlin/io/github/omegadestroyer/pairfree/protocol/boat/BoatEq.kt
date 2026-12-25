package io.github.omegadestroyer.pairfree.protocol.boat

/**
 * The equalizer bands and presets of each family, as boAt Hearables 1.8.4 holds them (`EqRepository`, `toe`, `fi0`, `BluetrumFunctions`, `EqCacheUtil`; docs/boat/PROTOCOL.md
 * section 7). Presets are named in PairFree's words for the app's labels.
 */
public object BoatEq {
    public val SEVEN_HZ: List<Int> = listOf(60, 120, 250, 750, 2000, 5000, 15000)
    public val WUQI_HZ: List<Int> = listOf(100, 200, 400, 800, 1600, 3200, 6400, 12800)
    public val JIELI_HZ: List<Int> = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    public val BLUETRUM_HZ: List<Int> = listOf(31, 63, 160, 250, 400, 1000, 2000, 4000, 8000, 16000)

    /** A preset's gains; [code] is the number the write names it with. */
    public class Preset(public val name: String, public val gains: List<Int>, public val code: Int = 0)

    /** A BES preset by its number. */
    public class Indexed(public val name: String, public val index: Int)

    /** An Airoha preset: the curve written, gain and Q per band. */
    public class Curve(public val name: String, public val gains: List<Double>, public val q: List<Double>)

    private fun p(name: String, code: Int, vararg gains: Int) = Preset(name, gains.toList() + List(maxOf(0, 8 - gains.size)) { 0 }, code)

    private val flat = p("Default", 0, 0, 0, 0, 0, 0, 0, 0, 0)

    // WuQi earbuds: Default 0, Pop 1, Rock 2, Jazz 3, Classic 4.
    public val WUQI_ION: List<Preset> = listOf(
        flat, p("Pop", 1, -1, 1, 3, 3, -1, -1, -2, -3), p("Rock", 2, 3, 2, -1, -1, -4, -3, 2, 2), p("Jazz", 3, -8, -6, 2, 2, -1, 1, 2, 3), p("Classic", 4, -7, -6, -5, 0, 0, 1, 2, 3),
    )
    public val WUQI_ION_ANC: List<Preset> = listOf(
        flat, p("Pop", 1, -1, 1, 3, 3, -1, -1, -2, -3), p("Rock", 2, 3, 2, -3, -3, 0, 0, 4, 5), p("Jazz", 3, -8, -6, 2, 2, -1, 1, 2, 3), p("Classic", 4, -7, -6, -5, 0, 0, 1, 2, 3),
    )
    public val WUQI_DEFAULT: List<Preset> = WUQI_ION_ANC

    // WuQi headphones and neckbands: Default 0, Balanced 1, Pop 2, Rock 3, Jazz 4, Club 5.
    private val balanced = p("Balanced", 1, -5, -6, 0, 0, 0, 0, -2, 0)
    public val WUQI_150: List<Preset> = listOf(
        flat, balanced, p("Pop", 2, -1, 1, 3, 3, -1, -1, -2, -3), p("Rock", 3, 3, 2, -3, -3, 0, 0, 4, 5), p("Jazz", 4, -8, -6, 2, 2, -1, 1, 2, 3), p("Club", 5, -7, -6, -5, 0, 0, 1, 2, 3),
    )
    public val WUQI_TRINITY: List<Preset> = listOf(
        flat, balanced, p("Pop", 2, -1, 1, 3, 3, -1, -1, -2, -3), p("Rock", 3, 3, 2, -3, -3, 0, 0, 4, 5), p("Jazz", 4, -2, -1, 2, 2, -1, 1, 2, 3), p("Club", 5, -2, -1, 2, 2, -1, 2, 0, 3),
    )
    public val WUQI_255: List<Preset> = listOf(
        flat, p("Balanced", 1, -5, -6, 0, 0, 0, 0, -2, -2), p("Pop", 2, -1, 1, 3, 3, -1, -1, -2, -3), p("Rock", 3, 3, 2, -3, -3, 0, 0, 4, 5), p("Jazz", 4, -2, -1, 2, 2, -1, 1, 2, 3),
        p("Club", 5, -2, -1, 2, 2, -1, 2, 0, 0),
    )

    public val JIELI: List<Preset> = listOf(
        Preset("Default", List(10) { 0 }),
        Preset("Classic", listOf(0, 8, 8, 4, 0, 0, 0, 0, 2, 2)),
        Preset("Pop", listOf(3, 1, 0, -2, -4, -4, -2, 0, 1, 2)),
        Preset("Rock", listOf(-2, 0, 2, 4, -2, -2, 0, 0, 4, 4)),
        Preset("Jazz", listOf(0, 0, 0, 4, 4, 4, 0, 2, 3, 4)),
        Preset("Country", listOf(-2, 0, 0, 2, 2, 0, 0, 0, 4, 4)),
    )

    private val bluetrumDefault = Preset("Default", List(10) { 0 })
    private val bluetrum = listOf(
        bluetrumDefault,
        Preset("Balanced", listOf(3, 1, 0, -2, -4, -4, -2, 0, 1, 2)),
        Preset("Pop", listOf(-2, 0, 2, 4, -2, -2, 0, 0, 4, 4)),
        Preset("Rock", listOf(0, 0, 0, 4, 4, 4, 0, 2, 3, 4)),
        Preset("Jazz", listOf(0, 6, 6, 4, 0, 0, 0, 0, 2, 2)),
        Preset("Club", listOf(-2, 0, 0, 2, 2, 0, 0, 0, 4, 4)),
    )

    /** Airdopes Clip and ProClip, which take a user's curve in their own narrower steps ([BLUETRUM_CLIPS]). */
    private val bluetrumClip = listOf(
        bluetrumDefault,
        Preset("Private Mode", listOf(3, 1, 0, -2, -4, -4, -2, 0, 1, 2)),
        Preset("Bass Boost", listOf(-2, 0, 0, 2, 2, 0, 0, 0, 4, 4)),
    )

    public val BLUETRUM_CLIPS: Set<String> = setOf("Airdopes Clip", "Airdopes ProClip")

    /** The Bluetrum presets of [model], as the app's `presetModeList` picks them by name; the order is the preset's number on the wire. */
    public fun bluetrumPresets(model: String?): List<Preset> = when (model) {
        in BLUETRUM_CLIPS -> bluetrumClip
        "Rockerz Plus 450 ANC", "Airdopes Prime 513 ANC" -> bluetrum.take(5)
        // the app's server lists no Rock for this one, and its screen numbers what is left in order
        "Airdopes Harry Potter" -> bluetrum.filter { it.name != "Rock" }
        else -> bluetrum
    }

    private fun c(name: String, gains: List<Double>, q: List<Double>) = Curve(name, gains, q)

    public val AIROHA: List<Curve> = listOf(
        c("Default", List(7) { 0.0 }, List(7) { 2.0 }),
        c("Balanced", listOf(-2.0, -1.0, 1.0, 1.0, 1.0, -2.0, -2.0), listOf(1.0, 4.0, 2.0, 1.5, 2.0, 0.8, 0.8)),
        c("Pop", listOf(0.0, 2.5, 2.5, 0.0, -4.5, -3.0, -3.0), listOf(1.0, 4.0, 2.0, 2.0, 2.0, 0.2, 0.2)),
        c("Rock", listOf(3.0, 2.5, -0.5, 3.0, -3.5, -3.0, -2.0), listOf(1.0, 4.0, 2.0, 1.5, 2.0, 0.8, 0.8)),
        c("Jazz", listOf(0.5, 1.5, 0.0, 0.0, 0.0, 2.0, 2.0), listOf(0.3, 0.3, 2.0, 1.5, 0.5, 0.3, 0.3)),
        c("Club", listOf(2.0, 3.0, 0.0, 0.0, 2.0, 2.0, 2.5), listOf(0.2, 3.0, 2.0, 1.5, 0.5, 0.3, 0.3)),
    )

    private fun named(vararg pairs: Pair<String, Int>) = pairs.map { Indexed(it.first, it.second) }

    private val bes = named("Default" to 1, "Balanced" to 2, "Rock" to 3, "Classic" to 4, "Pop" to 5, "Club" to 6)

    /** The BES preset numbers of [model]; a model the app has no table for gets the common one. */
    public fun besPresets(model: String?): List<Indexed> = when (model) {
        "Nirvana X TWS" -> named("Default" to 1, "Rock" to 3, "Jazz" to 5, "Classic" to 4, "Club" to 6)
        "Nirvana Ivy Pro" -> named("Luca" to 1, "Bass Boost" to 2, "Balanced" to 3, "Pop" to 4, "Podcast" to 5, "Club" to 6)
        "Airdopes Prime 413", "Airdopes Prime 511" -> named("Default" to 1, "Bass Boost" to 3, "Balanced" to 2, "Pop" to 4, "Classic" to 5, "Club" to 6)
        "Airdopes Prime 512" -> named("Default" to 1, "Pop" to 2, "Rock" to 3, "Jazz" to 4, "Club" to 5, "Balanced" to 6)
        "Airdopes Prime 800D", "Airdopes Prime Raga", "Airdopes Prime Supreme", "Airdopes Prime 300" ->
            named("Default" to 1, "Pop" to 2, "Rock" to 3, "Jazz" to 4, "Club" to 6, "Balanced" to 5)
        else -> bes
    }
}
