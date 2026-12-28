package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** One authenticated connection and listening profile. Dropping this object also drops all queued UI edits. */
internal class DenonPerlControls(pro: Boolean, val slot: Int) {
    enum class Field(val id: String) {
        PAUSE(DenonCommands.HEAD_DETECTION),
        PROMPT(DenonCommands.PROMPT_GAIN),
        MULTIPOINT(DenonCommands.PERL_MULTIPOINT),
    }

    /** A SET need not have the same layout as the GET that confirms it. */
    class Edit(val field: Field, val payload: ByteArray, val expected: ByteArray)

    private val values = mutableMapOf<Field, ByteArray>()
    private val pending = linkedMapOf<String, SettingChange>()
    private val reads = linkedSetOf(Field.PAUSE, Field.PROMPT).apply {
        if (pro) add(Field.MULTIPOINT)
    }
    val nextRead: Field? get() = reads.firstOrNull()
    val nextChange: SettingChange? get() = pending.values.firstOrNull()

    fun readParams(field: Field): ByteArray = when (field) {
        Field.PAUSE, Field.PROMPT, Field.MULTIPOINT -> byteArrayOf()
    }

    /** An unsupported optional read leaves just that control unavailable. Never invent a default. */
    fun receive(field: Field, data: ByteArray?): Boolean {
        reads.remove(field)
        values.remove(field)
        if (data == null) return false
        val valid = when (field) {
            Field.PAUSE -> data.size == 4 && data[0].toInt() in pauses.indices &&
                data[1].toInt() in 0..2 && data[2].toInt() in 0..2 && data[3].toInt() in 0..1
            Field.PROMPT -> data.size == 4 && data[3].toInt() in prompts
            Field.MULTIPOINT -> data.size == 3 && data.all { it.toInt() in 0..1 }
        }
        if (valid) values[field] = data
        return valid
    }

    val groups: List<SettingGroup>
        get() = buildList {
            val playback = buildList {
                values[Field.PAUSE]?.let { add(Setting.Choice("denon_pause", pauses[it[0].toInt()], pauses)) }
                values[Field.PROMPT]?.let { add(Setting.Choice("denon_prompt", prompts[it[3].toInt()], prompts.values.toList())) }
            }
            if (playback.isNotEmpty()) add(SettingGroup("denon_playback", SettingTab.DEVICE, playback))
            values[Field.MULTIPOINT]?.let {
                val enabled = it[0].toInt() == 1
                add(SettingGroup("denon_bluetooth", SettingTab.DEVICE, buildList {
                    add(Setting.Choice("denon_multipoint", if (enabled) "on" else "off", listOf("off", "on")))
                    if (enabled) add(Setting.Toggle("denon_takeover", it[2].toInt() == 1))
                }))
            }
        }

    fun enqueue(change: SettingChange): Boolean {
        if (edit(change) == null) return false
        pending[change.key] = change
        return true
    }

    fun pop(): SettingChange = checkNotNull(nextChange).also { pending.remove(it.key) }

    /** Repeat validation against a fresh GET before sending. Only touch the fields the user edited. */
    fun edit(change: SettingChange): Edit? {
        val option = (change as? SettingChange.Choice)?.option
        return when (change.key) {
            "denon_pause" -> {
                val index = pauses.indexOf(option).takeIf { it >= 0 } ?: return null
                val updated = values[Field.PAUSE]?.copyOf() ?: return null
                updated[0] = index.toByte()
                Edit(Field.PAUSE, updated, updated)
            }
            "denon_prompt" -> {
                val gain = prompts.entries.singleOrNull { it.value == option }?.key?.toByte() ?: return null
                val updated = values[Field.PROMPT]?.copyOf() ?: return null
                updated[3] = gain
                Edit(Field.PROMPT, byteArrayOf(gain), updated)
            }
            "denon_multipoint", "denon_takeover" -> {
                val updated = values[Field.MULTIPOINT]?.copyOf() ?: return null
                if (change.key == "denon_multipoint") {
                    updated[0] = when (option) {
                        "on" -> 1
                        "off" -> 0
                        else -> return null
                    }
                } else {
                    if (updated[0].toInt() != 1 || change !is SettingChange.Toggle) return null
                    updated[2] = if (change.on) 1 else 0
                }
                Edit(Field.MULTIPOINT, updated, updated)
            }
            else -> null
        }
    }

    private companion object {
        val pauses = listOf("never", "one", "both")
        val prompts = mapOf(-10 to "low", 0 to "medium", 10 to "high")
    }
}
