package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.cambridge.CambridgeConnectSession
import io.github.omegadestroyer.pairfree.protocol.nothing.NothingEq
import io.github.omegadestroyer.pairfree.protocol.nothing.NothingFrame
import io.github.omegadestroyer.pairfree.protocol.nothing.NothingSession
import io.github.omegadestroyer.pairfree.protocol.onemore.OneMoreEq
import io.github.omegadestroyer.pairfree.protocol.onemore.OneMoreFrame
import io.github.omegadestroyer.pairfree.protocol.onemore.OneMoreSession
import io.github.omegadestroyer.pairfree.protocol.pixel.PixelSession
import io.github.omegadestroyer.pairfree.protocol.pixel.PixelValues
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyControl
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyEq
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungEq
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungModel
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungPacket
import io.github.omegadestroyer.pairfree.protocol.samsung.SamsungStatus
import io.github.omegadestroyer.pairfree.protocol.sennheiser.SennheiserSession
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The brands that put their equalizer through [BandEqTarget] (docs/DESIGN.md, Sound): each class says only what its earbuds have, as a [BandEq]: the bands
 * (any number: three filters, five named bands, whatever a QCY model reports), the range, the presets and the frames. What the earbuds report comes
 * through `report`, which turns a brand's own answer into a [BandEqReport]; the screen, the profiles and the opener are the same for all of them.
 */

/**
 * QCY earbuds and headphones (docs/qcy/PROTOCOL.md section 7): a curve of the user's own over the bands the earbuds reported, through the parametric EQ where
 * they answered for it, else the EQ characteristic. QCY's presets are curves its servers send, which PairFree does not have, so there are none; Stock is
 * every band at 0. The frames are the session's GATT messages, which the connection queues on the QCY link.
 */
class QcyBandEq(private val session: QcyControl, eq: QcyEq) : BandEq {
    /** QCY's presets that are curves on this model's own bands (from its control panel), by name. */
    private val curves: Map<String, List<Double>> = session.model?.eq?.presetGains.orEmpty().filterValues { it.size == eq.freqs.size }

    /**
     * QCY's flat curve for the model (its control panel's frequencies and Qs), where the earbuds answered for as many parametric bands. Null where the panel
     * gives no Q, as QCY's app then sends gains only.
     */
    private val bands: List<EqBand>? = session.model?.eq?.let { spec ->
        if (eq.qs == null || spec.defaultQs.size != spec.freqs.size || eq.freqs.size != spec.freqs.size) null
        else spec.freqs.indices.map { EqBand(spec.freqs[it], spec.defaultQs[it], 0.0) }
    }

    override val eqBandsHz: List<Int> = bands?.map { it.hz } ?: eq.freqs
    override val eqBaseBands: List<EqBand> = bands.orEmpty()
    override val eqWritesBands: Boolean = bands != null

    /** The parametric write carries each band's frequency and Q; the plain equalizer characteristic carries gains only. */
    override val eqTuning: EqTuning? = bands?.let { EqTuning() }

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? =
        session.eqCustom(gains.map { it.roundToInt() }, tune)

    override val eqRangeDb: Int = eq.maxDb
    /** ... and the ones with bands of their own (QCY's parametric presets), which go as the parametric EQ and are drawn on those bands. */
    private val own = session.model?.eq?.paramPresets.orEmpty().filter { it.name !in curves }

    override val eqPresetNames: List<String> = curves.keys.toList() + own.map { it.name }
    override val eqPresetGains: Map<String, List<Double>> = curves
    override val eqPresetBands: Map<String, List<EqBand>> = own.associate { p -> p.name to p.bands.map { EqBand(it.hz, it.q, it.gainDb) } }
    override val eqHasStock: Boolean = true
    override val eqReport: BandEqReport? = null

    /** A preset goes to the earbuds as the curve it is, through the same write as the user's own curve (whole dB, within the model's range). */
    override fun eqPresetFrames(name: String): List<ByteArray>? =
        session.eqPreset(name) ?: curves[name]?.let { c -> session.eqCustom(c.map { it.roundToInt().coerceIn(-eqRangeDb, eqRangeDb) }) }
    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = session.eqCustom(gains)

    /** What [eq] says the earbuds hold; null while they hold one of QCY's presets, whose curve is unknown, or another band set. */
    fun report(eq: QcyEq): BandEqReport? {
        if (!eq.custom) return null
        if (bands == null) return eq.gains.takeIf { eq.freqs == eqBandsHz }?.let { BandEqReport(null, it) }
        val qs = eq.qs?.takeIf { it.size == bands.size } ?: return null
        // A preset with bands of its own reads back as those bands: not a curve of the user's.
        if (own.any { p -> p.bands.map { it.hz } == eq.freqs.take(p.bands.size) && p.bands.size == eq.freqs.size }) return null
        return BandEqReport(null, eq.gains, tune = eq.freqs.indices.map { EqBandTune(eq.freqs[it], qs[it]) })
    }
}

/**
 * 1MORE earbuds and headphones (docs/1more/PROTOCOL.md section 4): the preset sounds the model lists, which the earbuds apply themselves, and on the models
 * with one the custom EQ, from -3 to 3 dB a band. The frames carry sequence numbers; the connection queues them on the 1MORE link.
 */
class OneMoreBandEq(private val session: OneMoreSession) : BandEq {
    private val keys: List<String> = session.model?.eqPresets.orEmpty()
    override val eqBandsHz: List<Int> = session.model?.eqBands?.hz.orEmpty()
    override val eqRangeDb: Int = OneMoreSession.EQ_RANGE
    override val eqPresetNames: List<String> = keys.map { NAMES[it] ?: it }
    override val eqPresetOnlyBandsHz: List<Int> = DEFAULT_HZ
    override val eqReport: BandEqReport? = null
    override val eqBaseBands: List<EqBand> = session.model?.eqBands?.let { b -> b.hz.indices.map { EqBand(b.hz[it], b.q[it] / 100.0, 0.0) } }.orEmpty()

    /** The write carries each band's frequency and Q. */
    override val eqTuning: EqTuning? = EqTuning().takeIf { session.model?.eqBands != null }

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? =
        session.eqCustom(gains.map { it.roundToInt() }, tune)?.map(OneMoreFrame::bytes)

    override fun eqPresetFrames(name: String): List<ByteArray>? =
        keys.firstOrNull { (NAMES[it] ?: it) == name }?.let { session.eqPreset(it) }?.map(OneMoreFrame::bytes)

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = session.eqCustom(gains)?.map(OneMoreFrame::bytes)

    /** What [eq] says the earbuds hold: their custom curve, or the preset they apply. */
    fun report(eq: OneMoreEq): BandEqReport? {
        if (eq.custom) return BandEqReport(null, eq.gains ?: return null, tune = eq.tune)
        val name = eq.preset ?: return null
        return BandEqReport(NAMES[name] ?: name, null)
    }

    companion object {
        /** The preset sounds as 1MORE's app names them in English; "loud" is its Voice Enhancement. */
        val NAMES = mapOf(
            "studio" to "Studio", "bass_reducer" to "Bass reducer", "bass_booster" to "Bass booster", "acoustic" to "Acoustic",
            "luca" to "Sound by Luca", "classical" to "Classical", "podcast" to "Podcast", "deep" to "Deep", "electronic" to "Electronic",
            "hiphop" to "Hip-hop", "lounge" to "Lounge", "pop" to "Pop", "loud" to "Voice enhancement",
            // 1MORE Life's older preset list (eq_content), sent as its index.
            "default" to "Default", "bass_reducer_1" to "Bass reducer 1", "bass_reducer_2" to "Bass reducer 2", "bass_booster_1" to "Bass booster 1",
            "bass_booster_2" to "Bass booster 2", "acoustic_1" to "Acoustic 1", "acoustic_2" to "Acoustic 2", "classical_1" to "Classical 1",
            "classical_2" to "Classical 2", "vocal_booster" to "Vocal booster", "deep_1" to "Deep 1", "deep_2" to "Deep 2", "electronic_1" to "Electronic 1",
            "electronic_2" to "Electronic 2", "hiphop_1" to "Hip-Hop 1", "hiphop_2" to "Hip-Hop 2", "lounge_1" to "Lounge 1", "lounge_2" to "Lounge 2",
            "pop_1" to "Pop 1", "pop_2" to "Pop 2",
        )

        /** For the profile lists of a model with presets only: 1MORE's usual bands. */
        val DEFAULT_HZ = listOf(69, 282, 682, 1234, 2013, 3107, 4641, 6794, 9815, 14053)
    }
}

/**
 * Nothing and CMF earbuds and headphones (docs/nothing/PROTOCOL.md section 5): the presets the model has, which the earbuds apply themselves, and where
 * the model has one the custom EQ Nothing X calls simple: three filters (bass, mid and treble) from -6 to 6 dB. The frames carry sequence numbers; the
 * connection queues them on the Nothing link.
 */
class NothingBandEq(private val session: NothingSession) : BandEq {
    override val eqBandsHz: List<Int> = session.simpleEqFilters?.let { listOf(it.lowHz, it.peakHz, it.highHz).map(Double::roundToInt) }.orEmpty()
    override val eqRangeDb: Int = NothingSession.SIMPLE_EQ_RANGE
    override val eqPresetNames: List<String> = session.eqPresets.map { NAMES.getValue(it) }
    override val eqPresetOnlyBandsHz: List<Int> = listOf(DEFAULT_LOW, DEFAULT_PEAK, DEFAULT_HIGH)
    override val eqReport: BandEqReport? = null

    override fun eqPresetFrames(name: String): List<ByteArray>? =
        NAMES.entries.firstOrNull { it.value == name }?.key?.let { session.eqPreset(it) }?.map(NothingFrame::bytes)

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = session.eqCustom(gains)?.map(NothingFrame::bytes)

    /** The filters' gains are floats on the wire, so half steps go through. */
    override val eqGainStepDb: Double = 0.5

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = session.eqCustomDb(gains)?.map(NothingFrame::bytes)

    /** What [eq] says the earbuds hold: their custom curve, or the preset they apply. */
    fun report(eq: NothingEq): BandEqReport? {
        if (eq.custom) return BandEqReport(null, eq.gains ?: return null, eq.gainsDb)
        return BandEqReport(NAMES[eq.preset ?: return null] ?: return null, null)
    }

    companion object {
        /** The presets as Nothing X names them. */
        val NAMES = linkedMapOf("balanced" to "Balanced", "bass" to "More bass", "treble" to "More treble", "voice" to "Voice")

        // Nothing X's defaults (IOTProductDevice.FREQ_*), for a model whose table has none.
        const val DEFAULT_LOW = 140
        const val DEFAULT_PEAK = 980
        const val DEFAULT_HIGH = 6900
    }
}

/**
 * The Pixel Buds Pro, Pro 2 and 2a (docs/pixel/PROTOCOL.md section 6): five bands, low bass to upper treble, from -6 to 6 dB, and Google's six presets,
 * which the app writes as curves like any other; the curve the user saved on the earbuds shows as Last saved where they hold one. Google's sliders move in half
 * steps; the screen's in whole ones, so a curve set in Google's app shows rounded until it is changed here. The frames are the session's messages as bytes.
 */
class PixelBandEq(private val session: PixelSession) : BandEq {
    private val presets: List<Pair<String, List<Float>>> =
        PixelValues.EQ_PRESETS.map { it.name to it.gains } + listOfNotNull(session.savedEq?.let { LAST_SAVED to it })

    /** The bands are named, not given in Hz: the number only orders them. */
    override val eqBandsHz: List<Int> = PixelValues.EQ_BANDS.indices.map { it + 1 }
    override val eqBandLabels: List<String> = PixelValues.EQ_BANDS
    override val eqRangeDb: Int = PixelValues.EQ_RANGE_DB
    override val eqPresetNames: List<String> = presets.map { it.first }
    override val eqPresetGains: Map<String, List<Double>> = presets.associate { (name, gains) -> name to gains.map(Float::toDouble) }
    override val eqReport: BandEqReport? = null

    override fun eqPresetFrames(name: String): List<ByteArray>? =
        presets.firstOrNull { it.first == name }?.let { (_, gains) -> session.eqWrite(gains)?.map { it.bytes } }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = session.eqWrite(gains.map { it.toFloat() })?.map { it.bytes }

    /** Google's own sliders move in half steps, and the earbuds take them. */
    override val eqGainStepDb: Double = 0.5

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = session.eqWrite(gains.map { it.toFloat() })?.map { it.bytes }

    /** What [gains] say the earbuds hold: a preset's name where one matches, and the gains in half dB. */
    fun report(gains: List<Float>): BandEqReport {
        val match = presets.firstOrNull { (_, p) -> p.zip(gains).all { (a, b) -> abs(a - b) < SAME_DB } }
        return BandEqReport(match?.first, gains.map { it.roundToInt() }, gains.map { (it * 2).roundToInt() / 2.0 })
    }

    /** True when the earbuds' saved curve is among the presets as Last saved. */
    val hasSaved: Boolean = session.savedEq != null

    companion object {
        /** Google's name for the curve the user saved on the earbuds. */
        const val LAST_SAVED = "Last saved"
        const val SAME_DB = 0.01f
    }
}

/**
 * Galaxy Buds (docs/samsung/PROTOCOL.md section 6): Normal or one of five presets, which the earbuds apply themselves, and on models that take one a nine-band
 * custom curve. The earbuds report which they hold, but not the custom curve, and forget the curve when they power off; so this phone keeps the curve it
 * last sent and sends it again once per connection ([SamsungBandEq.report]'s `custom`). Where the earbuds reported every preset's curve ([curves], the
 * Buds4 family) the presets are drawn.
 */
class SamsungBandEq(private val model: SamsungModel, private val curves: List<List<Int>> = emptyList()) : BandEq {
    override val eqBandsHz: List<Int> = if (SamsungEq.hasCustom(model)) SamsungEq.CUSTOM_BANDS_HZ else emptyList()
    override val eqRangeDb: Int = SamsungEq.CUSTOM_RANGE
    private val keys = listOf(SamsungEq.NORMAL) + SamsungEq.PRESETS
    override val eqPresetNames: List<String> = keys.map { NAMES.getValue(it) }
    override val eqPresetOnlyBandsHz: List<Int> = SamsungEq.CUSTOM_BANDS_HZ
    override val eqReport: BandEqReport? = null

    /** The galaxy buds forget a custom curve, so the Sound tab says so; the earbuds say which preset or that a custom curve is held, not its values. */
    override val eqReportsCustom: Boolean = false

    private val drawn = curves.size > SamsungEq.PRESETS.size && curves.all { it.size == SamsungEq.CUSTOM_BANDS_HZ.size }

    /** By equalizer number: Normal, then the presets, as the earbuds' curves come. */
    override val eqPresetGains: Map<String, List<Double>> =
        if (!drawn) emptyMap() else eqPresetNames.mapIndexedNotNull { i, n -> curves.getOrNull(i)?.let { n to it.map(Int::toDouble) } }.toMap()

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        val key = NAMES.entries.firstOrNull { it.value == name }?.key ?: return null
        return listOf(SamsungEq.preset(model, key)).map { SamsungPacket.build(it.id, it.payload, model.legacy) }
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? =
        SamsungEq.custom(model, gains)?.map { SamsungPacket.build(it.id, it.payload, model.legacy) }

    /** The preset [status] says the earbuds hold, or the custom curve (whose values stay what this phone last sent, [current]); null while it does not say. */
    fun report(status: SamsungStatus, current: List<Double>): Pair<BandEqReport, Boolean>? = when (val key = SamsungEq.reported(status)) {
        null -> null
        SamsungEq.CUSTOM -> BandEqReport(null, null, current) to true
        else -> BandEqReport(NAMES.getValue(key), null, current) to false
    }

    companion object {
        /** The presets as Samsung's app names them. */
        val NAMES = linkedMapOf(
            SamsungEq.NORMAL to "Normal",
            "bass_boost" to "Bass boost",
            "soft" to "Soft",
            "dynamic" to "Dynamic",
            "clear" to "Clear",
            "treble_boost" to "Treble boost",
        )
    }
}

/**
 * Melomania Connect's equalizer (docs/cambridge/PROTOCOL.md section 9): Qualcomm's music processing user set, whose bands the earbuds report (frequency and
 * gain, in tenths of a dB on the wire). The app's presets are band gains it writes to that set, so they are curves here, and so is the user's own. The range is
 * the app's: down to -9 dB, up to +3 dB, which the screen offers as it is (the layout's lowest and highest gain). The models whose curve the app does not let
 * the user edit (the X100) take presets only.
 */
class CambridgeBandEq(private val session: CambridgeConnectSession) : BandEq {
    private val presets: List<Pair<String, List<Double>>> = session.eqPresets
    override val eqBandsHz: List<Int> = session.eqBands?.map { it.first }.orEmpty()
    override val eqRangeDb: Int = maxOf(abs(session.eqMinDb), abs(session.eqMaxDb)).roundToInt()
    override val eqLowestDb: Int = kotlin.math.ceil(session.eqMinDb).toInt()
    override val eqHighestDb: Int = kotlin.math.floor(session.eqMaxDb).toInt()
    override val eqPresetNames: List<String> = presets.map { it.first }
    override val eqPresetGains: Map<String, List<Double>> = if (eqBandsHz.isEmpty()) emptyMap() else presets.toMap()
    override val eqReport: BandEqReport? = null

    override fun eqPresetFrames(name: String): List<ByteArray>? = presets.firstOrNull { it.first == name }?.let { session.eqCurve(it.second) }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = if (eqBandsHz.isEmpty()) null else session.eqCurve(gains.map(Int::toDouble))

    /** The gains travel in tenths of a dB, so half steps go through. */
    override val eqGainStepDb: Double = 0.5

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = if (eqBandsHz.isEmpty()) null else session.eqCurve(gains)

    /** What the earbuds hold now: the preset whose gains they have (to a twentieth of a dB), else the curve. */
    fun report(): BandEqReport? {
        val held = session.eqBands?.map { it.second } ?: return null
        val preset = presets.firstOrNull { (_, gains) -> gains.size == held.size && gains.indices.all { abs(gains[it] - held[it]) < 0.05 } }?.first
        return BandEqReport(preset, held.map { it.roundToInt() }, held.map { (it * 2).roundToInt() / 2.0 })
    }
}

/**
 * Sennheiser's equalizers (docs/sennheiser/PROTOCOL.md section 6): the five bands of the newer products (the earbuds hold the gains), the five-band shelf set the
 * app calculates, or the three knobs of the older firmware. Smart Control's presets are curves over those bands, so they are written like the user's own; the
 * range is the earbuds' own (user-eq-2) or the app's six dB, in half steps (the newest hold tenths).
 */
class SennheiserBandEq(private val session: io.github.omegadestroyer.pairfree.protocol.sennheiser.SennheiserEqSource) : BandEq {
    private val presets: List<Pair<String, List<Double>>> = session.eqPresets
    override val eqBandsHz: List<Int> = session.eqBandsHz
    override val eqRangeDb: Int = maxOf(abs(session.eqMinDb), abs(session.eqMaxDb)).roundToInt()
    override val eqPresetNames: List<String> = presets.map { it.first }
    override val eqPresetGains: Map<String, List<Double>> = if (eqBandsHz.isEmpty()) emptyMap() else presets.toMap()
    override val eqReport: BandEqReport? = null

    /** The IE 80S BT's app sets each band's filter frequency and Q itself (Q 0.707); those are the defaults, and the user may move them. The other products' filters are fixed by the app's calculation. */
    override val eqBaseBands: List<EqBand> = session.eqBaseBands
    override val eqTuning: EqTuning? = EqTuning(minQ = 0.25, maxQ = 8.0, qStep = 0.05).takeIf { eqBaseBands.isNotEmpty() }
    override val eqWritesBands: Boolean = true

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? = session.eqTunedCurve(gains, tune)

    override fun eqPresetFrames(name: String): List<ByteArray>? = presets.firstOrNull { it.first == name }?.let { session.eqCurve(it.second) }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = if (eqBandsHz.isEmpty()) null else session.eqCurve(gains.map(Int::toDouble))

    override val eqGainStepDb: Double = 0.5

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = if (eqBandsHz.isEmpty()) null else session.eqCurve(gains)

    /** What the earbuds hold: the preset whose gains they have (to a twentieth of a dB), else the curve. */
    fun report(): BandEqReport? {
        val held = session.eqGains ?: return null
        val preset = presets.firstOrNull { (_, gains) -> gains.size == held.size && gains.indices.all { abs(gains[it] - held[it]) < 0.05 } }?.first
        return BandEqReport(preset, held.map { it.roundToInt() }, held.map { (it * 2).roundToInt() / 2.0 })
    }
}

/**
 * Jabra's music equalizer (docs/jabra/PROTOCOL.md, Music EQ and presets): the bands the earbuds describe, each with a maximum of its own (the screen's range is
 * the largest and each band is held to its own maximum), written whole as the Sound+ app's native setter writes them. The six presets are the app's percentages of each band's maximum, applied as a curve.
 */
class JabraBandEq(private val session: io.github.omegadestroyer.pairfree.protocol.jabra.JabraEqSource) : BandEq {
    private val presets: List<Pair<String, List<Double>>> = session.eqPresets.map { (name, gains) -> (PRESET_NAMES[name] ?: name) to gains }
    override val eqBandsHz: List<Int> = session.eqBandsHz
    /** Each band's own maximum, as the app gives it (feature 7); the range is the largest, and a band is held to its own. */
    override val eqBandLimitsDb: List<Double>? = session.eqBandMaxDb.takeIf { it.size == session.eqBandsHz.size && it.isNotEmpty() }
    override val eqRangeDb: Int = eqBandLimitsDb?.let { kotlin.math.floor(it.max()).toInt() } ?: kotlin.math.floor(session.eqMaxDb).toInt()
    override val eqPresetNames: List<String> = presets.map { it.first }
    override val eqPresetGains: Map<String, List<Double>> = if (eqBandsHz.isEmpty()) emptyMap() else presets.toMap()
    override val eqReport: BandEqReport? = null

    /** Jabra's definitions give only ranges (20 Hz to 20 kHz, Q 0.25 to 8); the Gnp write carries each band's frequency and Q, the Qualcomm one gains only. */
    override val eqBaseBands: List<EqBand> = session.eqBaseBands
    override val eqTuning: EqTuning? = EqTuning(minQ = 0.25, maxQ = 8.0, qStep = 0.05).takeIf { eqBaseBands.isNotEmpty() }
    override val eqWritesBands: Boolean = true

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? = session.eqTunedCurve(gains, tune)

    override fun eqPresetFrames(name: String): List<ByteArray>? = presets.firstOrNull { it.first == name }?.let { session.eqCurve(it.second) }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = if (eqBandsHz.isEmpty()) null else session.eqCurve(gains.map(Int::toDouble))

    /** The wire holds sixtieths of a dB, so half steps go through. */
    override val eqGainStepDb: Double = 0.5

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? = if (eqBandsHz.isEmpty()) null else session.eqCurve(gains)

    /** What the earbuds hold: the preset whose gains they have (to a twentieth of a dB), else the curve. */
    fun report(): BandEqReport? {
        val held = session.eqGains ?: return null
        val preset = presets.firstOrNull { (_, gains) -> gains.size == held.size && gains.indices.all { abs(gains[it] - held[it]) < 0.05 } }?.first
        return BandEqReport(preset, held.map { it.roundToInt() }, held.map { (it * 2).roundToInt() / 2.0 })
    }

    private companion object {
        val PRESET_NAMES = mapOf(
            "JABRA_DEFAULT" to "Jabra default", "VOICE" to "Voice", "BASS_BOOST" to "Bass boost",
            "TREBLE_BOOST" to "Treble boost", "SMOOTH" to "Smooth", "ENERGIZE" to "Energize",
        )
    }
}
