package io.github.omegadestroyer.pairfree.protocol.bang_olufsen

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BangOlufsenCaseTalkTest {
    @Test
    fun readsCaseBatteryFromTheStandardBatteryCharacteristic() {
        val talk = BangOlufsenCaseTalk()
        assertTrue(talk.allowed(GattEnvelope.read(BangOlufsenWire.ALIAS_BATTERY)))
        assertFalse(talk.allowed(GattEnvelope.read(BangOlufsenWire.ALIAS_AUDIO_CONTROL)))
        assertFalse(talk.allowed(GattEnvelope.write(BangOlufsenWire.ALIAS_BATTERY, byteArrayOf(1))))

        val fed = talk.feed(GattEnvelope.received(BangOlufsenWire.ALIAS_BATTERY, byteArrayOf(73)))

        assertTrue(fed.changed)
        assertEquals(73, talk.state.number(Command.BATTERY_CASE))
        assertEquals(listOf(BangOlufsenWire.ALIAS_BATTERY), fed.answers)
    }
}
