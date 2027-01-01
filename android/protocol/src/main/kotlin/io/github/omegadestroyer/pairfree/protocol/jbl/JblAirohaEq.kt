package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeqBand
import kotlin.math.floor

/**
 * Airoha's PEQ on JBL's Airoha models (docs/jbl/PROTOCOL.md section 11.2), the way Airoha's SDK in JBL's app writes
 * it (AirohaPEQControl and AirohaPEQControl1568, AirohaPeqMgr.UpdateAndSavePeqData and its stages): a sync of the curve
 * to the firmware, the coefficients applied at once, then the curve, its extra data, its peak and the coefficients
 * written to their NV keys, the PEQ subset brought up to date, and the curve's group picked. On earbuds every write is
 * relayed to the other earbud first. Each step waits for the earbuds' answer to the one before; a step that fails
 * ends it, as the SDK's manager does.
 *
 * The AB155x keeps JBL's presets on the earbuds and picks them by group; a curve of the user's own goes to custom slot
 * 2 (category 103). The other chips take every curve, presets too, into custom slot 0. [CUSTOM] is the older
 * EQSettings entry's category for a curve of the user's own; the models written through EQSettings2 (see
 * [UiFields]) pass 230 (EQSettings2.CUSTOMIZED_EQ) and payload id -1 instead.
 */
internal class JblAirohaEq private constructor(
    private val chip: RaceChip,
    private val earbuds: Boolean,
    private var nvdmVersion: Int?,
    private val category: Int,
    private val bands: List<JblEqBand>,
    private val masterDb: Float,
    private val library: AirohaPeq.Library = AirohaPeq.Library.PEQ,
    private val selectOnly: Boolean = false,
    private val strictReadPaths: Boolean = false,
    private val uiFields: UiFields = UiFields(),
) {
    /** One step: the command (built when its turn comes, since it may need what earlier steps read) and what to do with the answer. */
    private class Step(val relay: Boolean, val build: () -> RacePacket?, val answer: (RacePacket) -> Boolean)

    /** Airoha vendors may set a payload ID, a bitmask of rates, and their own rescale flag. */
    internal data class UiFields(
        val payloadId: Int = 0, val ratesMask: Int? = null, val autoRescale: Boolean = true,
        /** The extra data's sample-rate field where it is not the mask (Bragi's SDK apps write the rate itself, 44100). */
        val rateField: Int? = null,
        /** The curve has shelf bands: keep each band's type (2 peak, 3 low shelf, 4 high shelf) instead of writing peaks only. */
        val bandTypes: Boolean = false,
        /** The peak is written twice, eight bytes, in the sync and its NV key (Denon Headphones' AirohaPeqMgr). */
        val twicePeak: Boolean = false,
        /** The SDK's PeqBandInfo holds floats (Denon Headphones): the library gets their exact values and the NV hundredths are cut, not rounded. */
        val floatBands: Boolean = false,
    )

    private val steps = ArrayDeque<Step>()
    private var waiting: Step? = null
    private var partner: ByteArray? = null

    // What the reads found: the audio path's PEQ subset key, the subset's content and the records it lists.
    private var subsetKey = 0
    private var path = ByteArray(0)
    private var pathNamesSubset = false
    private var subset = ByteArray(0)
    private var records: List<Record> = emptyList()

    /** A verified stream and its group table, before saving the current or the first custom slot. */
    data class Path(
        val key: Int,
        val bytes: ByteArray,
        val subsetKey: Int,
        val subset: ByteArray,
        val coefficientKey: Int,
        val sourceGroup: Int,
        val group: Int,
    ) {
        val createsGroup: Boolean get() = sourceGroup != group
    }

    fun customPath(category: Int): Path? {
        if (category !in CUSTOM_FIRST..CUSTOM_FIRST + 3 ||
            !done || !strictReadPaths || !pathNamesSubset || runningIndex !in 1..records.size
        ) return null
        val keys = subsetCoefficientKeys() ?: return null
        val coefficient = coefBase + JblRace.PEQ_CUSTOM_OFFSET + (category - CUSTOM_FIRST)
        val record = records[runningIndex - 1]
        val target = when {
            record.custom && record.category == category && keys.count { it == coefficient } == 1 -> runningIndex
            category == CUSTOM_FIRST && coefficient !in keys && records.size < 255 -> records.size + 1
            else -> return null
        }
        return Path(audioPathKey, path.copyOf(), subsetKey, subset.copyOf(), coefficient, runningIndex, target)
    }

    private fun subsetCoefficientKeys(): List<Int>? {
        if (subset.size < 2 || u16(subset, 0) != records.size) return null
        val keys = mutableListOf<Int>()
        var at = 2
        repeat(records.size) {
            val count = u16(subset, at)
            val end = at + 2 + count * 4
            if (count == 0 || end > subset.size) return null
            repeat(count) { keys.add(u16(subset, at + 4 + it * 4)) }
            at = end
        }
        return keys.takeIf { at == subset.size }
    }

    /** Firmware group index by category, after an actual subset read. */
    val presetGroups: Map<Int, Int>
        get() = records.mapIndexedNotNull { index, record ->
            if (record.custom) null else record.category to (index + 1)
        }.toMap()

    /** Firmware group index by custom category, after an actual subset read. */
    val customGroups: Map<Int, Int>
        get() = records.mapIndexedNotNull { index, record ->
            if (record.custom) record.category to (index + 1) else null
        }.toMap()

    /** One group the PEQ subset lists: its coefficient NV key, custom or not, its slot and the category it stands for. */
    private class Record(val coefKey: Int, val custom: Boolean, val offset: Int, val category: Int)

    /** Every command this write has sent, which [JblSession.allowed] lets through although some are never sent otherwise. */
    val sent: MutableSet<RacePacket> = mutableSetOf()

    /** What [readBack] found the earbuds hold: the category of the running group and, for a custom one, its enabled bands. */
    internal class Held(val category: Int, val custom: Boolean, val bands: List<JblEqBand>, val masterDb: Float = 0f)

    /** Set by a [readBack] once its steps have been answered. */
    var held: Held? = null
        private set

    private var reading = false
    private var readsExt = false
    private var runningIndex = 0

    /** True once every step has been answered. */
    var done: Boolean = false
        private set

    /** True when a step failed or could not be built; nothing more is sent. */
    var failed: Boolean = false
        private set

    private val v3: Boolean get() = chip == RaceChip.AB158X || (chip == RaceChip.AB1568 && (nvdmVersion ?: 0) > 1)
    private val audioPathKey: Int get() = if (v3) JblRace.PEQ_AUDIO_PATH_V3 else JblRace.PEQ_AUDIO_PATH
    private val coefBase: Int get() = if (v3) JblRace.PEQ_COEF_BASE_V3 else JblRace.PEQ_COEF_BASE
    private val groupBase: Int get() = if (v3) JblRace.PEQ_GROUP_BASE_V3 else JblRace.PEQ_GROUP_BASE

    /** The Airoha category: JBL's preset numbers 0 to 99 move up one, as the SDK's adapter moves them; the rest stay. */
    private val airohaCategory: Int = when {
        category in 0 until 100 -> category + 1
        category < 0 -> 0
        else -> category
    }

    /** The SDK's band data (PeqBandInfo): bandwidth = frequency / Q in single precision; the 1568 control enables only the first band of category 1. */
    private class UiBand(
        val enable: Boolean, val hz: Float, val gain: Float, val bw: Float, val type: Int = 2, private val exact: Boolean = false,
    ) {
        val q: Float = hz / bw
        /** The library's band: its third value is the bandwidth for [AirohaPeq.Library.PEQ] and the Q itself for [AirohaPeq.Library.SERIALIZE]. */
        fun native(library: AirohaPeq.Library): AirohaPeqBand {
            fun wide(v: Float): Double = if (exact) v.toDouble() else v.toString().toDouble()
            return AirohaPeqBand(
                wide(hz), wide(gain), wide(if (library == AirohaPeq.Library.PEQ) bw else q), lowShelf = type == 3, highShelf = type == 4,
            )
        }
    }

    private val uiBands: List<UiBand> = List(UI_BANDS) { i ->
        val b = bands.getOrNull(i)
        if (b == null) {
            UiBand(false, 0f, 0f, 0f)
        } else {
            UiBand(chip == RaceChip.AB155X || airohaCategory != 1 || i == 0, b.hz, b.gainDb, b.hz / b.q, if (uiFields.bandTypes) b.type else 2, uiFields.floatBands)
        }
    }

    private val enabled: List<AirohaPeqBand> get() = uiBands.filter { it.enable }.map { it.native(library) }

    private fun rates(): List<Pair<Int, Double>> {
        val mask = uiFields.ratesMask
        if (mask != null) return ALL_RATES.filter { (id, _) -> (mask and (1 shl id)) != 0 }
        return if (chip == RaceChip.AB158X) ALL_RATES else ALL_RATES.take(2)
    }

    /** The coefficient blocks (CoefParamStruct): the rate's id, the count of shorts, the shorts, all low byte first; null when the library refuses the curve. */
    private fun coefBlocks(): List<ByteArray>? = rates().map { (id, fs) ->
        val r = AirohaPeq.coefficients(fs, enabled, masterDb.toDouble(), library)
        val shorts = r.shorts ?: return null
        val out = ByteArray(4 + shorts.size * 2)
        out[0] = id.toByte()
        out[1] = (id shr 8).toByte()
        out[2] = shorts.size.toByte()
        out[3] = (shorts.size shr 8).toByte()
        shorts.forEachIndexed { i, s ->
            out[4 + 2 * i] = s.toByte()
            out[5 + 2 * i] = (s.toInt() shr 8).toByte()
        }
        out
    }

    /** PeqUiDataStru: the rescale flag, the rescale value (0), then ten bands of 18 bytes. */
    private fun uiData(): ByteArray {
        val out = ArrayList<Byte>(5 + UI_BANDS * 18)
        out += (if (uiFields.autoRescale) 1 else 0).toByte()
        out += listOf(0, 0, 0, 0)
        for (b in uiBands) {
            out += (if (b.enable) 1 else 0).toByte()
            out += b.type.toByte()
            for (v in listOf(b.hz, b.gain, b.bw, b.q)) out += int(if (uiFields.floatBands) (v * 100f).toInt() else javaRound(v * 100f)).toList()
        }
        return out.toByteArray()
    }

    /** PeqUiExtDataStru: category, payload id, sample-rate field, band count and master gain in hundredths. */
    private fun uiExtData(): ByteArray =
        int(airohaCategory) + int(uiFields.payloadId) + int(uiFields.rateField ?: uiFields.ratesMask ?: 48000) +
            byteArrayOf(bands.size.toByte(), (bands.size shr 8).toByte()) + int((masterDb.toDouble() * 100.0).toInt())

    private val peak100: Int by lazy { (AirohaPeq.peakDb(enabled, masterDb.toDouble(), library) * 100.0).toInt() }

    private fun peakBytes(): ByteArray = if (uiFields.twicePeak) int(peak100) + int(peak100) else int(peak100)

    private fun nvWrite(key: Int, data: ByteArray): RacePacket = RacePacket(JblRace.NV_WRITE, byteArrayOf(key.toByte(), (key shr 8).toByte()) + data)

    private fun nvRead(key: Int): RacePacket = RacePacket.nvRead(key, JblRace.PEQ_READ_LENGTH)

    private fun ok(p: RacePacket): Boolean = p.status == 0

    /** A write to both earbuds where there are two: relayed first, then to the one PairFree talks to, as addSave*StagesToQueue order them. */
    private fun both(build: () -> RacePacket?, answer: (RacePacket) -> Boolean = ::ok) {
        if (earbuds) steps += Step(true, build, answer)
        steps += Step(false, build, answer)
    }

    /** A preset the earbuds hold, picked by its group: always on the AB155x, and on any chip for a write that only [selectOnly] picks (Skullcandy's presets). */
    private val presetOnEarbuds: Boolean get() = (chip == RaceChip.AB155X || selectOnly) && airohaCategory in 1..100

    private fun plan(): Boolean {
        val coefs = if (selectOnly) emptyList() else (coefBlocks() ?: return false)
        if (chip == RaceChip.AB1568 && nvdmVersion == null) {
            steps += Step(false, { nvRead(JblRace.NV_NVDM_VERSION) }) { p ->
                nvdmVersion = p.data.firstOrNull()?.toInt()?.and(0xFF) ?: 0
                true
            }
        }
        if (presetOnEarbuds) {
            readPath(0)
            pickGroup { records.indexOfFirst { it.category == airohaCategory } + 1 }
            return true
        }
        val offset = if (chip == RaceChip.AB155X) airohaCategory - CUSTOM_FIRST else 0
        if (offset !in 0..3) return false
        val coefKey: () -> Int = { coefBase + JblRace.PEQ_CUSTOM_OFFSET + offset }
        steps += Step(false, { RacePacket(JblRace.PEQ_REALTIME, byteArrayOf(0) + realtime(coefs)) }, ::ok)
        if (earbuds) {
            steps += Step(false, { RacePacket(JblRace.RELAY_DST) }) { p ->
                val d = p.payload
                partner = (0 until d.size - 1 step 2).map { d.copyOfRange(it, it + 2) }.firstOrNull { (it[0].toInt() and 0xFF) == JblRace.PEQ_PARTNER_DST }
                partner != null
            }
        }
        both({ nvWrite(JblRace.PEQ_UI_DATA + offset, uiData()) })
        both({ nvWrite(JblRace.PEQ_UI_EXT + offset, uiExtData()) })
        both({ nvWrite(JblRace.PEQ_UI_PEAK + offset, peakBytes()) })
        readPath(coefKey())
        both({ nvWrite(coefKey(), realtime(coefs)) })
        both({ nvWrite(subsetKey, updatedSubset(coefKey())) })
        both({ RacePacket(JblRace.PEQ_SAVE_STATUS, byteArrayOf(0, coefKey().toByte(), (coefKey() shr 8).toByte())) })
        readPath(coefKey())
        pickGroup {
            val i = records.indexOfFirst { it.custom && it.offset == offset }
            if (i >= 0) i + 1 else records.size + 1
        }
        return true
    }

    /** The coefficient blocks as the save and the real-time update take them: the block count, 00 00, then the blocks. */
    private fun realtime(coefs: List<ByteArray>): ByteArray =
        byteArrayOf(coefs.size.toByte(), (coefs.size shr 8).toByte(), 0, 0) + coefs.reduce { a, b -> a + b }

    /**
     * PeqStageReadAudiPath and PeqStageReadPeqSubset: which NV key holds the PEQ subset, and what it lists; an empty
     * subset counts as one group for [coefKey], the key the coefficients go to.
     */
    private fun readPath(coefKey: Int) {
        steps += Step(false, { nvRead(audioPathKey) }) { p ->
            val d = p.data
            path = d
            pathNamesSubset = false
            subsetKey = groupBase
            if (strictReadPaths && (d.size < 2 || d.all { it.toInt() == 0 })) return@Step false
            if (d.any { it.toInt() != 0 } && d.size >= 2) {
                val count = u16(d, 0)
                for (i in 0 until count) {
                    val at = i * 4
                    if (at + 5 < d.size && u16(d, at + 2) == 0) {
                        subsetKey = u16(d, at + 4)
                        pathNamesSubset = true
                        break
                    }
                }
            }
            !strictReadPaths || subsetKey in groupBase until coefBase
        }
        steps += Step(false, { nvRead(subsetKey) }) { p ->
            val d = p.data
            if (strictReadPaths && (d.size < 2 || d.all { it.toInt() == 0 })) return@Step false
            subset = if (d.any { it.toInt() != 0 }) d else byteArrayOf(1, 0, 1, 0, 0, 0) + key(coefKey)
            records = records(subset)
            true
        }
    }

    private fun pickGroup(index: () -> Int) {
        steps += Step(false, {
            val i = index()
            if (i <= 0) null else RacePacket.of(JblRace.MMI_SET, 0, 0, i)
        }, ::ok)
        steps += Step(false, { RacePacket.mmiGet(0) }, ::ok)
    }

    /** MgrPeqData's records, as AirohaPeqMgr.getPeqDefaultGroupNum reads the subset: a count, then each group's entries. */
    private fun records(c: ByteArray): List<Record> {
        if (c.size < 2) return emptyList()
        val count = u16(c, 0)
        var at = 2
        val out = ArrayList<Record>()
        repeat(count) {
            if (at + 5 >= c.size) return out
            val n = u16(c, at)
            val key = u16(c, at + 4)
            val custom = key - coefBase - JblRace.PEQ_CUSTOM_OFFSET
            out += if (custom in 0..3) Record(key, true, custom, custom + CUSTOM_FIRST) else Record(key, false, 0, out.size + 1)
            at += n * 4 + 2
        }
        return out
    }

    /** PeqStageUpdatePeqSubset: the subset as read, with one more group for [coefKey] unless its hex already appears. */
    private fun updatedSubset(coefKey: Int): ByteArray {
        if (hex(subset).contains(hex(key(coefKey)))) return subset
        val c = subset.copyOf()
        val n = u16(c, 0) + 1
        c[0] = n.toByte()
        c[1] = (n shr 8).toByte()
        return c + byteArrayOf(1, 0, 0, 0) + key(coefKey)
    }

    /**
     * The read of what the earbuds hold, as AirohaPeqMgr reads it (PeqStageReadAudiPath, ReadPeqSubset, GetPeqGrpIdx and, for a custom group, LoadUiData): the PEQ subset's
     * groups, which one runs (the module read 0901 for module 0 answers its 1-based index), and for a custom group the band data its NV key holds
     * (PeqUiDataStru: five header bytes, then ten bands of 18 bytes: enable, type, and the frequency, gain, bandwidth and Q as hundredths).
     */
    private fun planRead() {
        if (chip == RaceChip.AB1568 && nvdmVersion == null) {
            steps += Step(false, { nvRead(JblRace.NV_NVDM_VERSION) }) { p ->
                nvdmVersion = p.data.firstOrNull()?.toInt()?.and(0xFF) ?: 0
                true
            }
        }
        readPath(0)
        steps += Step(false, { RacePacket.mmiGet(0) }) { p ->
            if (p.status != 0) return@Step false
            runningIndex = p.data.firstOrNull()?.toInt()?.and(0xFF) ?: 0
            val r = records.getOrNull(runningIndex - 1) ?: return@Step false
            if (!r.custom) {
                held = Held(r.category, false, emptyList())
            } else {
                steps += Step(false, { nvRead(JblRace.PEQ_UI_DATA + r.offset) }) { q ->
                    val out = uiBandsOf(q.data)
                    held = Held(r.category, true, out)
                    // The extra data (PeqStageLoadUiExtData, EF10 plus the slot): the category the curve was written under (a preset on the chips that keep every curve in slot 0),
                    // the payload id, the sample rate, the band count and the master gain in hundredths of a dB.
                    if (readsExt) steps += Step(false, { nvRead(JblRace.PEQ_UI_EXT + r.offset) }) { e ->
                        uiExtOf(e.data)?.let { (category, gain) -> held = Held(category, true, out, gain) }
                        true
                    }
                    true
                }
            }
            true
        }
    }

    /** The first frames: the sync of the curve with the firmware (no answer awaited) and the first step. */
    fun start(): List<RacePacket> {
        val first = advance() ?: return emptyList()
        if (reading) return listOf(first).onEach { sent += it }
        if (presetOnEarbuds) return listOf(first).onEach { sent += it }
        val sync = RacePacket(JblRace.PEQ_SYNC_UI, uiData() + peakBytes())
        return listOf(sync, first).onEach { sent += it }
    }

    /**
     * Takes [p] if it is the answer the current step waits for: true when taken, with the next command (if any) in
     * [next]. An answer taken is this write's alone; the session leaves it at that.
     */
    fun receive(p: RacePacket, next: (RacePacket) -> Unit): Boolean {
        val step = waiting ?: return false
        val answer = if (step.relay) {
            relayAnswer(p) ?: return false
        } else {
            // PeqStage.handleRespOrInd takes any frame that carries the step's id (the earbuds answer some steps with an
            // indication), as the gesture and assistant flows here already do.
            if (p.type == JblRace.TYPE_COMMAND || p.type == JblRace.TYPE_COMMAND_NO_RESPONSE || p.id != pendingId) return false
            p
        }
        waiting = null
        if (!step.answer(answer)) {
            failed = true
            return true
        }
        advance()?.let {
            sent += it
            next(it)
        }
        return true
    }

    private var pendingId = 0

    private fun advance(): RacePacket? {
        while (true) {
            val step = steps.removeFirstOrNull() ?: run {
                done = true
                return null
            }
            val cmd = step.build() ?: run {
                failed = true
                return null
            }
            waiting = step
            if (!step.relay) {
                pendingId = cmd.id
                return cmd
            }
            val dst = partner ?: run {
                failed = true
                return null
            }
            pendingId = JblRace.RELAY
            return RacePacket(JblRace.RELAY, dst + cmd.bytes())
        }
    }

    /** A relayed answer: an indication of 0D01 whose payload is the destination, then the other earbud's own frame. */
    private fun relayAnswer(p: RacePacket): RacePacket? {
        if (p.type != JblRace.TYPE_INDICATION || p.id != JblRace.RELAY || p.payload.size < 8) return null
        val raw = p.payload.copyOfRange(2, p.payload.size)
        val n = u16(raw, 2)
        if (raw.size < 4 + n || n < 2) return null
        return RacePacket(u16(raw, 4), raw.copyOfRange(6, 4 + n), raw[1].toInt() and 0xFF)
    }

    private fun u16(d: ByteArray, at: Int): Int = (d[at].toInt() and 0xFF) or ((d[at + 1].toInt() and 0xFF) shl 8)
    private fun key(k: Int): ByteArray = byteArrayOf(k.toByte(), (k shr 8).toByte())
    private fun int(v: Int): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
    private fun hex(b: ByteArray): String = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /** Java's Math.round(float): floor(x + 0.5) in single precision, NaN 0. */
    private fun javaRound(v: Float): Int = if (v.isNaN()) 0 else floor(v + 0.5f).toInt()

    companion object {
        private const val UI_BANDS = 10
        private const val UI_EXT_SIZE = 18
        private const val UI_EXT_GAIN_AT = 14
        private const val CUSTOM_FIRST = 101

        /**
         * The custom category of JBL's older Airoha entry (EqCatIndex.CUSTOM_EQ, the EQSettings path). JBL's app writes
         * EQSettings2's CUSTOMIZED_EQ, 230, on the models whose control class calls G1; see [JblEqSpec.eqSettings2].
         */
        const val CUSTOM = 103

        private const val RATE_441 = 1
        private const val RATE_48 = 2
        private const val RATE_882 = 5
        private const val RATE_96 = 6
        private val ALL_RATES = listOf(RATE_441 to 44100.0, RATE_48 to 48000.0, RATE_882 to 88200.0, RATE_96 to 96000.0)

        /** The enabled bands of a curve's UI data key (PeqUiDataStru). */
        fun uiBandsOf(d: ByteArray): List<JblEqBand> {
            val out = ArrayList<JblEqBand>()
            var at = 5
            while (at + 18 <= d.size) {
                if (d[at].toInt() == 1) out += JblEqBand(d[at + 1].toInt() and 0xFF, i32(d, at + 2) / 100f, i32(d, at + 6) / 100f, i32(d, at + 14) / 100f)
                at += 18
            }
            return out
        }

        /** The category and the master gain in dB of a curve's extra data key; null when it is too short. */
        fun uiExtOf(d: ByteArray): Pair<Int, Float>? = if (d.size < UI_EXT_SIZE) null else i32(d, 0) to i32(d, UI_EXT_GAIN_AT) / 100f

        private fun i32(d: ByteArray, at: Int): Int =
            (d[at].toInt() and 0xFF) or ((d[at + 1].toInt() and 0xFF) shl 8) or ((d[at + 2].toInt() and 0xFF) shl 16) or ((d[at + 3].toInt() and 0xFF) shl 24)

        /**
         * The write of [bands] under JBL's [category] with the master gain [masterDb] (the curve's left gain) on [chip];
         * [earbuds] relays every write to the other earbud. Null when Airoha's library refuses the curve.
         */
        /** The read of what the earbuds hold, for [chip]; see [planRead]. */
        fun readBack(
            chip: RaceChip, earbuds: Boolean, nvdmVersion: Int?, library: AirohaPeq.Library = AirohaPeq.Library.SERIALIZE,
            strictReadPaths: Boolean = false, readExt: Boolean = false,
        ): JblAirohaEq {
            val w = JblAirohaEq(chip, earbuds, nvdmVersion, 0, emptyList(), 0f, library, false, strictReadPaths = strictReadPaths)
            w.reading = true
            w.readsExt = readExt
            w.planRead()
            return w
        }

        fun of(
            chip: RaceChip, earbuds: Boolean, nvdmVersion: Int?, category: Int, bands: List<JblEqBand>, masterDb: Float,
            library: AirohaPeq.Library = AirohaPeq.Library.PEQ, selectOnly: Boolean = false,
            uiFields: UiFields = UiFields(),
        ): JblAirohaEq? {
            val w = JblAirohaEq(chip, earbuds, nvdmVersion, category, bands, masterDb, library, selectOnly, uiFields = uiFields)
            return if (w.plan()) w else null
        }
    }
}
