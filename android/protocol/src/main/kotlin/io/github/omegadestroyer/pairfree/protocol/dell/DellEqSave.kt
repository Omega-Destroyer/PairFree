package io.github.omegadestroyer.pairfree.protocol.dell

import io.github.omegadestroyer.pairfree.protocol.EqBandTune
import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaNvJob
import io.github.omegadestroyer.pairfree.protocol.jbl.JblAirohaEq
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket
import kotlin.math.roundToInt

/** Dell's acknowledged PEQ save on the agent and, for EB525, its peer. */
internal class DellEqSave(
    private val path: JblAirohaEq.Path,
    val category: Int,
    paired: Boolean,
    bands: List<EqBandTune>,
    val gains: List<Double>,
    coefficients: ByteArray,
    rateMask: Int,
) : AirohaNvJob(paired) {
    private val coefficient = byteArrayOf(path.coefficientKey.toByte(), (path.coefficientKey shr 8).toByte())
    private val savedSubset = if (path.createsGroup) {
        val size = path.group
        byteArrayOf(size.toByte(), (size shr 8).toByte()) + path.subset.copyOfRange(2, path.subset.size) +
            byteArrayOf(1, 0, 0, 0) + coefficient
    } else path.subset
    val savedPath: JblAirohaEq.Path get() = path.copy(subset = savedSubset, sourceGroup = path.group)

    init {
        val slot = category - 101
        val uiKey = JblRace.PEQ_UI_DATA + slot
        val extKey = JblRace.PEQ_UI_EXT + slot
        val ui = byteArrayOf(1, 0, 0, 0, 0) + List(10) { i ->
            val hz = bands.getOrNull(i)?.hz ?: 0
            val q = bands.getOrNull(i)?.q ?: 0.0
            val width = if (hz != 0) (hz * 100 / q).roundToInt() else 0
            val gain = gains.getOrElse(i) { 0.0 }
            byteArrayOf((if (hz != 0) 1 else 0), 2) + i32(hz * 100) +
                i32((gain.toFloat() * 100f).toInt()) + i32(width) + i32((q * 100).roundToInt())
        }.reduce(ByteArray::plus)
        val select = RacePacket.of(JblRace.MMI_SET, 0, 0, path.group)

        verifyGroup(path.sourceGroup)
        verifyNv(path.key, path.bytes)
        verifyNv(path.subsetKey, path.subset)
        fun compatibleMetadata(ext: ByteArray): Boolean =
            ext.size == 18 && ext.copyOfRange(0, 4).contentEquals(i32(category)) &&
                ext.copyOfRange(8, 12).contentEquals(i32(rateMask)) && ext.u16(12) == 5 &&
                ext.copyOfRange(14, 18).contentEquals(i32(0))

        if (!path.createsGroup) readNv(extKey, expects = ::compatibleMetadata)
        if (paired) {
            findPeer()
            verifyNv(path.key, path.bytes, peer = true)
            verifyNv(path.subsetKey, path.subset, peer = true)
            if (!path.createsGroup) readNv(extKey, peer = true, expects = ::compatibleMetadata)
        }
        saveNv(uiKey, ui.size) { ui }
        val newMetadata = if (path.createsGroup) i32(category) + i32(-1) + i32(rateMask) + byteArrayOf(5, 0) + i32(0) else null
        if (newMetadata != null) saveNv(extKey, newMetadata.size, peerReserveSize = ui.size) { newMetadata }
        saveNv(path.coefficientKey, coefficients.size) { coefficients }
        saveNv(path.subsetKey, savedSubset.size) { savedSubset }
        if (paired) reserve(path.bytes.size, peer = true)
        reserve(path.bytes.size)
        val saveStatus = RacePacket.of(JblRace.PEQ_SAVE_STATUS, 0, path.coefficientKey and 255, path.coefficientKey shr 8)
        if (paired) add(saveStatus, peer = true) { it.status == 0 }
        add(saveStatus) { it.status == 0 }
        verifyNv(path.key, path.bytes)
        verifyNv(path.subsetKey, savedSubset)
        verifyNv(uiKey, ui)
        if (newMetadata != null) verifyNv(extKey, newMetadata)
        verifyNv(path.coefficientKey, coefficients)
        if (paired) {
            verifyNv(path.key, path.bytes, peer = true)
            verifyNv(path.subsetKey, savedSubset, peer = true)
            verifyNv(uiKey, ui, peer = true)
            if (newMetadata != null) verifyNv(extKey, newMetadata, peer = true)
            verifyNv(path.coefficientKey, coefficients, peer = true)
        }
        add(select) { it.status == 0 }
        verifyGroup(path.group)
        begin()
    }

    private fun verifyGroup(group: Int) {
        add(DellEq.GROUP_READ) { it.status == 0 && it.data.u8(0) == group }
    }

    private companion object {
        fun i32(value: Int) = ByteArray(4) { (value shr (it * 8)).toByte() }
    }
}
