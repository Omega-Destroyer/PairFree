package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.EqBandTune

import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeqBand

/** One band of a JBL EQ: its filter type (1 peak, 0 low shelf, 2 high shelf; docs/jbl/PROTOCOL.md section 11), frequency, gain and Q. */
public data class JblEqBand(val type: Int, val hz: Float, val gainDb: Float, val q: Float)

/**
 * One of JBL's presets (data/jbl/eq_presets.json): its name, the category the earbuds report and are sent, the 41
 * command's preset number where JBL's file gives one, the left and right master gain, and the curve.
 */
public data class JblEqPreset(
    val name: String,
    val category: Int,
    val index: Int?,
    val leftGain: Float,
    val rightGain: Float,
    val bands: List<JblEqBand>,
)

/**
 * A model's EQ (devices.json eq): how JBL's app writes it ([path]), its presets, the custom curve's range in dB either
 * way, whether JBL's app reads the design EQ on connecting and computes the calibration from it.
 */
public data class JblEqSpec(
    val path: Path,
    val presets: List<JblEqPreset>,
    val rangeDb: Int,
    val readsDesign: Boolean,
    val calibrate: Boolean,
    /** Protocol 4 models whose EQ library is Airoha's: JBL's app also sends the curve as Airoha's PEQ. */
    val airohaLib: Boolean = false,
    /**
     * On firmware up to this version JBL's app writes a curve of the user's own at half its gains and doubles what the
     * earbuds report (TourOneM3Control's workaround); null on the other models.
     */
    val halveCustomUntil: String? = null,
    /** The sample rates Airoha's PEQ is worked out for on protocol 4's Airoha-library models (eqLibInfo.sampleRates). */
    val airohaRates: List<Int> = emptyList(),
    /**
     * True on the Airoha models whose control class in JBL's app writes the EQ through Airoha's EQSettings2 entry
     * (`AirohaEQControl.setEQSettings2`, `gi.c.G1`: LiveBuds3Control and the other classes that only call G1), not the
     * older EQSettings one (`F1`). There a curve of the user's own keeps EQSettings2.CUSTOMIZED_EQ (230) and the extra
     * data's payload id is -1 (EQSettings2 has no payload id; the SDK's copy leaves AirohaEQPayload.index at its
     * default), where the older entry sends 103 and 0 (docs/jbl/PROTOCOL.md section 11.2).
     */
    val eqSettings2: Boolean = false,
) {
    /**
     * The command each model's control class sends (docs/jbl/PROTOCOL.md section 11): A2 ([A2], or [A2_Q10] with Q in
     * tenths), the older 41 transfer ([CMD41], and [CLUB], which picks presets with 40), Realtek's segments ([SEGMENT]),
     * protocol 4's EQ features ([P4]) or Airoha's PEQ ([AIROHA]).
     */
    public enum class Path { A2, A2_Q10, CMD41, CLUB, SEGMENT, P4, AIROHA }

    /** True for the paths PairFree writes: every one JBL's app has (docs/jbl/PROTOCOL.md section 11). */
    public val written: Boolean
        get() = true

    /**
     * True when PairFree reads back the EQ the earbuds hold. The older BES classes' reply names no preset (every write goes
     * as the user's preset index), so JBL's app keeps the choice on the phone, and so does PairFree. On Airoha's PEQ the session reads the group in use and its curve
     * a while after connecting (docs/jbl/PROTOCOL.md section 11.2).
     */
    public val reports: Boolean get() = path != Path.CMD41 && path != Path.CLUB
}

/**
 * An EQ as the earbuds report it or PairFree writes it (JBL's EQSettings2): the category (a preset's, 230 a curve of the
 * user's own, 202 the design EQ), the calibration, the sample rate in kHz, the left and right gain and the bands.
 */
public data class JblEqCurve(
    val category: Int,
    val calibration: Float,
    val sampleRate: Int,
    val leftGain: Float,
    val rightGain: Float,
    val bands: List<JblEqBand>,
)

/** JBL's EQ command A2 (EQCmd, docs/jbl/PROTOCOL.md section 11). */
public object JblEq {
    /** The frequencies of JBL's ten bands, for a curve of the user's own (pp.a's default list). */
    public val BANDS_HZ: List<Int> = listOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    private const val PERSONIFY_41 = 3

    /** The sample rate JBL's app writes when the product names none, in kHz. */
    public const val SAMPLE_RATE: Int = 48

    /** A read of [category]'s EQ: 01 and the category, with a one-byte length unlike the replies and writes. */
    public fun read(category: Int): JblPacket = JblPacket(JblCommand.EQ, byteArrayOf(JblEqWire.READ.toByte(), category.toByte()), wide = false)

    /** A write of [curve]; with [q10] the Q goes in tenths (the classes JBL's app marks QMultiply10EQ). */
    public fun write(curve: JblEqCurve, q10: Boolean): JblPacket {
        val out = ArrayList<Byte>(HEADER + curve.bands.size * BAND)
        out += (if (q10) JblEqWire.WRITE_Q10 else JblEqWire.WRITE).toByte()
        out += curve.category.toByte()
        out += float(curve.calibration)
        out += curve.sampleRate.toByte()
        out += float(curve.leftGain)
        out += float(curve.rightGain)
        out += curve.bands.size.toByte()
        for (b in curve.bands) {
            out += b.type.toByte()
            out += float(b.gainDb)
            out += float(b.hz)
            // Java's (byte) of the float: through an int, so 1.0 is 1 and 1.0 in tenths 10.
            out += (if (q10) b.q * Q_TENTHS else b.q).toInt().toByte()
        }
        return JblPacket(JblCommand.EQ, out.toByteArray())
    }

    /** A reply's EQ: the sub-command (02, or 04 with Q in tenths), the category, then as [write] lays it out. Null when cut short. */
    public fun parse(p: ByteArray): JblEqCurve? {
        if (p.size < 2) return null
        val sub = p[0].toInt() and 0xFF
        if (sub != JblEqWire.REPLY && sub != JblEqWire.REPLY_Q10) return null
        val category = p[1].toInt() and 0xFF
        if (p.size < HEADER) return null
        val count = p[HEADER - 1].toInt() and 0xFF
        if (p.size < HEADER + count * BAND) return null
        val bands = List(count) { i ->
            val at = HEADER + i * BAND
            val q = (p[at + 9].toInt() and 0xFF).toFloat()
            JblEqBand(p[at].toInt() and 0xFF, float(p, at + 5), float(p, at + 1), if (sub == JblEqWire.REPLY_Q10) q / Q_TENTHS else q)
        }
        return JblEqCurve(category, float(p, 2), p[6].toInt() and 0xFF, float(p, 7), float(p, 11), bands)
    }

    /**
     * The older BES classes' write (command 41, CmdGen.generateSetCustomEqCmd): a header, the payload in parts of 79 bytes
     * each led by its index, and the app's closing frame, all sent as they are. The payload: the preset index (4, the user's),
     * the category ([graphic] for a curve of the user's own, else 0, as BesEQControl maps a preset's), the calibration, the
     * sample rate, the two gains, the band count (four bytes), then per band its type (four bytes), gain, frequency and Q.
     */
    public fun write41(curve: JblEqCurve, graphic: Boolean, personify: Boolean = false): List<JblRaw> {
        val out = ArrayList<Byte>(HEADER_41 + curve.bands.size * BAND_41)
        out += JblEq41.USER_INDEX.toByte()
        // The category: 1 for a curve of the user's own, 3 for PersoniFi's (EnumEqCategory.PERSONIFY_EQ), else 0.
        out += (if (personify) PERSONIFY_41 else if (graphic) JblEq41.GRAPHIC else JblEq41.DESIGN).toByte()
        out += float(curve.calibration)
        out += curve.sampleRate.toByte()
        out += float(curve.leftGain)
        out += float(curve.rightGain)
        out += int(curve.bands.size)
        for (b in curve.bands) {
            out += int(b.type)
            out += float(b.gainDb)
            out += float(b.hz)
            out += float(b.q)
        }
        val payload = out.toByteArray()
        val parts = payload.toList().chunked(JblEq41.PART)
        return buildList {
            add(JblRaw(byteArrayOf(JblCommand.START.toByte(), JblEq41.WRITE.toByte(), payload.size.toByte(), parts.size.toByte())))
            parts.forEachIndexed { i, part -> add(JblRaw(byteArrayOf(i.toByte()) + part.toByteArray())) }
            add(JblRaw(byteArrayOf(JblCommand.START.toByte(), JblEq41.APP_FIN.toByte(), JblEq41.WRITE.toByte())))
        }
    }

    /** The older BES classes' read of [category] (0 the design EQ, 1 the user's curve): command 42 and the category. */
    public fun read41(category: Int): JblPacket = JblPacket.of(JblEq41.READ, category)

    /** The app's acknowledgement while the earbuds send an EQ in parts: AA 01, then 43 and 00 (success). */
    public fun ack41(): JblPacket = JblPacket.of(JblEq41.APP_ACK, JblEq41.REPLY, 0)

    /** Club One: pick [category]'s preset (command 40). */
    public fun preset40(category: Int): JblPacket = JblPacket.of(JblEq41.SET_PRESET, category)

    /**
     * The EQ the older BES classes send in parts, joined without the parts' index bytes (HandleParse.parseCustomEQ): the
     * preset index, the category (0 design, 1 the user's, 2 total, 3 PersoniFi), the sample rate, the two gains, the band
     * count (four bytes), then 16 bytes a band; no calibration. Null when cut short.
     */
    public fun parse41(data: ByteArray): Pair<Int, JblEqCurve>? {
        if (data.size < READ_HEADER_41) return null
        val count = int(data, 11)
        if (count > MAX_BANDS_41 || data.size < READ_HEADER_41 + count * BAND_41) return null
        val bands = List(count) { i ->
            val at = READ_HEADER_41 + i * BAND_41
            JblEqBand(int(data, at), float(data, at + 8), float(data, at + 4), float(data, at + 12))
        }
        return (data[1].toInt() and 0xFF) to JblEqCurve(JblEqWire.CUSTOM, 0f, data[2].toInt() and 0xFF, float(data, 3), float(data, 7), bands)
    }

    /** Protocol 4's EQ query: which EQ to report (255 the one in use), one byte each. */
    public fun p4Query(category: Int): JblP4Packet = JblP4Packet.set(JblP4.FEATURE_EQ_INFO_QUERY to byteArrayOf(category.toByte()))

    /**
     * Protocol 4's EQ info (EQInfoFeature): the category (193 for a curve of the user's own), whether it is kept (1, as
     * JBL's EQ card sends it), the band count, the calibration, the sample rate (four bytes), the left and right gain,
     * then per band its type, frequency, gain and Q, every number four bytes, low first.
     */
    public fun p4Write(curve: JblEqCurve, keep: Boolean = true): JblP4Packet = JblP4Packet.set(JblP4.FEATURE_EQ_INFO to p4Info(curve, keep))

    /**
     * Protocol 4's write on the models whose EQ library is Airoha's (General4Control with eqLibInfo platform airoha):
     * the EQ info and, in the same set, the curve as Airoha's PEQ worked out for [rates] (feature 0E7F,
     * AirohaEQSerialize.serializePEQ). JBL's app sends every band of these as type 2 (Airoha's peak). Null when
     * Airoha's library refuses the curve.
     */
    public fun p4WriteAiroha(curve: JblEqCurve, rates: List<Int>): JblP4Packet? {
        val peaks = curve.copy(bands = curve.bands.map { it.copy(type = AIROHA_PEAK) })
        val serialized = airohaCurve(peaks, rates) ?: return null
        val n = serialized.size
        return JblP4Packet.set(
            JblP4.FEATURE_EQ_INFO to p4Info(peaks),
            JblP4.FEATURE_EQ_CURVE to byteArrayOf(n.toByte(), (n shr 8).toByte()) + serialized,
        )
    }

    /**
     * AirohaEQSerialize.serializePEQ, type 0: the coefficients (type 0, a two-byte length, the rate count and three
     * zero bytes, then per rate its id, a zero, the short count and the shorts, all low byte first) and the peak (type 3,
     * length 8, the response's peak in hundredths of a dB twice). Rates go in the order 44.1, 48, 88.2, 96 kHz.
     */
    internal fun airohaCurve(curve: JblEqCurve, rates: List<Int>): ByteArray? {
        if (curve.bands.isEmpty()) return null
        val bands = curve.bands.map { AirohaPeqBand(it.hz.toDouble(), it.gainDb.toDouble(), it.q.toDouble()) }
        val master = curve.leftGain.toDouble()
        val coef = ArrayList<Byte>()
        coef += listOf(rates.size.toByte(), 0, 0, 0)
        for ((hz, id) in AIROHA_RATES) {
            if (hz !in rates) continue
            val shorts = AirohaPeq.coefficients(hz.toDouble(), bands, master, AirohaPeq.Library.SERIALIZE).shorts ?: return null
            coef += listOf(id.toByte(), 0, shorts.size.toByte(), (shorts.size shr 8).toByte())
            for (v in shorts) coef += listOf(v.toByte(), (v.toInt() shr 8).toByte())
        }
        val peak = (AirohaPeq.peakDb(bands, master, AirohaPeq.Library.SERIALIZE) * 100.0).toInt()
        return byteArrayOf(0, coef.size.toByte(), (coef.size shr 8).toByte()) + coef.toByteArray() +
            byteArrayOf(3, 8, 0) + int(peak).toByteArray() + int(peak).toByteArray()
    }

    /** Protocol 4's EQ info value, as [p4Write] lays it out. */
    private fun p4Info(curve: JblEqCurve, keep: Boolean = true): ByteArray {
        val out = ArrayList<Byte>(P4_HEADER + curve.bands.size * P4_BAND)
        out += (if (curve.category == JblEqWire.CUSTOM) JblP4.EQ_CUSTOM else curve.category).toByte()
        out += (if (keep) 1 else 0).toByte()
        out += curve.bands.size.toByte()
        out += float(curve.calibration)
        out += int(curve.sampleRate)
        out += float(curve.leftGain)
        out += float(curve.rightGain)
        for (b in curve.bands) {
            out += b.type.toByte()
            out += float(b.hz)
            out += float(b.gainDb)
            out += float(b.q)
        }
        return out.toByteArray()
    }

    /** Protocol 4's EQ info as [p4Write] lays it out; 193 reads as 230, as JBL's app reads it. Null when cut short. */
    public fun p4Parse(v: ByteArray): JblEqCurve? {
        if (v.size < P4_HEADER) return null
        val count = v[2].toInt() and 0xFF
        if (v.size < P4_HEADER + count * P4_BAND) return null
        val category = (v[0].toInt() and 0xFF).let { if (it == JblP4.EQ_CUSTOM) JblEqWire.CUSTOM else it }
        val bands = List(count) { i ->
            val at = P4_HEADER + i * P4_BAND
            JblEqBand(v[at].toInt() and 0xFF, float(v, at + 1), float(v, at + 5), float(v, at + 9))
        }
        return JblEqCurve(category, float(v, 3), int(v, 7), float(v, 11), float(v, 15), bands)
    }

    /** A curve of the user's own: JBL's ten peak bands at Q 1 with [gains] in dB (band type 2 on Airoha's chips). */
    public fun custom(gains: List<Float>, airoha: Boolean = false, tune: List<EqBandTune>? = null): List<JblEqBand> =
        BANDS_HZ.mapIndexed { i, hz ->
            val band = tune?.getOrNull(i)
            JblEqBand(if (airoha) AIROHA_PEAK else PEAK, (band?.hz ?: hz).toFloat(), gains.getOrElse(i) { 0f }, band?.q?.toFloat() ?: 1f)
        }

    /** Four bytes, low first. */
    private fun float(v: Float): List<Byte> {
        val bits = v.toRawBits()
        return listOf(bits.toByte(), (bits shr 8).toByte(), (bits shr 16).toByte(), (bits shr 24).toByte())
    }

    private fun int(v: Int): List<Byte> = listOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    private fun int(p: ByteArray, at: Int): Int =
        (p[at].toInt() and 0xFF) or ((p[at + 1].toInt() and 0xFF) shl 8) or ((p[at + 2].toInt() and 0xFF) shl 16) or ((p[at + 3].toInt() and 0xFF) shl 24)

    private fun float(p: ByteArray, at: Int): Float = Float.fromBits(int(p, at))

    /** The sub-command, category, calibration, sample rate, two gains and band count; then ten bytes a band. */
    private const val HEADER = 16
    private const val BAND = 10
    private const val Q_TENTHS = 10f

    /** The 41 payload before the bands, and a band; the reply has no calibration, and JBL's app drops one of more than 15 bands. */
    private const val HEADER_41 = 19
    private const val READ_HEADER_41 = 15
    private const val BAND_41 = 16
    private const val MAX_BANDS_41 = 15

    /** Protocol 4: the category, kept, band count, calibration, sample rate and two gains; then 13 bytes a band. */
    private const val P4_HEADER = 19
    private const val P4_BAND = 13
    internal const val PEAK = 1
    private const val AIROHA_PEAK = 2

    /** Airoha's rate ids (libpeq Rate) by sample rate. */
    private val AIROHA_RATES = listOf(44100 to 1, 48000 to 2, 88200 to 5, 96000 to 6)
}
