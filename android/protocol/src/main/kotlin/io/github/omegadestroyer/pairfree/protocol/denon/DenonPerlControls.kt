package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** One authenticated connection and listening profile. Dropping this object also drops all queued UI edits. */
internal class DenonPerlControls(pro: Boolean, val slot: Int) {
    enum class Field(val id: String, val perProfile: Boolean = false) {
        PAUSE(DenonCommands.HEAD_DETECTION),
        GAIN(DenonCommands.PROMPT_GAIN),
        MULTIPOINT(DenonCommands.PERL_MULTIPOINT),
        IMMERSION(DenonCommands.IMMERSION, true),
        SPATIAL(DenonCommands.SPATIAL, true),
        BUTTONS(DenonCommands.BUTTONS, true),
        ANC_ENABLED(DenonCommands.PERL_ANC_ENABLED, true),
        ANC_LEVEL(DenonCommands.PERL_ANC_LEVEL, true),
    }

    /** A SET need not have the same layout as the GET that confirms it. */
    class Edit(val field: Field, val payload: ByteArray, val expected: ByteArray, val command: String = field.id)

    private val values = mutableMapOf<Field, ByteArray>()
    private val buttons = DenonPerlButtons(pro)
    private val pending = linkedMapOf<String, SettingChange>()
    private val reads = linkedSetOf(Field.PAUSE, Field.GAIN).apply {
        if (pro) add(Field.MULTIPOINT)
        if (slot in 0 until DenonWire.PRO_EQ_GENERIC) {
            add(Field.IMMERSION)
            if (pro) add(Field.SPATIAL)
            add(Field.BUTTONS)
            add(Field.ANC_ENABLED)
            add(Field.ANC_LEVEL)
        }
    }
    private val supported = reads.toSet()
    val nextRead: Field? get() = reads.firstOrNull()
    val nextChange: SettingChange? get() = pending.values.firstOrNull()
    var noiseMode: Int? = null
        private set

    fun readParams(field: Field): ByteArray = if (field.perProfile) byteArrayOf(slot.toByte()) else byteArrayOf()

    fun changed(identifier: Int) {
        val field = when (identifier) {
            DenonWire.IMMERSION_CHANGED, DenonWire.IMMERSION_LEVEL_CHANGED -> Field.IMMERSION
            DenonWire.SPATIAL_CHANGED -> Field.SPATIAL
            DenonWire.ANC_LEVEL_CHANGED -> {
                if (Field.ANC_ENABLED in supported) reads.add(Field.ANC_ENABLED)
                Field.ANC_LEVEL
            }
            else -> return
        }
        if (field in supported) reads.add(field)
    }

    /** An unsupported optional read leaves just that control unavailable. Never invent a default. */
    fun receive(field: Field, data: ByteArray?): Boolean {
        reads.remove(field)
        values.remove(field)
        val valid = field in supported && data != null && when (field) {
            Field.PAUSE -> data.size == 4 && detectionChoices.indices.all { data[it].toInt() in detectionOptions.indices } &&
                data[3].toInt() in 0..1
            Field.GAIN -> data.size == 4
            Field.MULTIPOINT -> data.size == 3 && data.all { it.toInt() in 0..1 }
            Field.IMMERSION -> data.size == 2 && data[0].toInt() in 0..DenonWire.IMMERSION_MAX && data[1].toInt() in 0..1
            Field.SPATIAL -> data.singleOrNull()?.toInt() in 0..1
            Field.BUTTONS -> buttons.valid(data)
            Field.ANC_ENABLED -> data.singleOrNull()?.toInt() in 0..1
            Field.ANC_LEVEL -> data.singleOrNull()?.toInt().let { it == 0 || it == DenonWire.ANC_LEVEL_MAX }
        }
        if (valid) values[field] = data
        // Publish the two reads together. An unknown level must not turn into an editable preset.
        if (field == Field.ANC_LEVEL || (field == Field.ANC_ENABLED && !valid)) {
            noiseMode = when {
                Field.ANC_ENABLED !in values || Field.ANC_LEVEL !in values -> null
                values.getValue(Field.ANC_ENABLED)[0].toInt() == 0 -> 0
                values.getValue(Field.ANC_LEVEL)[0].toInt() == DenonWire.ANC_LEVEL_MAX -> 1
                else -> 2
            }
        }
        return valid
    }

    /** Home uses 0 off, 1 cancellation and 2 transparency. Each command addresses just the current profile. */
    fun noiseEdit(mode: Int): Edit? {
        val enabled = values.getValue(Field.ANC_ENABLED)[0].toInt()
        val level = values.getValue(Field.ANC_LEVEL)[0].toInt()
        val wanted = if (mode == 2) 0 else DenonWire.ANC_LEVEL_MAX
        val (field, value) = when {
            mode != 0 && enabled == 0 -> Field.ANC_ENABLED to 1
            level != wanted -> Field.ANC_LEVEL to wanted
            mode == 0 && enabled == 1 -> Field.ANC_ENABLED to 0
            else -> return null
        }
        return Edit(field, byteArrayOf(slot.toByte(), value.toByte()), byteArrayOf(value.toByte()))
    }

    val groups: List<SettingGroup>
        get() = buildList {
            val sound = buildList {
                values[Field.IMMERSION]?.let {
                    val enabled = it[1].toInt() == 1
                    add(Setting.Toggle("denon_immersion", enabled))
                    add(Setting.Level("denon_immersion_level", it[0].toInt(), 0, DenonWire.IMMERSION_MAX, enabled))
                }
                values[Field.SPATIAL]?.let { add(Setting.Toggle("denon_spatial", it[0].toInt() == 1)) }
                values[Field.GAIN]?.let { outputs[it[2].toInt()] }?.let {
                    add(Setting.Choice("denon_output", it, outputs.values.toList()))
                }
            }
            if (sound.isNotEmpty()) add(SettingGroup("denon_sound", SettingTab.SOUND, sound))
            values[Field.BUTTONS]?.let { addAll(buttons.groups(it)) }
            val playback = buildList {
                values[Field.PAUSE]?.let { record ->
                    for ((index, key) in detectionChoices.withIndex()) {
                        add(Setting.Choice(key, detectionOptions[record[index].toInt()], detectionOptions))
                    }
                    add(Setting.Toggle("denon_removal_transparency", record[3].toInt() == 1))
                }
                values[Field.GAIN]?.let { prompts[it[3].toInt()] }?.let {
                    add(Setting.Choice("denon_prompt", it, prompts.values.toList()))
                }
            }
            if (playback.isNotEmpty()) add(SettingGroup("denon_playback", SettingTab.DEVICE, playback))
            add(SettingGroup("denon_bluetooth", SettingTab.DEVICE, buildList {
                values[Field.MULTIPOINT]?.let {
                    val enabled = it[0].toInt() == 1
                    add(Setting.Choice("denon_multipoint", if (enabled) "on" else "off", listOf("off", "on")))
                    if (enabled) add(Setting.Toggle("denon_takeover", it[2].toInt() == 1))
                }
                add(Setting.Action("denon_pair"))
            }))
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
            "denon_immersion", "denon_immersion_level" -> {
                val updated = values[Field.IMMERSION]?.copyOf() ?: return null
                val level = change.key == "denon_immersion_level"
                if (level) {
                    if (change !is SettingChange.Level || updated[1].toInt() != 1 ||
                        change.value !in 0..DenonWire.IMMERSION_MAX) return null
                    updated[0] = change.value.toByte()
                } else {
                    if (change !is SettingChange.Toggle) return null
                    updated[1] = if (change.on) 1 else 0
                }
                // SetKickitStateCommand sends FF for an unchanged level on an enable/disable request.
                val payload = byteArrayOf(slot.toByte(), if (level) updated[0] else -1, updated[1])
                Edit(Field.IMMERSION, payload, updated)
            }
            "denon_spatial" -> {
                if (change !is SettingChange.Toggle || Field.SPATIAL !in values) return null
                val expected = byteArrayOf(if (change.on) 1 else 0)
                Edit(Field.SPATIAL, readParams(Field.SPATIAL) + expected, expected)
            }
            in detectionChoices, "denon_removal_transparency" -> {
                val updated = values[Field.PAUSE]?.copyOf() ?: return null
                if (change.key == "denon_removal_transparency") {
                    if (change !is SettingChange.Toggle) return null
                    updated[3] = if (change.on) 1 else 0
                } else {
                    val index = detectionOptions.indexOf(option).takeIf { it >= 0 } ?: return null
                    updated[detectionChoices.indexOf(change.key)] = index.toByte()
                }
                Edit(Field.PAUSE, updated, updated)
            }
            "denon_prompt", "denon_output" -> {
                // Both settings read 0087. Each setter takes just its own signed byte.
                val output = change.key == "denon_output"
                val choices = if (output) outputs else prompts
                val offset = if (output) 2 else 3
                val updated = values[Field.GAIN]?.copyOf() ?: return null
                if (updated[offset].toInt() !in choices) return null
                val gain = choices.entries.singleOrNull { it.value == option }?.key?.toByte() ?: return null
                updated[offset] = gain
                val command = if (output) DenonCommands.OUTPUT_GAIN else DenonCommands.PROMPT_GAIN
                Edit(Field.GAIN, byteArrayOf(gain), updated, command)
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
            else -> {
                val original = values[Field.BUTTONS] ?: return null
                val updated = buttons.edit(original, change) ?: return null
                Edit(Field.BUTTONS, readParams(Field.BUTTONS) + updated, updated)
            }
        }
    }

    private companion object {
        val detectionChoices = listOf("denon_pause", "denon_resume", "denon_sleep")
        val detectionOptions = listOf("never", "one", "both")
        val prompts = mapOf(-10 to "low", 0 to "medium", 10 to "high")
        val outputs = mapOf(-3 to "limited", 0 to "normal", 6 to "high")
    }
}
