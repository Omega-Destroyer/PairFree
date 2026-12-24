package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.BandEq
import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.EqBand
import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.EqTuning
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RaceChip
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import kotlin.math.roundToInt

/** Dell's Airoha PEQ paths use the same subset and UI data records as the shared SDK reader. */
internal class DellEq(private val isEarbud: Boolean, hiRes: Boolean = false) : BandEq {
    /** The sample rates a curve is computed for, by the SDK's rate ids: Dell Audio adds 88.2 and 96 kHz for the WL727 alone. */
    private val rates = if (hiRes) RATES + HI_RATES else RATES

    /** The same rates as the stored slot names them: one bit per id. */
    private val rateMask = rates.fold(0) { mask, (id, _) -> mask or (1 shl id) }

    /** A curve as sent: its gains and the frequency and Q of each band. */
    private class Curve(val gains: List<Double>, val tune: List<EqBandTune>)

    private var reader: JblAirohaEq? = null
    private var waiting: RacePacket? = null
    private var chip: RaceChip? = null
    private var nvdmVersion = 1
    private var presets: Map<Int, Int> = emptyMap()
    private val stagedCurves = LinkedHashMap<RacePacket, Curve>()
    private var pendingCurve: Pair<RacePacket, Curve>? = null
    private var appliedCurve: Pair<RacePacket, Curve>? = null
    private var saveTarget: Pair<Int, JblAirohaEq.Path>? = null
    private var firstCustom: JblAirohaEq.Path? = null
    val createsSlot: Boolean get() = saveTarget?.second?.createsGroup == true
    private var saving: DellEqSave? = null
    var saveStatus: String? = null
        private set

    val saveSlot: String?
        get() = saveTarget?.first?.let(NAMES::get)?.takeIf {
            supportsNoiseWrites && reader == null && saving == null &&
                appliedCurve != null && pendingCurve == null
        }

    val supportsNoiseWrites: Boolean get() = chip == RaceChip.AB1568 || chip == RaceChip.AB158X

    var next: RacePacket? = null
        private set

    override var eqReport: BandEqReport? = null
        private set

    override val eqPresetNames: List<String> get() = NAMES.filterKeys { it in presets }.values.toList()
    override val eqBandsHz: List<Int> get() = if (presets.isEmpty()) emptyList() else BANDS
    // The app's slider runs from -6 to +4 dB (Dell Audio 1.2.0, libapp closures 0x4f0ed0 and 0x4f12dc: ten steps, the slider's 6 is the flat line).
    override val eqRangeDb: Int get() = 6
    override val eqHighestDb: Int get() = 4
    override val eqGainStepDb: Double get() = 1.0
    override val eqRestoresOnConnect: Boolean get() = false
    override val eqConfirmed: Boolean get() = false

    fun receive(packet: RacePacket): Boolean {
        val store = saving
        if (store != null) {
            if (!store.receive(packet)) return false
            next = store.pending
            when {
                store.failed -> finishSave("failed")
                store.complete -> {
                    val category = store.category
                    val path = store.savedPath
                    presets = presets + (category to path.group)
                    saveTarget = category to path
                    if (category == CUSTOM_SLOTS.first) firstCustom = null
                    eqReport = BandEqReport(NAMES[category], store.gains.map(Double::roundToInt), store.gains, eqReport?.tune)
                    finishSave("saved")
                }
                else -> return false
            }
            return true
        }
        if (packet.type != JblRace.TYPE_RESPONSE) return false
        val custom = pendingCurve
        if (packet.id == JblRace.PEQ_REALTIME && custom != null) {
            pendingCurve = null
            if (packet.payload.u8(0) != 0) return false
            appliedCurve = custom
            saveStatus = null
            eqReport = BandEqReport(null, custom.second.gains.map(Double::roundToInt), custom.second.gains, custom.second.tune)
            return true
        }
        if (packet.id == JblRace.MMI_GET && packet.module == 0 && reader == null && packet.status == 0) {
            val selection = packet.data.u8(0)
            val category = presets.entries.firstOrNull { it.value == selection }?.key ?: return false
            saveTarget = null
            appliedCurve = null
            saveStatus = null
            if (category in CUSTOM_SLOTS) {
                val family = chip ?: return false
                startRead(family)
                return false
            }
            saveTarget = firstCustom?.copy(sourceGroup = selection)?.let { CUSTOM_SLOTS.first to it }
            val report = BandEqReport(NAMES[category], null)
            if (eqReport == report) return false
            eqReport = report
            return true
        }
        if (packet.id == JblRace.NV_READ && waiting == null && chip == null && reader == null) {
            val name = packet.data.decodeToString().trim { it <= ' ' }
            if (!name.matches(CHIP_NAME)) return false
            val family = if (name.startsWith("AB159", ignoreCase = true)) RaceChip.AB158X else RaceChip.of(name)
            chip = family
            nvdmVersion = if ("V3" in name.uppercase()) 2 else 1
            startRead(family)
            return false
        }
        val query = reader ?: return false
        if (!query.receive(packet) { next = it; waiting = it }) return false
        if (query.failed || query.done) {
            reader = null
            waiting = null
        }
        if (!query.done) return false
        val held = query.held ?: return false
        presets = (query.presetGroups + query.customGroups).filterKeys { it in NAMES }
        firstCustom = query.customPath(CUSTOM_SLOTS.first)?.takeIf { it.createsGroup }
        saveTarget = held.category.takeIf { held.custom }?.let { category ->
            query.customPath(category)?.let { category to it }
        } ?: firstCustom?.let { CUSTOM_SLOTS.first to it }
        // A stored curve's bands come in the order written: the user may have moved them.
        val own = held.bands.takeIf { held.custom && it.size == BANDS.size }
        val gains = own?.map { it.gainDb.toDouble() }?.takeIf { it.all { gain -> gain.isFinite() && gain in -6.0..4.0 } }
        val tune = own?.takeIf { gains != null }?.map { EqBandTune(it.hz.roundToInt(), it.q.toString().toDouble()) }
        eqReport = BandEqReport(NAMES[held.category], gains?.map(Double::roundToInt), gains, tune)
        return presets.isNotEmpty()
    }

    fun save(): RacePacket? {
        if (saveSlot == null) return null
        val (category, path) = saveTarget ?: return null
        val (packet, curve) = appliedCurve ?: return null
        val store = DellEqSave(path, category, isEarbud, curve.tune, curve.gains, packet.payload.copyOfRange(1, packet.payload.size), rateMask)
        saving = store
        saveStatus = "saving"
        stagedCurves.clear()
        return store.pending
    }

    private fun finishSave(status: String) {
        saving = null
        saveStatus = status
        if (status == "saved") appliedCurve = null
    }

    private fun startRead(family: RaceChip) {
        val query = JblAirohaEq.readBack(family, isEarbud, nvdmVersion, strictReadPaths = true)
        reader = query
        next = query.start().singleOrNull()
        waiting = next
    }

    fun takeNext(): RacePacket? = next.also { next = null }

    fun timeout(packet: RacePacket): Boolean {
        if (saving?.timeout(packet) == true) {
            next = null
            finishSave("failed")
            return true
        }
        if (waiting == packet) {
            reader = null
            waiting = null
        }
        if (pendingCurve?.first == packet) pendingCurve = null
        return false
    }

    fun allowed(packet: RacePacket): Boolean {
        val store = saving
        if (store != null) return packet == store.pending
        return packet == waiting || packet == pendingCurve?.first || packet in stagedCurves ||
            (presets.isNotEmpty() && (packet == GROUP_READ || presets.values.any { choose(it) == packet }))
    }

    override fun eqPresetFrames(name: String): List<ByteArray>? {
        if (saving != null) return null
        val category = NAMES.entries.firstOrNull { it.value == name }?.key ?: return null
        val index = presets[category] ?: return null
        return listOf(choose(index).bytes())
    }

    override fun eqCustomFrames(gains: List<Int>): List<ByteArray>? = eqCustomFramesDb(gains.map(Int::toDouble), 0)

    /** Dell Audio's flat curve: five peaking bands of Q 1. */
    override val eqBaseBands: List<EqBand> get() = eqBandsHz.map { EqBand(it, DEFAULT_Q, 0.0) }

    override val eqTuning: EqTuning? get() = EqTuning().takeIf { presets.isNotEmpty() }

    override fun eqCustomFramesDb(gains: List<Double>, preampDb: Int): List<ByteArray>? =
        curve(gains, BANDS.map { EqBandTune(it, DEFAULT_Q) }, preampDb)

    override fun eqTunedFrames(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? = curve(gains, tune, preampDb)

    private fun curve(gains: List<Double>, tune: List<EqBandTune>, preampDb: Int): List<ByteArray>? {
        if (saving != null || presets.isEmpty() || preampDb != 0 || gains.size != BANDS.size || tune.size != BANDS.size ||
            gains.any { !it.isFinite() || it !in -6.0..4.0 } || tune.any { it.hz !in 20..20_000 || it.q !in 0.1..10.0 }
        ) return null
        // This library takes a band's width as its bandwidth in Hz: frequency over Q.
        val bands = tune.zip(gains) { band, gain -> AirohaPeqBand(band.hz.toDouble(), gain, band.hz / band.q) }
        val blocks = rates.map { (rateId, rate) ->
            val values = AirohaPeq.coefficients(rate, bands, 0.0, AirohaPeq.Library.PEQ).shorts ?: return null
            byteArrayOf(rateId.toByte(), 0, values.size.toByte(), (values.size shr 8).toByte()) +
                values.flatMap { listOf(it.toByte(), (it.toInt() shr 8).toByte()) }.toByteArray()
        }
        val data = byteArrayOf(0, blocks.size.toByte(), 0, 0, 0) + blocks.reduce(ByteArray::plus)
        val packet = RacePacket(JblRace.PEQ_REALTIME, data)
        stagedCurves[packet] = Curve(gains.toList(), tune.toList())
        if (stagedCurves.size > 16) stagedCurves.remove(stagedCurves.keys.first())
        return listOf(packet.bytes())
    }

    fun sending(packet: RacePacket) {
        saving?.let { it.sent(packet); return }
        if (packet.id == JblRace.MMI_SET) {
            appliedCurve = null
            saveStatus = null
        }
        stagedCurves.remove(packet)?.let {
            appliedCurve = null
            pendingCurve = packet to it
        }
    }

    fun isWrite(packet: RacePacket): Boolean =
        saving == null && packet.id in setOf(JblRace.MMI_SET, JblRace.PEQ_REALTIME) && allowed(packet)

    private fun choose(index: Int): RacePacket = RacePacket.of(JblRace.MMI_SET, 0, 0, index)

    companion object {
        val CHIP_READ = RacePacket.nvRead(JblRace.NV_CHIP_NAME, 1000)
        val GROUP_READ = RacePacket.mmiGet(0)
        private val CHIP_NAME = Regex("(?i)AB15(?:5[0-9x]|6[02358x]|7[0-9x]|8[0-9x]|9[0-9x])[a-zA-Z0-9_]*")
        private val CUSTOM_SLOTS = 101..104
        private val NAMES = linkedMapOf(1 to "Default", 2 to "Bass Boost", 3 to "Speech Boost", 4 to "Treble Boost") +
            CUSTOM_SLOTS.associateWith { "Custom ${it - CUSTOM_SLOTS.first + 1}" }
        private val BANDS = listOf(125, 250, 1000, 4000, 8000)
        private const val DEFAULT_Q = 1.0
        private val RATES = listOf(1 to 44100.0, 2 to 48000.0)
        private val HI_RATES = listOf(5 to 88200.0, 6 to 96000.0)
    }
}
