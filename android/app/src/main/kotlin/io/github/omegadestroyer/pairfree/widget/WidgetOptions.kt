package io.github.omegadestroyer.pairfree.widget

import android.content.Context
import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.brands.Brands
import io.github.omegadestroyer.pairfree.brands.BoseSpec
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.EqTarget
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.eq.EqProfile
import io.github.omegadestroyer.pairfree.eq.Equalizer
import io.github.omegadestroyer.pairfree.ui.presetLabel
import io.github.omegadestroyer.pairfree.ui.NoiseMode
import io.github.omegadestroyer.pairfree.hub
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.EqLayout
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.protocol.widget.Sub
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetGrid
import io.github.omegadestroyer.pairfree.protocol.widget.WidgetSlot
import io.github.omegadestroyer.pairfree.brands.modelOf

/**
 * What a widget button can be set to for one pair of earbuds. [noise] and [eq] may be empty; [needsConnection] says the
 * earbuds have choices PairFree only learns while connected, and has not yet.
 */
data class WidgetChoices(val noise: List<NoiseChoice>, val eq: List<Pair<String, String>>, val needsConnection: Boolean, val toggles: List<String> = emptyList(), val battery: Boolean = false)

/**
 * The widget's choices for a paired pair of earbuds, built from the tables compiled into the app and the user's saved EQ
 * curves, so the widget can be set up without connecting (owner, 2026-11-07). Where a brand's table does not say
 * (docs/DESIGN.md, Widget), it falls back to what these earbuds showed while connected ([WidgetCache]).
 */
object WidgetOptions {
    private val OFF = NoiseChoice("off")

    fun of(context: Context, device: Paired): WidgetChoices {
        val hub = context.hub
        val cache = WidgetCache.load(hub.prefs, device.address)
        val noise = noiseChoicesOrNull(context, device)
        val eq = eqOffline(device)?.let { (layout, target) ->
            val code = modelOf(device, EarbudState())?.code
            Equalizer.builtIns(layout, target) + code?.let { hub.equalizer.loadProfiles(it, layout) }.orEmpty()
        }?.map { it.id to it.name } ?: cache?.eq
        // Stock and the presets in the app's language; the ids, which the buttons keep, are untouched.
        val shown = eq?.map { (id, name) ->
            id to when {
                id == EqProfile.STOCK -> context.getString(R.string.eq_stock)
                id.startsWith(EqProfile.PRESET) -> context.presetLabel(name)
                else -> name
            }
        }
        val noiseUnknown = noise == null && brandMayHaveNoise(device)
        val eqUnknown = eq == null && brandMayHaveEq(device)
        // The switches the earbuds offered while connected (issue 72): only they can tell, so a pair never connected has none yet.
        val toggles = WidgetToggles.load(hub.prefs, device.address).map { it.first }
        return WidgetChoices(noise.orEmpty(), shown.orEmpty(), needsConnection = noiseUnknown || eqUnknown || toggles.isEmpty(), toggles = toggles, battery = WidgetBattery.load(hub.prefs, device.address) != null)
    }

    /** Off, cancelling and transparency, each with the sub-modes given for it. */
    private fun three(cancelling: List<Sub> = emptyList(), transparency: List<Sub> = emptyList()): List<NoiseChoice> =
        listOf(OFF, NoiseChoice("anc")) + cancelling.map { NoiseChoice("anc", it) } +
            listOf(NoiseChoice("transparency")) + transparency.map { NoiseChoice("transparency", it) }

    private fun fromCache(device: Paired, cache: WidgetCache): List<NoiseChoice> {
        if (BoseSpec.isQce(device)) return NoiseMode.qceOrder.map { NoiseChoice(it.key) }
        // Scenes are known as ANC_LEVEL and TRANSPARENCY_LEVEL codes on SOUNDPEATS only.
        val levels = device.brand == Brand.SOUNDPEATS
        return three(
            if (levels) cache.ancLevels.map { Sub.Level(Command.ANC_LEVEL, it) } else emptyList(),
            if (levels) cache.transparencyLevels.map { Sub.Level(Command.TRANSPARENCY_LEVEL, it) } else emptyList(),
        )
    }

    /** The noise choices these earbuds have, or null when only the earbuds' replies can say and none was cached. */
    fun noiseChoicesOrNull(context: Context, device: Paired): List<NoiseChoice>? =
        noiseOffline(device) ?: WidgetCache.load(context.hub.prefs, device.address)?.takeIf { it.noise }?.let { fromCache(device, it) }

    /** The noise choices the brand's tables give ([io.github.omegadestroyer.pairfree.brands.BrandSpec.noiseOffline]), or null where only the earbuds' replies say. Empty: the model has none. */
    private fun noiseOffline(device: Paired): List<NoiseChoice>? = try {
        Brands[device.brand].noiseOffline(device)
    } catch (_: RuntimeException) {
        null
    }

    private fun brandMayHaveNoise(device: Paired) = Brands[device.brand].mayHaveNoise

    private fun brandMayHaveEq(device: Paired) = Brands[device.brand].mayHaveEq(device)

    /** The brand's EQ layout and target built from its tables alone, or null where it needs what the earbuds report. */
    private fun eqOffline(device: Paired): Pair<EqLayout, EqTarget>? = try {
        Brands[device.brand].eqOffline(device)
    } catch (_: RuntimeException) {
        null
    }
}

/** The first cell cycles all modes even at 1×1. Larger QCE widgets can also select a mode directly. */
internal fun WidgetChoices.defaultSlots(boseQce: Boolean): List<WidgetSlot> {
    val modes = noise.filter { it.sub == null }
    return buildList {
        add(if (modes.size >= 2) WidgetSlot.NoiseCycle(modes) else WidgetSlot.Empty)
        if (boseQce) {
            for (choice in modes) add(WidgetSlot.Noise(choice))
        } else {
            add(if (eq.size >= 2) WidgetSlot.EqCycle(eq.take(3).map { it.first }) else WidgetSlot.Empty)
        }
    }
}

/** Pack the four QCE defaults into a narrow widget. A three-cell strip can show all three direct modes.
 * A custom layout always keeps the user's slot positions and the original button indices for taps. */
internal fun slotIndices(cols: Int, rows: Int, qceDefaults: Boolean): List<Int> {
    val visible = WidgetGrid.visibleSlots(cols, rows)
    if (!qceDefaults) return visible
    return if (visible.size == 3) listOf(1, 2, 3) else visible.indices.toList()
}

/** Which paired earbuds the quick settings tile acts on: the ones connected for sound, else the last pair used. */
object WidgetTargets {
    const val LAST = "last_earbuds"

    fun forTile(context: Context): Paired? {
        val hub = context.hub
        if (!hub.hasPermission()) return null
        val paired = hub.pairedEarbuds()
        if (paired.isEmpty()) return null
        val last = hub.prefs.getString(LAST, null)
        val sound = paired.filter { hub.audio.connected(it.address) == true }
        if (sound.size == 1) return sound.single()
        if (sound.size > 1) return sound.firstOrNull { it.address == last }
        return paired.singleOrNull()?.takeIf { hub.audio.connected(it.address) != false }
            ?: paired.firstOrNull { it.address == last }?.takeIf { hub.audio.connected(it.address) != false }
    }
}
