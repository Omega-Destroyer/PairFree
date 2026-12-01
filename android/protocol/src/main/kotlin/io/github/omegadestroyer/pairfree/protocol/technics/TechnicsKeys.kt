package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** The 12 assignments that the SDK returns and writes as one table for each side. */
internal class TechnicsKeys(private val product: TechnicsProduct) {
    private val sides = mutableMapOf<Int, ByteArray>()
    var overEarCallEdit = false
    var inCallNoise = false

    fun read(data: ByteArray): Boolean {
        val side = data.u8(0)
        if (side !in 0..(if (product.earbuds) 1 else 0) || data.u8(1) != 0 || data.size != 14) return false
        sides[side] = data.copyOfRange(2, 14)
        return true
    }

    private fun options(slot: Int): List<Int> = when {
        product.earbuds && slot in 0..3 -> listOf(0, 16, 17, 18, 19, 20, 32, 33, 34, 35, 37) +
            if (product.generation >= 4) listOf(39) else emptyList()
        product.earbuds && slot in listOf(4, 7) -> listOf(0, 48, 49)
        product.earbuds && slot in 9..11 -> listOf(0, 64, 65, 19, 20, 66) +
            if (inCallNoise) listOf(32, 33, 34, 35) else emptyList()
        !product.earbuds && slot in 1..2 -> listOf(0, 32, 33, 34, 35)
        !product.earbuds && overEarCallEdit && slot in 5..6 -> listOf(0, 32, 33, 34, 35, 48)
        !product.earbuds && overEarCallEdit && slot == 7 -> listOf(0, 49)
        !product.earbuds && overEarCallEdit && slot in 9..10 -> listOf(0, 32, 33, 34, 35, 64)
        !product.earbuds && overEarCallEdit && slot == 11 -> listOf(0, 64)
        else -> emptyList()
    }.filter { product.anc || it != 32 }

    private fun key(side: Int, slot: Int): String = "tech_key_${if (!product.earbuds) "button" else if (side == 0) "left" else "right"}_$slot"

    fun group(): SettingGroup? {
        val rows = sides.entries.sortedBy { it.key }.flatMap { (side, map) ->
            map.indices.mapNotNull { slot ->
                val allowed = options(slot)
                val current = ACTIONS[map.u8(slot)]
                if (allowed.isEmpty() || current == null) null
                else Setting.Choice(key(side, slot), current, allowed.map(ACTIONS::getValue))
            }
        }
        return rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("tech_controls", SettingTab.CONTROLS, it) }
    }

    fun edit(change: SettingChange): TechEdit? {
        val option = (change as? SettingChange.Choice)?.option ?: return null
        val action = ACTIONS.entries.firstOrNull { it.value == option }?.key ?: return null
        val slot = change.key.substringAfterLast('_').toIntOrNull()?.takeIf { it in 0..11 } ?: return null
        val side = sides.keys.firstOrNull { key(it, slot) == change.key } ?: return null
        if (action !in options(slot)) return null
        val updated = sides.getValue(side).copyOf()
        updated[slot] = action.toByte()
        sides[side] = updated
        val prefix = techBytes(side, 0)
        return TechEdit(RacePacket(26, prefix + updated), RacePacket(25, prefix))
    }

    private companion object {
        val ACTIONS = mapOf(
            0 to "tech_none", 16 to "tech_play", 17 to "tech_previous", 18 to "tech_next",
            19 to "tech_volume_down", 20 to "tech_volume_up", 32 to "tech_anc", 33 to "tech_ambient",
            34 to "tech_off", 35 to "tech_cycle", 36 to "tech_power_action", 37 to "tech_assistant",
            38 to "tech_google", 39 to "tech_spatial", 40 to "tech_leakage",
            48 to "tech_answer", 49 to "tech_reject", 64 to "tech_end", 65 to "tech_mute", 66 to "tech_call_noise",
        )
    }
}
