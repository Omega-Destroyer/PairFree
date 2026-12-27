package io.github.omegadestroyer.pairfree.protocol.widget

import io.github.omegadestroyer.pairfree.protocol.BatteryLevel
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.Value

// The home screen widget's logic that needs no Android (docs/DESIGN.md, Widget).

/** A sub-mode fixed in a noise choice, such as Cancelling in its Adaptive scene. */
public sealed interface Sub {
    /** SOUNDPEATS: a code of [command], `ANC_LEVEL` (scene) or `TRANSPARENCY_LEVEL`, sent as a SET of that command. */
    public data class Level(val command: Command, val code: Int) : Sub

    /** Every other brand: the [option] of the brand's setting row [key], sent as the Controls tab sends it. */
    public data class Row(val key: String, val option: String) : Sub

    /** A brand's strength slider (a `Setting.Level` row [key]) at [value], sent as the Controls tab sends it. */
    public data class Step(val key: String, val value: Int) : Sub
}

/** One noise state a widget button sets: [mode] (`off`, `anc` or `transparency`, the names of `Command.ANC_MODE`) and an optional fixed [sub]. */
public data class NoiseChoice(val mode: String, val sub: Sub? = null) {
    public val modeValue: Int get() = Command.ANC_MODE.labels.entries.first { it.value == mode }.key

    /** True when the earbuds are in this mode and, if a sub-mode is fixed, in that one ([rows]: the brand's current setting rows). */
    public fun isActive(state: EarbudState, rows: List<Setting>): Boolean =
        state.number(Command.ANC_MODE) == modeValue && when (sub) {
            null -> true
            is Sub.Level -> state.levels(sub.command).any { it.code == sub.code && it.active }
            is Sub.Row -> rows.any { it.key == sub.key && (it as? Setting.Choice)?.value == sub.option }
            is Sub.Step -> rows.any { it.key == sub.key && (it as? Setting.Level)?.value == sub.value }
        }
}

/** What one of a widget's eight buttons does. */
public sealed interface WidgetSlot {
    public data object Empty : WidgetSlot
    public data class Noise(val choice: NoiseChoice) : WidgetSlot
    public data class NoiseCycle(val choices: List<NoiseChoice>) : WidgetSlot
    public data class Eq(val profileId: String) : WidgetSlot
    public data class EqCycle(val profileIds: List<String>) : WidgetSlot

    /** Asks Android to play through the earbuds (issue 48): no channel to the earbuds is needed, so it works while they are only paired. */
    public data object UseForSound : WidgetSlot

    /** Shows the battery levels the earbuds last reported (issue 527); a tap opens the channel, which reads them. */
    public data object Battery : WidgetSlot

    /** A switch the earbuds offer, turned the other way on each tap (issue 72): [key] is a [ToggleKeys] key. */
    public data class Toggle(val key: String) : WidgetSlot
}

/**
 * The switches a button of the widget or of the notification can be set to (issue 72, owner 2026-11-24: almost any toggle a device offers). A key is a
 * brand's own switch row (its [Setting.Toggle] key) or, with the prefix [COMMAND], one of the shared switches by its [Command] name (`cmd:GAME_MODE`).
 */
public object ToggleKeys {
    public const val COMMAND: String = "cmd:"

    /** The shared switch a key names, or null for a brand's own row. */
    public fun commandOf(key: String): Command? =
        if (key.startsWith(COMMAND)) Command.entries.firstOrNull { it.name == key.removePrefix(COMMAND) } else null

    public fun keyOf(command: Command): String = COMMAND + command.name

    /**
     * Every switch the earbuds offer now with whether it is on: the shared ones ([offers] says whether the model has it) and the brand's rows that
     * are enabled. The order is the shared ones first, then the rows in the screens' order.
     */
    public fun offered(state: EarbudState, groups: List<io.github.omegadestroyer.pairfree.protocol.SettingGroup>, offers: (Command) -> Boolean): List<Pair<String, Boolean>> =
        buildList {
            for (c in Command.entries) state.switch(c)?.let { on -> if (offers(c)) add(keyOf(c) to on) }
            for (g in groups) for (s in g.settings) if (s is Setting.Toggle && s.enabled && none { it.first == s.key }) add(s.key to s.on)
        }
}

/** The battery levels a widget shows, kept as text because the channel is closed most of the time: "98/100,3/5,": left, right and case, empty while unknown. */
public object BatteryNote {
    private val PARTS = listOf(Command.BATTERY_LEFT, Command.BATTERY_RIGHT, Command.BATTERY_CASE)

    /** The levels in [state], and those in [kept] for a part [state] has no level of; null when neither has one. */
    public fun of(state: EarbudState, kept: String? = null): String? {
        val old = state(kept)
        return PARTS.map { part -> listOf(state, old).firstNotNullOfOrNull { s -> s.battery(part)?.takeIf { it.level != null } } }
            .takeIf { levels -> levels.any { it != null } }
            ?.joinToString(",") { battery -> battery?.let { "${it.level}/${it.levels}" }.orEmpty() }
    }

    /** The levels in [text] as the earbuds' state holds them; none from a text that is not one of these. */
    public fun state(text: String?): EarbudState {
        val parts = text?.split(",")?.takeIf { it.size == PARTS.size } ?: return EarbudState()
        return EarbudState(
            buildMap {
                PARTS.zip(parts).forEach { (command, part) ->
                    val numbers = part.split("/").mapNotNull(String::toIntOrNull)
                    if (numbers.size == 2 && numbers[1] > 0) {
                        put(command, if (numbers[1] == BatteryLevel.PERCENT) Value.Number(numbers[0]) else Value.Steps(numbers[0], numbers[1]))
                    }
                }
            },
        )
    }
}

/** The widget's grid: eight slots, slots 0 to 3 the first row and 4 to 7 the second. */
public object WidgetGrid {
    public const val SLOTS: Int = 8
    public const val PER_ROW: Int = 4

    /** The slots a widget [cols] cells wide and [rows] tall shows. */
    public fun visibleSlots(cols: Int, rows: Int): List<Int> {
        val c = cols.coerceIn(1, PER_ROW)
        return (0 until c).toList() + if (rows >= 2) (PER_ROW until PER_ROW + c).toList() else emptyList()
    }

    /** The width in dp at which a launcher gives a widget [cols] cells, a little under its 73n - 16. */
    public fun minWidthDp(cols: Int): Float = 73f * cols - 24f

    public fun minHeightDp(rows: Int): Float = if (rows >= 2) 160f else 40f
}

public object WidgetCycle {
    /**
     * The choice after the one the earbuds are in. A choice with a fixed sub-mode that matches wins over a bare mode of the
     * same kind; when none matches, the first.
     */
    public fun nextNoise(choices: List<NoiseChoice>, state: EarbudState, rows: List<Setting>): NoiseChoice {
        val exact = choices.indexOfFirst { it.sub != null && it.isActive(state, rows) }
        val i = if (exact >= 0) exact else choices.indexOfFirst { it.isActive(state, rows) }
        return choices[(i + 1) % choices.size]
    }

    /** The profile after [selectedId]; the first when it is none of [ids]. */
    public fun nextEq(ids: List<String>, selectedId: String?): String = ids[(ids.indexOf(selectedId) + 1) % ids.size]
}
