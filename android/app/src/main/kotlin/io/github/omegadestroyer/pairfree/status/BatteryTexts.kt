package io.github.omegadestroyer.pairfree.status

import android.content.Context
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.protocol.BatteryLevel
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState

/**
 * The battery as the notification and the widget write it: percent, or steps such as 3/5, each with its side; null while it is not reported. [only] is the
 * left level without its side, for earbuds and headphones that report a single battery.
 */
internal class BatteryTexts(val left: String?, val case: String?, val right: String?, val only: String?) {
    companion object {
        fun of(context: Context, state: EarbudState): BatteryTexts {
            fun text(level: BatteryLevel?): String? {
                val l = level?.level ?: return null
                return if (level.isPercent) "$l%" else "$l/${level.levels}"
            }
            val left = text(state.battery(Command.BATTERY_LEFT))
            return BatteryTexts(
                left?.let { context.getString(R.string.status_battery_left, it) },
                text(state.battery(Command.BATTERY_CASE))?.let { context.getString(R.string.status_battery_case, it) },
                text(state.battery(Command.BATTERY_RIGHT))?.let { context.getString(R.string.status_battery_right, it) },
                left,
            )
        }
    }
}
