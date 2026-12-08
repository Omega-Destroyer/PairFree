package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.Value
import io.github.omegadestroyer.pairfree.protocol.hexBytes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The battery scales of the models the Soundcore app 5.0.35 reads (issue #287 and the registry item soundcore-no-battery-scale-models):
 * `ProductModel.getMaxBatteryLevelForPercent` (10 by default, 100 where a model says so), the home screen's `HomeTwsDeviceInfoItemModel2`
 * (the same) and `BatteryView` (0 to 5) for the models whose product class does not support the percentage view.
 */
class SoundcoreBatteryScaleTest {
    /** The P42i's own reply (data/soundcore/reports/D1205_05.72.txt, firmware 05.72, serial zeroed): 231 bytes. */
    private val p42i = (
        "01010909000030352e373230352e37320000000000000000000000000000000030352e37320902000000000000000000000000000000000000000000" +
            "00000000000000000000000000000000000004010000c0400000a0420000003f01000000400000484300002040010000c0bf008002446666a63f0100" +
            "00c03f00c073450000003fffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff" +
            "ffffff0affff6666f4f44f4f65025f01000000ff0064010000010101015a0000000100010100000000000001000000ffffffff"
        ).hexBytes()

    @Test
    fun theP42iShowsItsBatteryFull() {
        assertEquals(231, p42i.size)
        val session = SoundcoreSession("D1205")
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, p42i)))
        val s = session.state
        assertEquals(100, s.batteryLeft)
        assertEquals(100, s.batteryRight)
        assertEquals(100, s.batteryCase)
        assertEquals(Value.Steps(10, 10), s.values[Command.BATTERY_LEFT])
        assertEquals(Value.Steps(10, 10), s.values[Command.BATTERY_CASE])
    }

    @Test
    fun everyModelWithABatteryFieldHasItsScale() {
        val tens = BatteryScale(10, 1)
        val fives = BatteryScale(5)
        val percent = BatteryScale(100)
        val expected = mapOf(
            "A3600" to Pair(fives, null), "A3871" to Pair(fives, fives), "A3872" to Pair(fives, fives), "A3873" to Pair(fives, fives),
            "A3874" to Pair(tens, tens), "A3875" to Pair(tens, tens), "A3994" to Pair(fives, null),
            "D1102" to Pair(tens, tens), "D1105" to Pair(tens, tens), "D1200" to Pair(tens, tens), "D1206" to Pair(tens, tens),
            "D1203" to Pair(percent, null), "D1204" to Pair(percent, null), "D1302" to Pair(percent, percent), "D1303" to Pair(percent, percent),
        )
        for ((model, scales) in expected) {
            val layout = SoundcoreLayout.of(model)!!
            assertEquals(scales.first, layout.battery, model)
            assertEquals(scales.second, layout.case, model)
        }
        // No model with a battery field is left without a scale (the Life NC and the speakers name theirs in their own data).
        for (layout in SoundcoreLayout.ALL) {
            if (layout.fields.any { it.name == "dual_battery" || it.name == "dual_battery_level" }) assertNotNull(layout.battery, layout.model)
        }
    }

    @Test
    fun theFramesHaveOneBattery() {
        val layout = SoundcoreLayout.of("A3600")!!
        assertTrue(layout.singleBattery)
        val session = SoundcoreSession("A3600")
        val body = ByteArray(layout.minSize)
        body[2] = 4
        body[3] = 0
        assertTrue(session.receive(SoundcorePacket(SoundcoreCommand.STATE, body)))
        assertEquals(80, session.state.batteryLeft)
        assertNull(session.state.values[Command.BATTERY_RIGHT])
    }
}
