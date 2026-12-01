package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.BandEqReport
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeq
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaPeqBand
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import kotlin.math.roundToInt

internal class TechnicsEq(private val model: TechnicsProduct) {
    private val modern = model.generation >= 4
    val bands: List<Int> = if (modern) listOf(110, 250, 500, 1000, 2500, 4000, 8000, 12000)
        else listOf(100, 315, 1000, 3150, 10000)
    val range: Int = if (model.legacy) 12 else 10
    private var selection: Int? = null
    private var curve: List<Double>? = null
    private var waitingForCurve: RacePacket? = null
    private var storedUi: ByteArray? = null
    private val stagedPreviews = linkedMapOf<RacePacket, List<Double>>()
    private var preview: Pair<RacePacket, List<Double>>? = null
    private var applied: RacePacket? = null
    private var save: TechnicsEqSave? = null
    private var savingUi: ByteArray? = null
    var saveStatus: String? = null
        private set
    val saving: Boolean get() = save != null
    val canSave: Boolean get() = editable && storedUi != null && applied != null && preview == null && !saving
    val nextSave: RacePacket? get() = save?.pending

    val names: List<String> get() = if (selection == null) emptyList() else model.presets.values.toList()
    val editable: Boolean get() = customIndex() != null && curve != null
    val report: BandEqReport? get() {
        val preset = model.presets[selection] ?: return null
        val gains = curve
        return BandEqReport(if (editable) null else preset, gains?.map(Double::roundToInt), gains)
    }

    fun pick(name: String): RacePacket? = model.presets.entries
        .firstOrNull { selection != null && !saving && it.value == name }
        ?.let { RacePacket.of(JblRace.MMI_SET, 0, 0, it.key) }

    fun select(index: Int): RacePacket? {
        selection = index
        curve = null
        preview = null
        applied = null
        storedUi = null
        stagedPreviews.clear()
        saveStatus = null
        waitingForCurve = customIndex()?.let { RacePacket.nvRead(0xEF00 + it, 1000) }
        return waitingForCurve
    }

    private fun customIndex(): Int? = when (selection) {
        3 -> 0
        10 -> 1.takeIf { modern }
        11 -> 2.takeIf { modern }
        else -> null
    }

    fun receive(packet: RacePacket): Boolean {
        if (packet.type != JblRace.TYPE_RESPONSE) return false
        if (packet.id == JblRace.PEQ_REALTIME) {
            val pending = preview ?: return false
            preview = null
            if (packet.status != 0 || customIndex() == null) return false
            curve = pending.second
            applied = pending.first
            saveStatus = null
            return true
        }
        if (packet.id != JblRace.NV_READ || waitingForCurve == null) return false
        waitingForCurve = null
        // NV read replies put a two-byte length where a normal RACE response has its status.
        val data = packet.data
        val hidden = if (modern) 1 else 0
        if (data.size != 5 + (hidden + bands.size) * 18 || packet.payload.le16(0) != data.size) return false
        val gains = bands.mapIndexed { index, hz ->
            val offset = 5 + (index + hidden) * 18
            val type = if (modern && index == 0) 3 else 2
            if (data.u8(offset) != 1 || data.u8(offset + 1) != type || data.le32(offset + 2) != hz * 100) return false
            data.le32(offset + 6) / 100.0
        }
        if (gains.any { it !in -range.toDouble()..range.toDouble() }) return false
        curve = gains
        storedUi = data.copyOf()
        return true
    }

    fun startSave(): RacePacket? {
        if (!canSave) return null
        val original = storedUi ?: return null
        val slot = customIndex() ?: return null
        val bank = selection ?: return null
        val gains = curve ?: return null
        val packet = applied ?: return null
        val ui = original.copyOf()
        val wireGains = if (modern) listOf(-gains[0] / 2) + gains else gains
        for ((i, gain) in wireGains.withIndex()) {
            val value = (gain.toFloat() * 100f).toInt()
            val at = 5 + i * 18 + 6
            for (offset in 0..3) ui[at + offset] = (value ushr (offset * 8)).toByte()
        }
        save = TechnicsEqSave(model, bank, slot, original, ui, packet.payload.copyOfRange(1, packet.payload.size))
        savingUi = ui
        saveStatus = "tech_eq_saving"
        return nextSave
    }

    fun receiveSave(packet: RacePacket): Boolean {
        val job = save ?: return false
        if (!job.receive(packet)) return false
        if (job.complete || job.failed) finishSave(job.complete)
        return true
    }

    private fun finishSave(success: Boolean) {
        save = null
        storedUi = savingUi.takeIf { success }
        savingUi = null
        saveStatus = if (success) "tech_eq_saved" else "tech_eq_failed"
        applied = null
    }

    fun allows(packet: RacePacket): Boolean =
        if (saving) packet == nextSave else packet == waitingForCurve || editable && packet in stagedPreviews

    fun sending(packet: RacePacket) {
        if (saving) {
            save?.sent(packet)
            return
        }
        stagedPreviews.remove(packet)?.let {
            applied = null
            preview = packet to it
        }
    }

    fun unanswered(packet: RacePacket): Boolean {
        if (save?.timeout(packet) == true) {
            finishSave(false)
            return true
        }
        if (packet == waitingForCurve) waitingForCurve = null
        if (packet == preview?.first) preview = null
        return false
    }

    fun stage(gains: List<Double>, preampDb: Int): RacePacket? {
        if (!editable || saving || preampDb != 0 || gains.size != bands.size || gains.any { !it.isFinite() || it !in -range.toDouble()..range.toDouble() }) return null
        val library = if (model.legacy) AirohaPeq.Library.PEQ else AirohaPeq.Library.PEQ_Q
        val points = when {
            modern -> listOf(AirohaPeqBand(20.0, -0.5 * gains[0], 1.0)) +
                bands.zip(gains).mapIndexed { index, (hz, gain) ->
                    val q = when (index) {
                        0 -> 1.0
                        in 1..3 -> 3.0
                        else -> 3.5
                    }
                    AirohaPeqBand(hz.toDouble(), gain, q, lowShelf = index == 0)
                }
            else -> bands.zip(gains) { hz, gain ->
                AirohaPeqBand(hz.toDouble(), gain, if (model.legacy) hz / 2.0 else 2.0)
            }
        }
        val master = when {
            modern -> -7.5
            model.generation == 3 -> -6.0
            model.generation == 2 -> -5.0
            else -> 0.0
        }
        val rates = if (model.legacy) RATES.take(2) else RATES
        val sections = rates.map { (code, hz) ->
            val coefficients = AirohaPeq.coefficients(hz, points, master, library).shorts ?: return null
            techBytes(code, 0, coefficients.size, coefficients.size shr 8) +
                coefficients.flatMap { listOf(it.toByte(), (it.toInt() shr 8).toByte()) }.toByteArray()
        }
        val packet = RacePacket(JblRace.PEQ_REALTIME, techBytes(0, sections.size, 0, 0, 0) + sections.reduce(ByteArray::plus))
        stagedPreviews[packet] = gains.toList()
        if (stagedPreviews.size > 16) stagedPreviews.remove(stagedPreviews.keys.first())
        return packet
    }

    private fun ByteArray.le32(offset: Int): Int =
        le16(offset) or (le16(offset + 2) shl 16)

    private companion object {
        val RATES = listOf(1 to 44100.0, 2 to 48000.0, 5 to 88200.0, 6 to 96000.0)
    }
}
