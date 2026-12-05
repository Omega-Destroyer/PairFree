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
import io.github.omegadestroyer.pairfree.hub
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.widget.WidgetService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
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
        val connected = (hub.connection.status.value as? LinkStatus.Connected)?.device
        if (!hub.hasPermission() || connected == null || !hub.connection.state.value.supports(Command.ANC_MODE)) {
            openApp()
            return
        }
        WidgetService.cycleNoise(this, connected.address)
    }

    private fun render(status: LinkStatus, state: EarbudState) {
        val tile = qsTile ?: return
        val connected = (status as? LinkStatus.Connected)?.device
        val supports = connected != null && state.supports(Command.ANC_MODE)
        val mode = state.number(Command.ANC_MODE) ?: -1
        tile.icon = Icon.createWithResource(this, R.drawable.ic_status)
        tile.label = getString(NoiseTile.label(mode, connected != null, supports))
        tile.subtitle = connected?.shownName
        tile.state = if (NoiseTile.active(mode, connected != null, supports)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.contentDescription = getString(NoiseTile.description(mode, connected != null, supports))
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
    fun label(mode: Int, connected: Boolean, supports: Boolean): Int = when {
        !connected -> R.string.tile_noise_connect
        !supports -> R.string.tile_noise_none
        modeName(mode) == "anc" -> R.string.tile_noise_cancelling
        modeName(mode) == "transparency" -> R.string.tile_noise_transparency
        else -> R.string.tile_noise_off
    }

    fun description(mode: Int, connected: Boolean, supports: Boolean): Int = when {
        !connected -> R.string.tile_noise_connect_description
        !supports -> R.string.tile_noise_none_description
        else -> R.string.tile_noise_description
    }

    fun active(mode: Int, connected: Boolean, supports: Boolean): Boolean =
        connected && supports && modeName(mode) in setOf("anc", "transparency")

    private fun modeName(mode: Int): String? = Command.ANC_MODE.labels[mode]
}
