package io.github.omegadestroyer.pairfree.protocol.teufel

import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeqBand
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** One band of the EQ pad curve: frequency (already truncated to an integer by the app's float arithmetic), gain and Q. */
public data class TeufelPadBand(val hz: Int, val gainDb: Float, val q: Float)

/** The result of mapping a point (0..1, 0..1) through the app's pad maths: master gain and three bands. */
public data class TeufelPadCurve(val masterDb: Float, val bands: List<TeufelPadBand>)

/**
 * The EQ Explorer pad ("PlayfulEqualizer", docs/teufel/PROTOCOL.md section 5), ported from the Teufel Go app's float
 * arithmetic (p7.r.d). Every operation is on Float and every integer conversion truncates toward zero, as in the app.
 */
public object TeufelPad {
    public fun curve(spec: TeufelPadSpec, x: Float, y: Float): TeufelPadCurve {
        val f1: Int = if (spec.piecewiseBass) {
            if (x < 0.5f) spec.bassMin + (2f * x * 100f).toInt()
            else 200 + ((x - 0.5f) * 2f * 50f).toInt()
        } else {
            spec.bassMin + (x * (spec.bassMax - spec.bassMin).toFloat()).toInt()
        }
        val f2: Int = 500 + (x * (spec.midMax - 500).toFloat()).toInt()
        val f3: Int = spec.trebleMin + if (x > 0.5f) ((spec.trebleMax - spec.trebleMin).toFloat() * ((x - 0.5f) / 0.5f)).toInt() else 0
        var g1 = 0f
        var g3 = 0f
        if (x <= 0.5f) g1 = 8f * (0.5f - x) else g3 = 8f * (x - 0.5f)
        val q2: Float
        val g2: Float
        if (y < 0.5f) {
            q2 = 0.25f + 0.45f * (y / 0.5f)
            g2 = 8f * (0.5f - y)
        } else {
            val d = y - 0.5f
            q2 = 0.25f + 0.45f * (1f - d / 0.5f)
            g2 = -d * 8f
        }
        if (!spec.independent) {
            g1 -= g2 * x
            g3 -= (1f - x) * g2
        }
        var master = spec.baseDb.toFloat()
        if (spec.headroom) {
            val v = when {
                g1 > 0f -> max(0f, sqrt(g1.pow(2) + max(g2, 0f).pow(2)) - 4f)
                g3 > 0f && g2 > 0f -> max(0f, sqrt(g3.pow(2) + g2.pow(2)) - 4f)
                g3 > 0f && spec.negativeHeadroom -> -max(0f, sqrt(g3.pow(2) + g2.pow(2)) - 4f)
                else -> 0f
            }
            master -= v
        }
        master -= maxOf(g1, g2, g3)
        return TeufelPadCurve(master, listOf(
            TeufelPadBand(f1, g1, 0.25f),
            TeufelPadBand(f2, g2, q2),
            TeufelPadBand(f3, g3, 0.25f),
        ))
    }

    public fun point(name: String): TeufelPadPoint? = TeufelTables.PAD_POINTS.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /**
     * The app snaps a point to its model's coefficient grid before choosing the asset: x' = (band1Hz - 50)/135 and
     * y' = (4 - band2Gain)/8, rounded to one decimal when it is not already a grid point. PairFree generates the blob
     * for the snapped point; for the named points, which lie on the grids, this is the point itself.
     */
    public fun snap(spec: TeufelPadSpec, curve: TeufelPadCurve): Pair<Float, Float> {
        val b1 = curve.bands[0]
        val b2 = curve.bands[1]
        val rawX = ((b1.hz - 50) / 135.0f)
        val rawY = ((4f - b2.gainDb) / 8f)
        return rounded(rawX) to rounded(rawY)
    }

    private fun rounded(v: Float): Float {
        val hundredths = kotlin.math.round(v * 100f).toInt()
        return if (hundredths % 10 == 0) (hundredths / 100f) else (kotlin.math.round(v * 10f).toInt() / 10f)
    }

    /** GAIA v3 command 42 payload (24 bytes): 03, master s16 BE, then 3 bands of 7 bytes. */
    public fun gaia3Payload(curve: TeufelPadCurve): ByteArray {
        val out = ByteArray(24)
        out[0] = 0x03.toByte() // the pad format's own group byte (GAIA3_TYPE_COMMAND is 0)
        TeufelCodec.putU16be(out, 1, (curve.masterDb * 60f).toInt() and 0xFFFF)
        var at = 3
        curve.bands.forEachIndexed { i, b ->
            out[at] = (0xA0 or (i + 1)).toByte()
            TeufelCodec.putU16be(out, at + 1, (b.hz * 3) and 0xFFFF)
            TeufelCodec.putU16be(out, at + 3, (b.gainDb * 60f).toInt() and 0xFFFF)
            TeufelCodec.putU16be(out, at + 5, (b.q * 4096f).toInt() and 0xFFFF)
            at += 7
        }
        return out
    }

    public fun gaia3Frames(curve: TeufelPadCurve): List<ByteArray> =
        listOf(TeufelCodec.gaia3(TeufelCommands.CUSTOM_EQ_SET, gaia3Payload(curve)))

    private fun freqId(band: Int) = 0x0100 or (band shl 4) or 1
    private fun gainId(band: Int) = 0x0100 or (band shl 4) or 2
    private fun qId(band: Int) = 0x0100 or (band shl 4) or 3

    /** The pairs of GAIA v1 command 021B: the seven pad parameters, then Q of bands 1 and 3 and the model's extras. */
    public fun gaia1GroupPairs(spec: TeufelPadSpec, curve: TeufelPadCurve): List<Pair<Int, Int>> {
        val b1 = curve.bands[0]
        val b2 = curve.bands[1]
        val b3 = curve.bands[2]
        val out = ArrayList<Pair<Int, Int>>()
        out += freqId(1) to (b1.hz * 3)
        out += gainId(1) to (b1.gainDb * 60f).toInt()
        out += gainId(2) to (b2.gainDb * 60f).toInt()
        out += freqId(2) to (b2.hz * 3)
        out += qId(2) to (b2.q * 4096f).toInt()
        out += freqId(3) to (b3.hz * 3)
        out += gainId(3) to (b3.gainDb * 60f).toInt()
        // The app's default extra parameters: Q of band 1 and band 3 at 0.25.
        out += qId(1) to (0.25f * 4096f).toInt()
        out += qId(3) to (0.25f * 4096f).toInt()
        // SUPREME IN's extra bands 4 and 5: gain, frequency, Q each, in that order.
        spec.extras.forEachIndexed { i, extra ->
            val band = 4 + i
            out += gainId(band) to (extra.gainDb.toFloat() * 60f).toInt()
            out += freqId(band) to (extra.hz * 3)
            out += qId(band) to (extra.q.toFloat() * 4096f).toInt()
        }
        return out
    }

    public fun gaia1GroupPayload(spec: TeufelPadSpec, curve: TeufelPadCurve): ByteArray {
        val pairs = gaia1GroupPairs(spec, curve)
        val out = ByteArray(2 + pairs.size * 4 + 2)
        TeufelCodec.putU16be(out, 0, pairs.size)
        var at = 2
        for ((id, value) in pairs) {
            TeufelCodec.putU16be(out, at, id)
            TeufelCodec.putU16be(out, at + 2, value and 0xFFFF)
            at += 4
        }
        return out
    }

    public fun gaia1MasterPayload(masterDb: Float): ByteArray {
        val out = ByteArray(5)
        TeufelCodec.putU16be(out, 0, 0x0101)
        TeufelCodec.putU16be(out, 2, (masterDb * 60f).toInt() and 0xFFFF)
        return out
    }

    /** GAIA v1 EQ write: SET_EQ_CONTROL 01, master parameter 0101, then the group of bands. */
    public fun gaia1Frames(spec: TeufelPadSpec, curve: TeufelPadCurve): List<ByteArray> = listOf(
        TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.SET_EQ_CONTROL, byteArrayOf(1)),
        TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.SET_USER_EQ_PARAMETER, gaia1MasterPayload(curve.masterDb)),
        TeufelCodec.gaia1(TeufelWire.VENDOR_QUALCOMM, TeufelCommands.SET_USER_EQ_GROUP_PARAMETER, gaia1GroupPayload(spec, curve)),
    )

    /** The 420-byte PEQ coefficient blob for [model] and [curve]: two 210-byte blocks (rate ids 1 and 2). */
    public fun raceBlob(model: TeufelModel, curve: TeufelPadCurve): ByteArray? {
        val bands = ArrayList<AirohaPeqBand>()
        model.tuning.forEach { bands += AirohaPeqBand(it.hz.toDouble(), it.gainDb, it.q) }
        curve.bands.forEach { bands += AirohaPeqBand(it.hz.toDouble(), it.gainDb.toDouble(), it.q.toDouble()) }
        // REAL BLUE TWS 2's asset was generated with the master 4 dB lower; its EF00 master is unchanged.
        val offset = if (model.name == "REAL BLUE TWS 2") -4.0 else 0.0
        val master = curve.masterDb.toDouble() + offset
        val r1 = AirohaPeq.coefficients(44100.0, bands, master, AirohaPeq.Library.SERIALIZE)
        val r2 = AirohaPeq.coefficients(48000.0, bands, master, AirohaPeq.Library.SERIALIZE)
        if (r1.code != 0 || r2.code != 0) return null
        val s1 = r1.shorts ?: return null
        val s2 = r2.shorts ?: return null
        val out = ByteArray(420)
        block(out, 0, 1, s1)
        block(out, 210, 2, s2)
        return out
    }

    private fun block(out: ByteArray, at: Int, id: Int, shorts: ShortArray) {
        TeufelCodec.putU16le(out, at, id)
        TeufelCodec.putU16le(out, at + 2, shorts.size)
        for (i in shorts.indices) {
            val v = shorts[i].toInt()
            out[at + 4 + i * 2] = (v and 0xFF).toByte()
            out[at + 4 + i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
    }

    /** AIRY SPORTS TWS 2's 20-byte EF10 init payload: key, 101, 2, 44100, 10 as int32 LE, then 0 as u16 LE. */
    public fun as2InitPayload(): ByteArray {
        val p = ByteArray(20)
        p[0] = 0x10; p[1] = 0xEF.toByte()
        TeufelCodec.putS32le(p, 2, 101)
        TeufelCodec.putS32le(p, 6, 2)
        TeufelCodec.putS32le(p, 10, 44100)
        TeufelCodec.putS32le(p, 14, 10)
        TeufelCodec.putU16le(p, 18, 0)
        return p
    }

    private fun relay(peerId: Int, inner: ByteArray): ByteArray {
        val payload = ByteArray(2 + inner.size)
        payload[0] = TeufelWire.RACE_PEER_TYPE.toByte()
        payload[1] = peerId.toByte()
        inner.copyInto(payload, 2)
        return TeufelCodec.race(TeufelCommands.RELAY_COMMAND, payload)
    }

    private fun nvReclaim(size: Int): ByteArray {
        val p = ByteArray(2)
        TeufelCodec.putU16le(p, 0, size)
        return TeufelCodec.race(TeufelCommands.RECLAIM_NV_KEY, p)
    }

    private fun nvWrite(key: Int, data: ByteArray): ByteArray {
        val p = ByteArray(2 + data.size)
        TeufelCodec.putU16le(p, 0, key)
        data.copyInto(p, 2)
        return TeufelCodec.race(TeufelCommands.SET_EQ, p)
    }

    /** One reclaim + write step, relayed to the other earbud first on TWS models when its id is known. */
    private fun stepFrames(model: TeufelModel, peerId: Int?, size: Int, write: ByteArray): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        val reclaim = nvReclaim(size)
        if (TeufelFeature.RELAY_TWS in model.features && peerId != null) {
            out += relay(peerId, reclaim)
            out += relay(peerId, write)
        }
        out += reclaim
        out += write
        return out
    }

    /** One reclaim + NV key write (0A01), relayed to the other earbud first on TWS models. */
    private fun step(model: TeufelModel, peerId: Int?, size: Int, key: Int, data: ByteArray): List<ByteArray> =
        stepFrames(model, peerId, size, nvWrite(key, data))

    /** EF00 data (185 bytes): 01, master x100 int32 LE, then 10 bands of 18 bytes each. */
    public fun raceEf00Data(model: TeufelModel, curve: TeufelPadCurve): ByteArray {
        val out = ByteArray(185)
        out[0] = 1
        TeufelCodec.putS32le(out, 1, (curve.masterDb * 100f).toInt())
        val all = ArrayList<TeufelPadBand>()
        model.tuning.forEach { all += TeufelPadBand(it.hz, it.gainDb.toFloat(), it.q.toFloat()) }
        all += curve.bands
        for (i in 0 until 10) {
            val at = 5 + i * 18
            if (i < all.size) {
                val b = all[i]
                out[at] = 1
                out[at + 1] = 2
                TeufelCodec.putS32le(out, at + 2, (b.hz * 100))
                TeufelCodec.putS32le(out, at + 6, (b.gainDb * 100f).toInt())
                TeufelCodec.putS32le(out, at + 10, ((b.hz.toFloat() / b.q) * 100f).toInt())
                TeufelCodec.putS32le(out, at + 14, (b.q * 100f).toInt())
            }
        }
        return out
    }

    /** The F234 subset payload after the key: fixed bytes per model (docs/teufel/settings.md, Sound step 6). */
    public fun f234Data(model: TeufelModel): ByteArray {
        val bytes: IntArray = when (model.name) {
            "AIRY TWS 2", "AIRY SPORTS TWS 2" -> intArrayOf(
                3, 0, 2, 0, 0, 0, 0x60, 0xF2, 1, 0, 0x7A, 0xF2, 1, 0, 1, 0, 0x7B, 0xF2, 1, 0, 0, 0, 0x7C, 0xF2,
            )
            "REAL BLUE NC 3" -> intArrayOf(
                2, 0, 1, 0, 0, 0, 0x60, 0xF2, 1, 0, 0, 0, 0x2C, 0xE4,
            )
            else -> intArrayOf(
                2, 0, 1, 0, 0, 0, 0x60, 0xF2, 1, 0, 0, 0, 0x7C, 0xF2,
            )
        }
        return ByteArray(bytes.size) { bytes[it].toByte() }
    }

    /**
     * The RACE EQ pad write (docs/teufel/settings.md, Sound): custom group, optional AIRY SPORTS TWS 2 init, the DSP
     * coefficient blob, then the NV write sequence. [peerId] is the other earbud's relay id when known.
     */
    public fun raceFrames(model: TeufelModel, curve: TeufelPadCurve, peerId: Int?): List<ByteArray>? {
        val blob = raceBlob(model, curve) ?: return null
        val out = ArrayList<ByteArray>()
        if (model.customGroup != 0) {
            out += TeufelCodec.race(TeufelCommands.SET_PARAMETER, byteArrayOf(0, 0, model.customGroup.toByte()))
        }
        if (TeufelFeature.EQ_AS2_INIT in model.features) {
            val p = as2InitPayload()
            if (TeufelFeature.RELAY_TWS in model.features && peerId != null) out += relay(peerId, TeufelCodec.race(TeufelCommands.SET_EQ, p))
            out += TeufelCodec.race(TeufelCommands.SET_EQ, p)
        }
        val dsp = ByteArray(5 + blob.size)
        dsp[0] = 0
        dsp[1] = 2
        blob.copyInto(dsp, 5)
        out += TeufelCodec.race(TeufelCommands.SET_EQ_DSP, dsp)
        val nc3 = model.name == "REAL BLUE NC 3"
        val blobKey = if (nc3) 0xE42C else 0xF27C
        val blobData = ByteArray(4 + blob.size)
        blobData[0] = 2
        blob.copyInto(blobData, 4)
        out += step(model, peerId, 424, blobKey, blobData)
        out += step(model, peerId, 185, 0xEF00, raceEf00Data(model, curve))
        val save = TeufelCodec.race(TeufelCommands.SAVE_STATUS_HOSTAUDIO_PEQ, byteArrayOf(0, blobKey.toByte(), (blobKey shr 8).toByte()))
        out += stepFrames(model, peerId, 6, save)
        out += step(model, peerId, 14, 0xF234, f234Data(model))
        return out
    }

    /** RACE read-back of EF00: 0A00 with key EF00 and length 1000. */
    public fun raceReadEf00Frame(): ByteArray = TeufelCodec.race(
        TeufelCommands.READ_NV_KEY,
        byteArrayOf(0x00, 0xEF.toByte(), 0xE8.toByte(), 0x03),
    )

    public data class RaceEqRead(val masterDb: Double, val bands: List<RaceEqBand>)
    public data class RaceEqBand(val hz: Double, val gainDb: Double, val q: Double)

    /** Parses the 0A00 EF00 reply as the app's J parser does: master at byte 3 (int32 LE /100), bands from byte 9 in 18-byte steps. */
    public fun parseRaceEf00(payload: ByteArray): RaceEqRead? {
        if (payload.size < 27) return null
        val master = TeufelCodec.s32le(payload, 3) / 100.0
        val bands = ArrayList<RaceEqBand>()
        var at = 9
        while (at + 18 <= payload.size) {
            val hz = TeufelCodec.s32le(payload, at) / 100.0
            val gain = TeufelCodec.s32le(payload, at + 4) / 100.0
            val q = TeufelCodec.s32le(payload, at + 12) / 100.0
            bands += RaceEqBand(hz, gain, q)
            at += 18
        }
        return RaceEqRead(master, bands)
    }

    /** P2's 3-band write frame: EE25 [band][gain x 10 signed byte]. */
    public fun p2WriteFrame(band: Int, gainDb: Double): ByteArray {
        val v = (gainDb * 10.0).toInt()
        return TeufelCodec.race(TeufelCommands.SET_EQ_PARAMETER_GAIN, byteArrayOf(band.toByte(), v.toByte()))
    }

    public fun p2ReadFrame(band: Int): ByteArray =
        TeufelCodec.race(TeufelCommands.GET_EQ_PARAMETER_GAIN, byteArrayOf(band.toByte()))
}
