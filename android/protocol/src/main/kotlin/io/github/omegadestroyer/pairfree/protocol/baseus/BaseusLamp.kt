package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/** Lighting layouts and values from LampEffectsDataMode in the Baseus app. */
internal class BaseusLamp private constructor(private val style: Style) {
    private var state: LampState? = null

    fun read(payload: ByteArray) {
        if (payload.size != style.size) return
        val mode = payload[0].u8()
        if (mode !in style.modes) return
        val color = payload[1].u8()
        val flash = if (style.flash) payload[2].u8() else null
        val brightness = if (style.brightness) payload.last().u8() else null
        val animatedOnly = style.animatedColor == color
        state = LampState(mode, color.takeIf { it < style.colors } ?: 0,
            if (animatedOnly) style.animatedFlash else if (flash == 1) 1 else 0,
            if (brightness != null && brightness <= MAX_BRIGHTNESS) brightness else 10)
    }

    val group: SettingGroup? get() = state?.let { current ->
        val rows = buildList {
            add(Setting.Choice(MODE, modeName(current.mode), style.modes.map(::modeName)))
            if (current.mode == 1) {
                add(Setting.Choice(if (style == Style.PRESET) PRESET else COLOR, current.color.toString(),
                    (0 until style.colors).map(Int::toString)))
                if (style.flash && current.color != style.animatedColor) {
                    add(Setting.Choice(FLASH, current.flash.toString(), listOf("0", "1")))
                }
                if (style.brightness) add(Setting.Level(BRIGHTNESS, current.brightness, 0, MAX_BRIGHTNESS))
            }
        }
        SettingGroup("baseus_lamp", SettingTab.DEVICE, rows)
    }

    fun change(change: SettingChange): List<ByteArray>? {
        val current = state ?: return null
        val next = when (change) {
            is SettingChange.Choice -> when (change.key) {
                MODE -> {
                    val mode = style.modes.firstOrNull { modeName(it) == change.option } ?: return null
                    if (mode == current.mode) return null
                    LampState(mode, 0, 0, 10)
                }
                PRESET, COLOR -> {
                    if (current.mode != 1 || (change.key == PRESET) != (style == Style.PRESET)) return null
                    val color = change.option.toIntOrNull()?.takeIf { it in 0 until style.colors } ?: return null
                    current.copy(color = color, flash = if (color == style.animatedColor) style.animatedFlash else current.flash)
                }
                FLASH -> {
                    if (current.mode != 1 || !style.flash || current.color == style.animatedColor || change.option !in listOf("0", "1")) return null
                    current.copy(flash = change.option.toInt())
                }
                else -> return null
            }
            is SettingChange.Level -> {
                if (change.key != BRIGHTNESS || current.mode != 1 || !style.brightness || change.value !in 0..MAX_BRIGHTNESS) return null
                current.copy(brightness = change.value)
            }
            else -> return null
        }
        val payload = if (next.mode != 1) pa(next.mode) + ByteArray(style.size - 1) { 0xff.toByte() }
        else pa(next.mode, next.color) +
            (if (style.flash) pa(next.flash) else byteArrayOf()) +
            (if (style.brightness) pa(next.brightness) else byteArrayOf())
        return listOf(ba(0x41) + payload, ba(0x40))
    }

    fun allowed(message: ByteArray): Boolean {
        if (message[1].u8() != 0x41 || !style.brightness) return false
        val brightness = message.last().u8()
        return change(SettingChange.Level(BRIGHTNESS, brightness))?.first()?.contentEquals(message) == true
    }

    private fun modeName(mode: Int): String = when (mode) {
        0 -> if (style == Style.PRESET || style == Style.FIVE_COLORS) "off" else "default"
        1 -> if (style == Style.PRESET) "on" else "custom"
        2 -> "off"
        else -> "smart"
    }

    private data class LampState(val mode: Int, val color: Int, val flash: Int, val brightness: Int)

    private enum class Style(
        val modes: List<Int>,
        val colors: Int,
        val flash: Boolean = false,
        val brightness: Boolean = false,
        val animatedColor: Int? = null,
        val animatedFlash: Int = 0,
    ) {
        PRESET(listOf(0, 1), 4),
        FIVE_COLORS(listOf(0, 1), 5, flash = true),
        EIGHT_COLORS(listOf(0, 1), 8, flash = true, animatedColor = 7, animatedFlash = 1),
        BRIGHTNESS_ONLY(listOf(0, 1), 8, brightness = true),
        BRIGHTNESS_AND_FLASH(listOf(0, 1, 2, 3), 8, flash = true, brightness = true, animatedColor = 7);

        val size: Int get() = 2 + (if (flash) 1 else 0) + (if (brightness) 1 else 0)
    }

    companion object {
        private const val MODE = "baseus_lamp_mode"
        private const val PRESET = "baseus_lamp_preset"
        private const val COLOR = "baseus_lamp_color"
        private const val FLASH = "baseus_lamp_flash"
        private const val BRIGHTNESS = "baseus_lamp_brightness"
        private const val MAX_BRIGHTNESS = 20

        fun forModel(name: String): BaseusLamp? = when (name) {
            "AeQur G10" -> Style.PRESET
            "AeQur GH02" -> Style.FIVE_COLORS
            "AeQur N10" -> Style.EIGHT_COLORS
            "AeQur DS10" -> Style.BRIGHTNESS_ONLY
            "AeQur 30 Air", "AeQur VO20" -> Style.BRIGHTNESS_AND_FLASH
            else -> null
        }?.let(::BaseusLamp)
    }
}
