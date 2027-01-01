package io.github.omegadestroyer.pairfree.protocol.bang_olufsen

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Fed
import io.github.omegadestroyer.pairfree.protocol.GattEnvelope
import io.github.omegadestroyer.pairfree.protocol.Pacing
import io.github.omegadestroyer.pairfree.protocol.SessionTalk
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.Value

/** The charging case's separate BLE battery service (Battery Service `0x180F`, level `0x2A19`). */
public class BangOlufsenCaseTalk : SessionTalk<ByteArray>() {
    private var current: EarbudState = EarbudState()
    override val state: EarbudState get() = current
    override val pacing: Pacing = Pacing(replyMs = 3_000L, gapMs = 20L, pollMs = 60_000L)
    override val groups: List<SettingGroup> get() = emptyList()

    override fun start(): List<ByteArray> = listOf(read())
    override fun poll(): List<ByteArray> = listOf(read())

    override fun bytes(message: ByteArray): ByteArray = message

    override fun allowed(message: ByteArray): Boolean {
        val out = GattEnvelope.out(message) ?: return false
        return out.operation == GattEnvelope.READ && out.value.isEmpty() && out.short == BangOlufsenWire.ALIAS_BATTERY
    }

    override fun feed(bytes: ByteArray): Fed {
        val incoming = GattEnvelope.parse(bytes) ?: return Fed(false)
        if (incoming.short == BangOlufsenWire.ALIAS_BATTERY && incoming.value.isNotEmpty()) {
            val level = incoming.value[0].toInt() and 0xFF
            if (level in 0..100) {
                val updated = current.copy(values = current.values + (Command.BATTERY_CASE to Value.Number(level)))
                val changed = updated != current
                current = updated
                return Fed(changed, answers = listOf(incoming.short))
            }
        }
        return Fed(false, answers = listOf(incoming.short))
    }

    override fun takeReadBacks(): List<ByteArray> = emptyList()

    private fun read(): ByteArray = GattEnvelope.read(BangOlufsenWire.ALIAS_BATTERY)
}
