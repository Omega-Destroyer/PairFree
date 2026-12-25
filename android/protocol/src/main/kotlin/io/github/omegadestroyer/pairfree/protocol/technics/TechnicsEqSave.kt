package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.airoha.AirohaNvJob
import io.github.omegadestroyer.pairfree.protocol.jbl.JblRace
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** The two saves Audio Connect does from a confirmed live preview of a selected custom bank. */
internal class TechnicsEqSave(
    model: TechnicsProduct,
    bank: Int,
    slot: Int,
    previousUi: ByteArray,
    ui: ByteArray,
    coefficients: ByteArray,
) : AirohaNvJob(model.earbuds) {
    init {
        val uiKey = 0xEF00 + slot
        val coefficientKey = if (model.generation < 4) 62076 else 58412 + slot
        val save = RacePacket.of(JblRace.PEQ_SAVE_STATUS, 0, coefficientKey and 255, coefficientKey shr 8)
        val group = RacePacket.mmiGet(0)
        add(group) { it.status == 0 && it.data.u8(0) == bank }
        verifyNv(uiKey, previousUi)
        if (model.earbuds) findPeer()
        val sides = if (model.earbuds) listOf(false, true) else listOf(false)
        for (peer in sides) {
            writeNv(coefficientKey, coefficients, peer)
            add(save, peer) { it.status == 0 }
        }
        for (peer in sides) writeNv(uiKey, ui, peer)
        for (peer in sides) {
            verifyNv(coefficientKey, coefficients, peer)
            verifyNv(uiKey, ui, peer)
        }
        add(group) { it.status == 0 && it.data.u8(0) == bank }
        begin()
    }
}
