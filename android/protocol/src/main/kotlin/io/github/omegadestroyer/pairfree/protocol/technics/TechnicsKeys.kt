package io.github.omegadestroyer.pairfree.protocol.technics

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.jbl.RacePacket

/** What the capability bytes of command 0 say about the touch controls. */
internal data class TechKeyFlags(
    val customise: Boolean = false,
    /** Noise control can be given to the call gestures (byte 1 bit 6). */
    val callOutside: Boolean = false,
    /** A headset's call button gestures can be set (byte 2 bit 1). */
    val headsetCalls: Boolean = false,
    /** A maximum volume exists, so the app offers the volume and playback actions on the hold gesture (byte 3 bit 0). */
    val safeVolume: Boolean = false,
)

/**
 * The twelve assignments command 25 reads and command 26 writes as one table for each side: general operations (single, double, triple, hold), incoming call
 * (single, unused, unused, hold) and on call (unused, double, triple, hold). The actions offered per gesture are Audio Connect's own menus (KeyCustomizeManager,
 * read from the bytecode: its switches by model, the maximum volume and call-noise capabilities).
 */
internal class TechnicsKeys(private val product: TechnicsProduct) {
    private val sides = mutableMapOf<Int, ByteArray>()
    var flags = TechKeyFlags()

    val readable: Boolean get() = flags.customise && product.hasTouchCustomise
    val count: Int get() = if (product.earbuds) 2 else 1
    val present: Boolean get() = sides.isNotEmpty()

    fun read(data: ByteArray): Boolean {
        val side = data.u8(0)
        if (side !in 0 until count || data.u8(1) != 0 || data.size != 14) return false
        sides[side] = data.copyOfRange(2, 14)
        return true
    }

    /** The actions the app's own menu offers for [slot], as raw values in the menu's order. */
    internal fun options(slot: Int): List<Int> = if (!product.earbuds) headset(slot) else earbud(slot)

    private fun headset(slot: Int): List<Int> = when {
        slot in 1..2 -> OUTSIDE + 0
        !flags.headsetCalls -> emptyList()
        slot in 5..6 -> OUTSIDE + 48 + 0
        slot == 7 -> listOf(49, 0)
        slot in 9..10 -> OUTSIDE + 64 + 0
        slot == 11 -> listOf(64, 0)
        else -> emptyList()
    }

    private fun earbud(slot: Int): List<Int> {
        val name = product.name
        val az40 = name == "EAH-AZ40"
        val az70 = name == "EAH-AZ70W"
        val az100 = name == "EAH-AZ100"
        val playback = listOf(16, 17, 18, 19, 20)
        val safe = flags.safeVolume
        val assistant = if (safe) listOf(37) else emptyList()
        // The models before the AZ80 offer no rejecting of an incoming call by a single tap, and none of answering by a hold.
        val early = az40 || az70 || name == "EAH-AZ60"
        return when (slot) {
            0, 1, 2 -> when {
                az40 -> playback + listOf(35, 33, 34, 0)
                else -> playback + assistant + listOf(35, 32, 33, 34, 0)
            }
            3 -> when {
                az40 -> listOf(37, 35, 36, 0)
                az70 -> listOf(37, 35, 0)
                else -> (if (safe) playback else emptyList()) + listOf(37, 35) + (if (safe) listOf(32, 33, 34) else emptyList()) + listOf(36, 0)
            }
            4 -> listOf(48) + (if (!early && safe) listOf(49) else emptyList()) + 0
            7 -> (if (!early && safe) listOf(48) else emptyList()) + listOf(49, 0)
            9, 10 -> when {
                az100 -> listOf(65, 66, 19, 20, 35, 32, 33, 34, 64, 0)
                az70 -> listOf(19, 20, 0)
                flags.callOutside -> listOf(65, 66, 19, 20, 35, 32, 33, 34, 64, 0)
                else -> listOf(65, 66, 19, 20, 0)
            }
            11 -> when {
                az100 -> listOf(65, 66, 19, 20, 35, 32, 33, 34, 64, 0)
                az70 -> listOf(64, 0)
                flags.callOutside && safe -> listOf(65, 66, 19, 20, 35, 32, 33, 34, 64, 0)
                flags.callOutside -> listOf(35, 64, 0)
                safe -> listOf(65, 66, 19, 20, 64, 0)
                else -> listOf(64, 0)
            }
            else -> emptyList()
        }.filter { product.anc || it != 32 }
    }

    /** The option name of a raw action; 66 is the call noise of older models and the AZ100's Voice Focus AI. */
    private fun option(value: Int): String? = when (value) {
        66 -> if (product.hasVoiceFocus) "tech_focus_ai" else "tech_call_noise"
        else -> ACTIONS[value]
    }

    private fun key(side: Int, slot: Int): String = "tech_key_${if (!product.earbuds) "button" else if (side == 0) "left" else "right"}_$slot"

    fun group(): SettingGroup? {
        if (!readable) return null
        val rows = sides.entries.sortedBy { it.key }.flatMap { (side, map) ->
            map.indices.mapNotNull { slot ->
                val allowed = options(slot)
                val current = option(map.u8(slot))
                if (allowed.isEmpty() || current == null) null
                else Setting.Choice(key(side, slot), current, allowed.mapNotNull(::option))
            }
        }
        return rows.takeIf { it.isNotEmpty() }?.let { SettingGroup("tech_controls", SettingTab.CONTROLS, it) }
    }

    fun edit(change: SettingChange): TechEdit? {
        val option = (change as? SettingChange.Choice)?.option ?: return null
        val slot = change.key.substringAfterLast('_').toIntOrNull()?.takeIf { it in 0..11 } ?: return null
        val side = sides.keys.firstOrNull { key(it, slot) == change.key } ?: return null
        val action = options(slot).firstOrNull { option(it) == option } ?: return null
        val updated = sides.getValue(side).copyOf()
        updated[slot] = action.toByte()
        sides[side] = updated
        val prefix = techBytes(side, 0)
        return TechEdit(RacePacket(TechnicsCommand.SET_KEYMAP, prefix + updated), RacePacket(TechnicsCommand.GET_KEYMAP, prefix))
    }

    /** "Restore customized touch sensor settings to factory defaults": the touch table alone, side by side (command 1B); the keys are read again after. */
    fun reset(): List<RacePacket> = sides.keys.sorted().map { RacePacket.of(TechnicsCommand.INIT_KEYMAP, it, 0) }

    private companion object {
        val OUTSIDE = listOf(35, 32, 33, 34)
        val ACTIONS = mapOf(
            0 to "tech_none", 16 to "tech_play", 17 to "tech_previous", 18 to "tech_next",
            19 to "tech_volume_down", 20 to "tech_volume_up", 32 to "tech_anc", 33 to "tech_ambient",
            34 to "tech_off", 35 to "tech_cycle", 36 to "tech_power_action", 37 to "tech_assistant",
            38 to "tech_google", 39 to "tech_spatial", 40 to "tech_leakage",
            48 to "tech_answer", 49 to "tech_reject", 64 to "tech_end", 65 to "tech_mute",
        )
    }
}
