package io.github.omegadestroyer.pairfree.protocol.beyerdynamic

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.skullcandy.BragiField
import io.github.omegadestroyer.pairfree.protocol.skullcandy.field
import io.github.omegadestroyer.pairfree.protocol.skullcandy.fields

internal class BeyerBhpRows(
    private val values: Map<Int, BragiField>,
    private val meta: List<BragiField>,
    private val earPatron: Int?,
    private val editable: Boolean,
) {
    private class Row(val id: Int, val setting: Setting, val encode: (SettingChange) -> ByteArray?)

    private fun rows(): List<Row> {
        if (!editable) return emptyList()
        return buildList {
            toggle(this, 4, "by_prompt", inverted = true)
            toggle(this, 7, "by_mimi")
            toggle(this, 9, "by_sidetone")
            toggle(this, 11, "by_earpatron", inverted = true)
            toggle(this, 12, "by_enhancement")
            toggle(this, 14, "by_gaming")
            toggle(this, 19, "by_timer_anc")
            toggle(this, 22, "by_out_of_ear_pause", inverted = true)
            toggle(this, 23, "by_disable_touch")
            choice(this, 2, "by_language", mapOf(0 to "by_english", 1 to "by_german"))
            choice(this, 5, "by_voice_assistant", mapOf(0 to "by_default", 1 to "by_none", 2 to "by_alexa"))
            choice(this, 21, "by_multipoint", mapOf(0 to "by_single_point", 1 to "by_multi_point", 2 to "by_barge_in"))
            brightness(this)
            level(this, 6, "by_mimi_intensity", 0..100)
            shutdown(this)
            level(this, 24, "by_volume_steps", 1..100)
            promptGroups(this)
        }
    }

    private fun toggle(out: MutableList<Row>, id: Int, key: String, inverted: Boolean = false) {
        val value = values[id]?.bool() ?: return
        out += Row(id, Setting.Toggle(key, value xor inverted)) { change ->
            (change as? SettingChange.Toggle)?.let { protoInt(id, if (it.on xor inverted) 1 else 0) }
        }
    }

    private fun choice(out: MutableList<Row>, id: Int, key: String, options: Map<Int, String>) {
        val current = values[id]?.int() ?: return
        val mask = meta.message(id)?.number(1)
        val allowed = options.filterKeys { mask == null || mask and (1 shl it) != 0 }
        if (allowed.isEmpty()) return
        out += Row(id, Setting.Choice(key, options[current], allowed.values.toList())) { change ->
            val choice = (change as? SettingChange.Choice)?.option
            allowed.entries.firstOrNull { it.value == choice }?.key?.let { protoInt(id, it) }
        }
    }

    /** MIY's LED dimming levels 0..9 map to three choices on read, and are written as 5/2/0 (the app's canonical levels). */
    private fun brightness(out: MutableList<Row>) {
        val current = when (values[3]?.int()) {
            0, 1 -> "by_high"
            2, 3, 4 -> "by_medium"
            5, 6, 7, 8, 9 -> "by_low"
            else -> return
        }
        val options = listOf("by_high", "by_medium", "by_low")
        val written = mapOf("by_low" to 0, "by_medium" to 2, "by_high" to 5)
        out += Row(3, Setting.Choice("by_brightness", current, options)) { change ->
            (change as? SettingChange.Choice)?.option?.takeIf { it in options }?.let { protoInt(3, written.getValue(it)) }
        }
    }

    /** Automatic shutdown reads 0 Off, 1..5 Fast, 6..15 Medium and above 15 Slow; writes 0/5/15/30. */
    private fun shutdown(out: MutableList<Row>) {
        val current = when (values[20]?.int()) {
            0 -> "by_shutdown_off"
            in 1..5 -> "by_shutdown_fast"
            in 6..15 -> "by_shutdown_medium"
            null -> return
            else -> "by_shutdown_slow"
        }
        val options = listOf("by_shutdown_off", "by_shutdown_fast", "by_shutdown_medium", "by_shutdown_slow")
        val written = mapOf("by_shutdown_off" to 0, "by_shutdown_fast" to 5, "by_shutdown_medium" to 15, "by_shutdown_slow" to 30)
        out += Row(20, Setting.Choice("by_shutdown", current, options)) { change ->
            (change as? SettingChange.Choice)?.option?.takeIf { it in options }?.let { protoInt(20, written.getValue(it)) }
        }
    }

    /** BHP's vp_group_disable is a submessage of disable flags (fields 2..5), not a bitmask. */
    private fun promptGroups(out: MutableList<Row>) {
        val group = values[8]?.message() ?: return
        val disabled = { field: Int, fallback: Boolean -> group.field(field)?.bool() ?: fallback }
        for ((field, key) in VPN_GROUPS) {
            val fallback = field == 4
            out += Row(8, Setting.Toggle(key, !disabled(field, fallback))) { change ->
                val toggle = change as? SettingChange.Toggle ?: return@Row null
                val next = VPN_GROUPS.associate { (f, _) ->
                    val off = if (f == field) !toggle.on else disabled(f, f == 4)
                    f to protoInt(f, if (off) 1 else 0)
                }
                protoMessage(8, next.getValue(2) + next.getValue(3) + next.getValue(4) + next.getValue(5))
            }
        }
    }

    private fun level(out: MutableList<Row>, id: Int, key: String, fallback: IntRange) {
        val current = values[id]?.int() ?: return
        val limits = meta.message(id)
        val min = limits?.number(1) ?: fallback.first
        val max = limits?.number(2) ?: fallback.last
        if (min < 0 || max > 65535 || current !in min..max || min == max) return
        out += Row(id, Setting.Level(key, current, min, max)) { change ->
            (change as? SettingChange.Level)?.value?.takeIf { it in min..max }?.let { protoInt(id, it) }
        }
    }

    val groups: List<SettingGroup> get() = buildList {
        val all = rows().map { it.setting }.toMutableList()
        earPatron?.takeIf { it >= 0 }?.let { all += Setting.Information("by_earpatron_level", "$it%") }
        if (all.isNotEmpty()) add(SettingGroup("by_device", SettingTab.DEVICE, all))
    }

    fun write(change: SettingChange): Pair<Int, ByteArray>? {
        val row = rows().firstOrNull { it.setting.key == change.key } ?: return null
        return row.encode(change)?.let { row.id to it }
    }

    private companion object {
        val VPN_GROUPS = listOf(2 to "by_vp_battery", 3 to "by_vp_bluetooth", 4 to "by_vp_codec", 5 to "by_vp_anc")
    }
}

/** A chunked MIY mapping. Rewrites one event while preserving every other slot and state mask. */
internal class BeyerBhpKeys {
    private var statesByEvent = emptyList<Int>()
    private var supportedSides: Int? = null
    private var supportedPatterns: Int? = null
    private var maxEntries = 0
    private var perChunk = 0
    private var complete = false
    private val loading = mutableListOf<Entry>()
    private var entries = emptyList<Entry>()

    fun readMeta(meta: List<BragiField>) {
        statesByEvent = meta.numbers(1)
        supportedSides = meta.number(2)
        supportedPatterns = meta.number(3)
        maxEntries = meta.number(4) ?: 0
        perChunk = meta.number(5) ?: 0
    }

    fun read(payload: List<BragiField>, last: Boolean) {
        val config = payload.message(1) ?: return
        if (complete) {
            complete = false
            loading.clear()
        }
        for (field in config.fields(1)) {
            val parsed = field.message() ?: continue
            loading += Entry(parsed.number(1) ?: 0, parsed.number(2) ?: 0, parsed.number(3) ?: 0, parsed.number(4) ?: 0, field.data)
        }
        if (last) {
            complete = true
            entries = loading.toList()
        }
    }

    private fun actions(entry: Entry): List<Int> {
        if (entry.mask == 0 || entry.pattern !in setOf(0, 1, 2, 3, 4, 6) || entry.side !in 0..2) return emptyList()
        if (supportedSides?.let { it and (1 shl entry.side) == 0 } == true ||
            supportedPatterns?.let { it and (1 shl entry.pattern) == 0 } == true) return emptyList()
        return ACTIONS.indices.filter { id ->
            val allowed = statesByEvent.getOrNull(id) ?: return@filter false
            allowed and entry.mask == entry.mask
        }
    }

    private fun key(index: Int, entry: Entry): String =
        "by_bhp_key_${listOf("any", "right", "left")[entry.side]}_${entry.pattern}_${entry.mask}_$index"

    val group: SettingGroup?
        get() {
            if (!complete || perChunk <= 0 || entries.size !in 1..maxEntries) return null
            val rows = entries.mapIndexedNotNull { index, entry ->
                val offered = actions(entry)
                if (offered.isEmpty()) null else Setting.Choice(key(index, entry), ACTIONS.getOrNull(entry.event), offered.map(ACTIONS::get))
            }
            return rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("by_controls", SettingTab.CONTROLS, it) }
        }

    fun write(change: SettingChange, maxPayload: Int): List<ByteArray>? {
        if (!complete || perChunk <= 0 || entries.size !in 1..maxEntries || change !is SettingChange.Choice) return null
        val index = change.key.substringAfterLast('_').toIntOrNull() ?: return null
        val entry = entries.getOrNull(index) ?: return null
        val action = ACTIONS.indexOf(change.option)
        if (action !in actions(entry) || change.key != key(index, entry)) return null
        val replacement = protoInt(1, entry.pattern) + protoInt(2, entry.side) + protoInt(3, entry.mask) + protoInt(4, action)
        val data = entries.toMutableList()
        data[index] = entry.copy(event = action, data = replacement)
        val packets = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < data.size) {
            var count = minOf(perChunk, data.size - offset)
            var packet: ByteArray
            while (true) {
                val end = offset + count
                val items = data.subList(offset, end).fold(byteArrayOf()) { body, e -> body + protoMessage(1, e.data) }
                packet = protoMessage(16, protoMessage(1, items + protoInt(2, offset) + protoInt(3, if (end == data.size) 1 else 0)))
                if (packet.size <= maxPayload) break
                if (--count == 0) return null
            }
            packets += packet
            offset += count
        }
        entries = data
        return packets
    }

    private data class Entry(val pattern: Int, val side: Int, val mask: Int, val event: Int, val data: ByteArray)

    private companion object {
        val ACTIONS = listOf("by_bhp_none", "by_bhp_play", "by_bhp_next", "by_bhp_previous", "by_bhp_volume_up", "by_bhp_volume_down",
            "by_bhp_accept", "by_bhp_reject", "by_bhp_end_call", "by_bhp_cycle_call", "by_bhp_assistant", "by_bhp_assistant_abort", "by_bhp_cycle_anc")
    }
}
