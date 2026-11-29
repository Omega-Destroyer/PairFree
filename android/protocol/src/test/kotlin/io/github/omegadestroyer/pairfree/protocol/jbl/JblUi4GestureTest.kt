package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The newer gesture page's sets, from the models' dashboard files (docs/jbl/PROTOCOL.md section 4.9.1; issue #96). */
class JblUi4GestureTest {
    private fun model(name: String) = JblModels.ALL.single { it.name == name }

    @Test
    fun everyModelWithThePageHasItsSets() {
        val peak = model("JBL Endurance Peak 4").ui4Sets
        assertEquals(setOf("left", "right"), peak.keys)
        assertEquals(listOf(11, 4, 0, 161), peak.getValue("left").getValue("ambient"))
        assertEquals(listOf(8, 5, 6, 161), peak.getValue("left").getValue("playback"))
        // Headphones whose action button takes tap and double tap only.
        assertEquals(listOf(11, 4, null, null), model("JBL Tour One M3").ui4Sets.getValue("left").getValue("ambient"))
        assertEquals(11, JblModels.ALL.count { it.ui4Gestures != null })
        assertTrue(JblModels.ALL.filter { it.name in listOf("JBL Tour Pro 3", "JBL Endurance Race 2", "JBL Wave Beam 2", "JBL Vibe Beam 2") }.all { it.airohaGestures == "ui4" })
    }

    @Test
    fun protocol4TakesOneFeatureAGestureAndTheOthersTheGestureCommand() {
        val p4 = JblExtras(model("JBL Endurance Peak 4"))
        assertTrue(p4.p4Features().containsAll(listOf(0x0F04, 0x0F05, 0x0F06, 0x0F0A, 0x0F07, 0x0F08, 0x0F09, 0x0F0C)))
        assertTrue(p4.touchRows("left").isEmpty())
        p4.p4Gesture(0x0F04, byteArrayOf(9))
        assertNotNull(p4.touchRows("left").singleOrNull())
        val ambient = p4.change(SettingChange.Choice("jbl_touch_left", "ambient"))!!.single() as JblP4Packet
        // The tap keeps the noise cycle it had (9).
        assertEquals(
            JblP4Packet.set(0x0F04 to byteArrayOf(9), 0x0F05 to byteArrayOf(4), 0x0F06 to byteArrayOf(0), 0x0F0A to byteArrayOf(161.toByte())).bytes().toList(),
            ambient.bytes().toList(),
        )
        val bes = JblExtras(model("JBL Wave Flex 2"))
        val volume = bes.change(SettingChange.Choice("jbl_touch_right", "volume"))!!.single() as JblPacket
        assertEquals(JblPacket.of(JblCommand.GESTURES, 0, 0x09, 1, 0x0A, 2, 0x0B, 0, 0x0E, 161).bytes().toList(), volume.bytes().toList())
    }
}
