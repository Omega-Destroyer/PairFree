package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange

/** On-device toggle for a profile already bound by the Baseus app. */
internal class BaseusSoundFit {
    private var supported = false
    private var profileSeen = false
    private var enabled: Boolean? = null
    private var sent: Boolean? = null

    val row: Setting.Choice? get() =
        if (supported && profileSeen) Setting.Choice(KEY, enabled?.let { if (it) "on" else "off" }, listOf("off", "on")) else null

    fun receive(opcode: Int, payload: ByteArray) {
        if (payload.size != 1 || opcode != WRITE && payload[0].u8() !in 0..1) return
        val yes = payload[0].u8() == 1
        when (opcode) {
            BOUND -> {
                supported = yes
                if (!supported) {
                    profileSeen = false
                    enabled = null
                    sent = null
                }
            }
            STATUS -> {
                if (yes) profileSeen = true
                enabled = yes
            }
            WRITE -> {
                if (yes) sent?.let { enabled = it }
                sent = null
            }
        }
    }

    fun change(change: SettingChange): List<ByteArray>? {
        if (!supported || !profileSeen || sent != null || change !is SettingChange.Choice || change.key != KEY) return null
        val value = when (change.option) {
            "off" -> 0
            "on" -> 1
            else -> return null
        }
        return listOf(ba(WRITE, value))
    }

    fun allowed(message: ByteArray): Boolean =
        supported && profileSeen && sent == null && message.size == 3 && message[1].u8() == WRITE && message[2].u8() in 0..1

    fun sent(message: ByteArray) {
        if (message[1].u8() == WRITE) sent = message[2].u8() == 1
    }

    fun unanswered(message: ByteArray) {
        if (message[1].u8() == WRITE) sent = null
    }

    companion object {
        const val BOUND = 0x5b
        const val STATUS = 0x4e
        const val WRITE = 0x4f
        const val KEY = "baseus_sound_fit"
        val REPLIES = setOf(BOUND, STATUS, WRITE)
    }
}
