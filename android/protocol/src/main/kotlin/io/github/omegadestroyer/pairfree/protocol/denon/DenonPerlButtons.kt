package io.github.omegadestroyer.pairfree.protocol.denon

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** The Denon firmware range uses the eight-action form of GetButtonConfigurationCommand on both PerL models. */
internal class DenonPerlButtons(pro: Boolean) {
    // Wire order alternates left/right; tap and hold precedes triple tap.
    private val keys = listOf("tap", "double", "tap_hold", "triple").flatMap { listOf("denon_left_$it", "denon_right_$it") }
    private val actions = buildMap {
        put(0x00, "none")
        put(0x01, "media_calls")
        put(0x02, "play_pause")
        put(0x12, "media_answer")
        put(0x0a, "previous")
        put(0x0b, "next")
        put(0x0c, "up")
        put(0x0d, "down")
        put(0x13, "assistant")
        put(0x08, "transparency")
        put(0x15, "transparency_pause")
        put(0x03, "immersion")
        put(0x16, "more_immersion")
        put(0x17, "less_immersion")
        if (pro) put(0x18, "spatial")
    }

    fun valid(data: ByteArray): Boolean = data.size == keys.size && data.all { it.toInt() in actions }

    private fun options(index: Int) = actions.values.filterNot { index in 4..5 && it == "spatial" }

    fun groups(data: ByteArray): List<SettingGroup> = listOf("denon_left", "denon_right").mapIndexed { side, group ->
        SettingGroup(group, SettingTab.CONTROLS, listOf(0, 2, 6, 4).map { base ->
            val index = base + side
            Setting.Choice(keys[index], actions.getValue(data[index].toInt()), options(index))
        })
    }

    fun edit(data: ByteArray, change: SettingChange): ByteArray? {
        val index = keys.indexOf(change.key)
        if (index < 0 || change !is SettingChange.Choice || change.option !in options(index)) return null
        val code = actions.entries.single { it.value == change.option }.key
        return data.copyOf().apply { this[index] = code.toByte() }
    }
}
