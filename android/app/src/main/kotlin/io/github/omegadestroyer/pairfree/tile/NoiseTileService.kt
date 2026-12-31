package io.github.omegadestroyer.pairfree.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.omegadestroyer.pairfree.MainActivity
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.bluetooth.LinkStatus
import io.github.omegadestroyer.pairfree.brands.BoseSpec
import io.github.omegadestroyer.pairfree.ui.NoiseMode
import io.github.omegadestroyer.pairfree.hub
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.widget.NoiseChoice
import io.github.omegadestroyer.pairfree.widget.WidgetNoise
import io.github.omegadestroyer.pairfree.widget.WidgetOptions
import io.github.omegadestroyer.pairfree.widget.WidgetService
import io.github.omegadestroyer.pairfree.widget.WidgetTargets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The quick settings tile (docs/DESIGN.md, Quick settings tile): it shows the connected earbuds' noise mode and cycles it on
 * each tap. The channel is closed when PairFree is not open, so the tap goes through [WidgetService] like a widget button;
 * this service only reads the state and draws the tile.
 */
class NoiseTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        watching?.cancel()
        watching = scope.launch {
            combine(hub.connection.status, hub.connection.state) { status, state -> status to state }
                .distinctUntilChanged { old, new ->
                    old.first == new.first &&
                        old.second.number(Command.ANC_MODE) == new.second.number(Command.ANC_MODE) &&
                        old.second.supports(Command.ANC_MODE) == new.second.supports(Command.ANC_MODE)
                }
                .collect { (status, state) -> render(status, state) }
        }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        val hub = hub
        if (!hub.hasPermission()) {
            openApp()
            return
        }
        val connected = (hub.connection.status.value as? LinkStatus.Connected)?.device
        val target = connected ?: WidgetTargets.forTile(this)
        if (target == null) {
            openApp()
            return
        }
        val choices = WidgetOptions.noiseChoicesOrNull(this, target)
        if (!NoiseTile.canCycle(choices) || !WidgetService.cycleNoise(this, target.address)) openApp()
    }

    private fun render(status: LinkStatus, live: EarbudState) {
        val tile = qsTile ?: return
        val hub = hub
        val connected = (status as? LinkStatus.Connected)?.device
        val target = connected ?: WidgetTargets.forTile(this)
        val cached = target?.let { WidgetNoise.load(hub.prefs, it.address) }
        val choices = target?.let { WidgetOptions.noiseChoicesOrNull(this, it) }
        val state = NoiseTile.state(target != null, if (connected != null) live else null, cached, choices)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_status)
        tile.label = NoiseTile.labelText(this, state.mode, state.target, state.supports, target != null && BoseSpec.isQce(target))
        tile.subtitle = target?.shownName
        tile.state = if (NoiseTile.active(state.mode, state.target, state.supports)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.contentDescription = getString(NoiseTile.description(state.mode, state.target, state.supports))
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // the PendingIntent overload is API 34; older versions need the Intent
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

/** The tile's words and on/off state, kept apart from Android so they can be checked without a Quick Settings panel. */
internal object NoiseTile {
    data class State(val target: Boolean, val supports: Boolean, val mode: Int)

    /**
     * What the tile shows: the live state while PairFree holds the channel, else the last mode the earbuds reported, with
     * the brand's table or that cache saying whether they have noise control at all.
     */
    fun state(target: Boolean, live: EarbudState?, cached: WidgetNoise?, choices: List<NoiseChoice>?): State {
        val mode = live?.number(Command.ANC_MODE) ?: cached?.mode ?: -1
        val supports = when {
            live != null -> live.supports(Command.ANC_MODE)
            choices != null -> choices.isNotEmpty()
            else -> cached?.mode != null
        }
        return State(target, supports, mode)
    }

    fun label(mode: Int, target: Boolean, supports: Boolean): Int = when {
        !target -> R.string.widget_open_app
        !supports -> R.string.tile_noise_none
        else -> R.string.status_noise_button
    }

    fun labelText(context: android.content.Context, mode: Int, target: Boolean, supports: Boolean, boseQce: Boolean = false): CharSequence =
        if (label(mode, target, supports) == R.string.status_noise_button) {
            context.getString(R.string.status_noise_button, context.getString(modeWord(mode, boseQce)))
        } else {
            context.getString(label(mode, target, supports))
        }

    fun description(mode: Int, target: Boolean, supports: Boolean): Int = when {
        !target -> R.string.tile_noise_connect_description
        !supports -> R.string.tile_noise_none_description
        else -> R.string.tile_noise_description
    }

    fun active(mode: Int, target: Boolean, supports: Boolean): Boolean =
        target && supports && modeName(mode) in setOf("anc", "transparency")

    fun canCycle(choices: List<NoiseChoice>?): Boolean = choices != null && choices.count { it.sub == null } >= 2

    fun modeWord(mode: Int, boseQce: Boolean = false): Int =
        NoiseMode.of(modeName(mode))?.label(boseQce) ?: if (boseQce) R.string.unknown else R.string.anc_off

    private fun modeName(mode: Int): String? = Command.ANC_MODE.labels[mode]
}
