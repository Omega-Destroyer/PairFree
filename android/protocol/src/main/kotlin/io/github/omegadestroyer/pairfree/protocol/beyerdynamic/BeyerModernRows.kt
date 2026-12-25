package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** Setting rows derived from a successful read, with its matching writer. */
internal class BeyerModernRows(private val product: BeyerProduct, private val values: Map<Int, ByteArray>) {
    private class Row(val setting: Setting, val id: Int, val write: (SettingChange) -> ByteArray?)

    private fun all(): List<Row> = buildList {
        toggle(this, BeyerCmd.LED, "by_led", 0)
        toggle(this, BeyerCmd.PROMPT, "by_voice_prompts", 0)
        toggle(this, BeyerCmd.SIDETONE, "by_sidetone", 0)
        choice(this, BeyerCmd.LATENCY, "by_latency", mapOf(0 to "by_music_mode", 1 to "by_gaming_mode"))
        choice(this, BeyerCmd.BRIGHTNESS, "by_brightness", mapOf(0 to "by_dark", 1 to "by_moderate", 2 to "by_bright"))
        choice(this, BeyerCmd.ADAPTIVE, "by_adaptive", mapOf(0 to "by_non_adaptive", 1 to "by_automatic"))
        choice(this, BeyerCmd.ASSISTANT, "by_voice_assistant", mapOf(0 to "by_default", 1 to "by_none"))
        choice(this, BeyerCmd.LANGUAGE, "by_prompt_language", mapOf(1 to "by_chinese", 2 to "by_english", 3 to "by_german"))
        level(this, BeyerCmd.SIDETONE_GAIN, "by_sidetone_gain", 0..255)
        level(this, BeyerCmd.PROMPT_VOLUME, "by_prompt_volume", 0..255)

        values[BeyerCmd.NAME]?.takeIf { it.size in 1..31 }?.let {
            add(Row(Setting.Text("by_name", it.decodeToString().trimEnd('\u0000'), 31), BeyerCmd.NAME) { change ->
                val option = (change as? SettingChange.Choice)?.option?.trim() ?: return@Row null
                option.encodeToByteArray().takeIf { bytes -> bytes.size in 1..31 && 0.toByte() !in bytes && bytes.size < 32 }
            })
        }
        values[BeyerCmd.TIMER]?.let { data ->
            val minutes = when {
                data.size >= 2 -> data.be16(0)
                data.isNotEmpty() -> data.u8(0)
                else -> return@let
            }
            if (minutes !in 0..65535) return@let
            add(Row(Setting.Level("by_timer", minutes, 0, 65535), BeyerCmd.TIMER) { change ->
                (change as? SettingChange.Level)?.value?.takeIf { it in 0..65535 }?.let { if (it > 255) be16(it) else octets(it) }
            })
        }
        values[BeyerCmd.REMAINING]?.let { data ->
            val h = data.u8(0)
            val m = data.u8(1)
            if (h in 0..254 && m in 0..59) {
                val times = mutableListOf("$h:${m.toString().padStart(2, '0')}")
                val otherH = data.u8(2)
                val otherM = data.u8(3)
                if (otherH in 0..254 && otherM in 0..59) times += "$otherH:${otherM.toString().padStart(2, '0')}"
                add(Row(Setting.Information("by_remaining", times.joinToString(" / ")), BeyerCmd.REMAINING) { null })
            }
        }
        values[BeyerCmd.LE]?.u8(0)?.let { bits ->
            for ((bit, key) in listOf(1 to "by_fast_pair", 2 to "by_le_audio")) {
                add(Row(Setting.Toggle(key, bits and bit == 0), BeyerCmd.LE) { change ->
                    (change as? SettingChange.Toggle)?.let { octets(if (it.on) bits and bit.inv() else bits or bit) }
                })
            }
        }
        packed(this, BeyerCmd.WEAR, 0, WEARING)
        dolby(this)
        packed(this, BeyerCmd.CODEC, 0, mapOf(0 to "by_ldac"))
        if (values[BeyerCmd.PROMPT_TYPES]?.u8(0) == 0) {
            packed(this, BeyerCmd.PROMPT_TYPES, 0, if (product.id == 1) PROMPTS_2 else PROMPTS_1, 1)
        }
        keyRows(this)
    }

    private fun toggle(out: MutableList<Row>, id: Int, key: String, on: Int) {
        val bit = values[id]?.u8(0)?.takeIf { it in 0..1 } ?: return
        out += Row(Setting.Toggle(key, bit == on), id) { c -> (c as? SettingChange.Toggle)?.let { octets(if (it.on) on else 1 - on) } }
    }

    private fun level(out: MutableList<Row>, id: Int, key: String, range: IntRange) {
        val n = values[id]?.u8(0)?.takeIf { it in range } ?: return
        out += Row(Setting.Level(key, n, range.first, range.last), id) { c ->
            (c as? SettingChange.Level)?.value?.takeIf { it in range }?.let { octets(it) }
        }
    }

    private fun choice(out: MutableList<Row>, id: Int, key: String, options: Map<Int, String>) {
        val n = values[id]?.u8(0) ?: return
        val label = options[n] ?: return
        out += Row(Setting.Choice(key, label, options.values.toList()), id) { c ->
            (c as? SettingChange.Choice)?.option?.let { name -> options.entries.firstOrNull { it.value == name }?.key?.let { octets(it) } }
        }
    }

    private fun packed(out: MutableList<Row>, id: Int, on: Int, labels: Map<Int, String>, offset: Int = 0) {
        val payload = values[id] ?: return
        for (i in offset until payload.size) {
            val field = payload.u8(i) ushr 2
            val status = payload.u8(i) and 3
            val key = labels[field] ?: continue
            if (status !in 0..1) continue
            out += Row(Setting.Toggle(key, status == on), id) { c ->
                (c as? SettingChange.Toggle)?.let { change ->
                    if (id == BeyerCmd.PROMPT_TYPES) {
                        payload.copyOf().also { it[i] = ((field shl 2) or if (change.on) on else 1 - on).toByte() }
                    } else octets((field shl 2) or if (change.on) on else 1 - on)
                }
            }
        }
    }

    private fun keyRows(out: MutableList<Row>) {
        val payload = values[BeyerCmd.KEYS] ?: return
        if (product.keys == BeyerKeys.EAR_V1) {
            if (payload.size != 4) return
            // nibble positions: left single, left long, left double, left triple, then the same on the right.
            for (pos in 0..7) {
                val (gesture, rawActions) = NIBBLES[pos % 4]
                val side = pos / 4
                val byteIndex = pos / 2
                val shift = if (pos % 2 == 0) 4 else 0
                val nibble = (payload.u8(byteIndex) ushr shift) and 15
                val selected = rawActions.getOrNull(nibble) ?: continue
                val allowedByModel = product.gestureActions[(side shl 5) or gesture].orEmpty()
                val filtered = rawActions.let { list ->
                    if (allowedByModel.isEmpty()) list else list.filter { ACTIONS.indexOf(it) in allowedByModel }
                }
                val allowed = filtered.ifEmpty { rawActions }
                addKey(out, side, gesture, selected, allowed) { new ->
                    val raw = rawActions.indexOf(new)
                    payload.copyOf().also {
                        it[byteIndex] = ((payload.u8(byteIndex) and (15 shl shift).inv()) or (raw shl shift)).toByte()
                    }
                }
            }
            return
        }
        if (product.keys == BeyerKeys.NONE || payload.size % 2 != 0) return
        for (i in payload.indices step 2) {
            val code = payload.u8(i)
            val target = code ushr 5
            val pattern = code and 31
            val currentValue = payload.u8(i + 1)
            val maxTarget = if (product.keys == BeyerKeys.MFB) 2 else 1
            if (target !in 0..maxTarget || pattern !in 0..6 || currentValue !in ACTIONS.indices) continue
            val offered = product.gestureActions[code].orEmpty()
            if (offered.isEmpty()) continue
            val allowed = offered.filter { it in ACTIONS.indices }.map(ACTIONS::get)
            if (allowed.isEmpty()) continue
            addKey(out, target, pattern, ACTIONS[currentValue], allowed) { action ->
                val newValue = ACTIONS.indexOf(action)
                payload.copyOf().also { it[i + 1] = newValue.toByte() }
            }
        }
    }

    private fun dolby(out: MutableList<Row>) {
        val config = values[BeyerCmd.DOLBY] ?: return
        val stereo = config.firstOrNull { (it.toInt() and 255) ushr 2 == 0 }?.toInt()?.and(3)?.takeIf { it <= 2 } ?: return
        val head = config.firstOrNull { (it.toInt() and 255) ushr 2 == 1 }?.toInt()?.and(3)?.takeIf { it <= 1 } ?: return
        val enabled = if (stereo == 2) 2 else 1
        out += Row(Setting.Toggle("by_dolby", stereo != 0), BeyerCmd.DOLBY) { change ->
            (change as? SettingChange.Toggle)?.let { if (it.on) octets(enabled, 4 or head) else octets(0, 4) }
        }
        out += Row(Setting.Toggle("by_head_tracking", head == 1), BeyerCmd.DOLBY) { change ->
            (change as? SettingChange.Toggle)?.let { if (it.on) octets(enabled, 5) else octets(stereo, 4) }
        }
    }

    private fun addKey(out: MutableList<Row>, target: Int, pattern: Int, selected: String, actions: List<String>, encode: (String) -> ByteArray) {
        val location = if (product.keys == BeyerKeys.MFB) listOf("mfb", "plus", "minus")[target] else listOf("left", "right")[target]
        out += Row(Setting.Choice("by_key_${location}_$pattern", selected, actions), BeyerCmd.KEYS) { change ->
            val new = (change as? SettingChange.Choice)?.option
            if (new != null && new in actions) encode(new) else null
        }
    }

    val groups: List<SettingGroup> get() {
        val rows = all()
        val (controls, device) = rows.map { it.setting }.partition { it.key.startsWith("by_key_") }
        return listOf(
            SettingGroup("by_device", SettingTab.DEVICE, device),
            SettingGroup("by_controls", SettingTab.CONTROLS, controls),
        ).filter { it.settings.isNotEmpty() }
    }

    fun write(change: SettingChange): Pair<Int, ByteArray>? {
        val row = all().firstOrNull { it.setting.key == change.key } ?: return null
        return row.write(change)?.let { row.id to it }
    }

    private companion object {
        val ACTIONS = listOf("by_none", "by_play", "by_next", "by_previous", "by_assistant", "by_volume_up", "by_volume_down", "by_cycle_anc", "by_transparency", "by_source")
        val NIBBLES = listOf(
            0 to listOf("by_play", "by_none"),
            3 to listOf("by_assistant", "by_none", "by_volume_up", "by_volume_down"),
            1 to listOf("by_next", "by_play", "by_previous", "by_none", "by_assistant", "by_cycle_anc"),
            2 to listOf("by_previous", "by_play", "by_next", "by_none", "by_assistant", "by_cycle_anc"),
        )
        val WEARING = listOf("by_wear_pause", "by_wear_hangup", "by_wear_touch", "by_wear_auto_pause", "by_wear_auto_play", "by_wear_enable", "by_wear_anc").mapIndexed { i, key -> i to key }.toMap()
        val PROMPTS_1 = listOf("power_off", "power_on", "battery_low", "anc_on", "transparency", "anc_off", "pairing", "connected", "volume_max", "volume_min", "ringtone", "single", "double", "triple", "ear_connected", "hold", "ear_disconnected").mapIndexed { i, key -> i to "by_prompt_$key" }.toMap()
        val PROMPTS_2 = listOf("power", "battery", "bluetooth", "anc", "codec", "connection", "transparency", "sidetone", "microphone").mapIndexed { i, key -> (i + 1) to "by_prompt_$key" }.toMap()
    }
}
