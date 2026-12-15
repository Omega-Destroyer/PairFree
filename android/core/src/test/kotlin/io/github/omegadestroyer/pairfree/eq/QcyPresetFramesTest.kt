package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyEq
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyJieliSession
import io.github.omegadestroyer.pairfree.protocol.qcy.QcyModels
import io.github.omegadestroyer.pairfree.protocol.qcy.RcspParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

/** QCY's presets through the Sound tab's [QcyBandEq]: an older JieLi model's go as the earbuds' own preset type (docs/qcy/PROTOCOL.md section 7), not as the curve the panel draws. */
class QcyPresetFramesTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    @Test
    fun aPresetOfAnOlderJieLiModelGoesAsItsType() {
        val session = QcyJieliSession(QcyModels.of(6519)!!)
        val eq = QcyEq(session.model!!.eq!!.freqs, List(10) { 0 }, custom = true, maxDb = 6)
        val bands = QcyBandEq(session, eq)
        val frames = bands.eqPresetFrames("Heavy Bass")
        assertNotNull(frames)
        val sent = RcspParser().feed(GattEnvelope.out(frames!!.single())!!.value).single()
        assertEquals(0x08, sent.opcode, "JieLi: set system information")
        // The type is the preset's place in the panel's list (Default 1, Pop 2, Heavy Bass 3), every gain 7F: QCY's app (JLDeviceImpl.setEQ).
        assertEquals("ff" + "0c" + "04" + "03" + "7f".repeat(10), hex(sent.payload))
        // A preset PairFree does not know for the model goes nowhere.
        assertEquals(null, bands.eqPresetFrames("No such preset"))
    }
}
