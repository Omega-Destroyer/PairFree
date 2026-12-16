package io.github.omegadestroyer.pairfree.protocol.soundcore

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Settings found by the 2026-12-12 audit of the state fields no row read. Not tried on earbuds. */
class SoundcoreAuditBuildsTest {
    @Test
    fun theWearingToneIsTheInEarToneTheAppWrites() {
        for (model in listOf("A3947", "A3952", "A3957", "D1200")) {
            val layout = SoundcoreLayout.of(model)!!
            val body = ByteArray(layout.minSize)
            body[layout.locate("wearing_tone")!!.first] = 1
            val s = SoundcoreSession(model)
            assertTrue(s.receive(SoundcorePacket(SoundcoreCommand.STATE, body)), model)
            val row = s.groups.flatMap { it.settings }.filterIsInstance<Setting.Toggle>().first { it.key == "sc_wearing_tone" }
            assertTrue(row.on, model)
            val sent = s.change(SettingChange.Toggle("sc_wearing_tone", false))!!.single()
            assertEquals(SoundcoreCommand.IN_EAR_TONE, sent.command, model)
            assertEquals(0, sent.body.single().toInt(), model)
        }
    }
}
