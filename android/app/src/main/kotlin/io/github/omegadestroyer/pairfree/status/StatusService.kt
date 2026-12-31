package io.github.omegadestroyer.pairfree.status

import io.github.omegadestroyer.pairfree.Languages
import io.github.omegadestroyer.pairfree.look.Looks
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.omegadestroyer.pairfree.MainActivity
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.bluetooth.LinkStatus
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.hub
import io.github.omegadestroyer.pairfree.protocol.BatteryLevel
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.blockedByLdac
import io.github.omegadestroyer.pairfree.widget.WidgetOptions
import io.github.omegadestroyer.pairfree.brands.modelOf
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.widget.ToggleKeys
import io.github.omegadestroyer.pairfree.widget.WidgetLabels
import io.github.omegadestroyer.pairfree.ui.numberOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * PairFree's status notification (docs/DESIGN.md, Notification). While earbuds whose choice is
 * PairFree's ([StatusChoice]) are connected, it holds the channel through the [hub] and shows
 * their battery and noise mode, with a button for the next noise mode and one for game mode,
 * each where the earbuds have it. It ends when the earbuds disconnect, when the user picks
 * another choice or other earbuds, or when the channel cannot be opened. That the earbuds are
 * gone it learns from Android's disconnect broadcast and from Bluetooth turning off, and, should
 * a broadcast not arrive, from their sound profiles ([io.github.omegadestroyer.pairfree.bluetooth.AudioLinks]).
 */
class StatusService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null
    private var device: Paired? = null
    private var shown: String? = null

    /** When the notification started, so earbuds that are still connecting get a moment. */
    private var since = 0L
    private var listening = false

    /** The earbuds disconnecting, or Bluetooth turning off, while the notification shows. */
    private val links = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val gone = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    if (gone != null && gone.address == device?.address) stop()
                }
                BluetoothAdapter.ACTION_STATE_CHANGED ->
                    if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.STATE_ON) != BluetoothAdapter.STATE_ON) stop()
            }
        }
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> show(intent.getStringExtra(EXTRA_ADDRESS))
            ACTION_NEXT_NOISE -> runButton(1)
            ACTION_GAME_MODE -> runButton(2)
            ACTION_DISMISSED -> putBack()
            ACTION_STOP -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS)
                if (address == null || address == device?.address) stop() else if (device == null) stop()
            }
            else -> stop()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission") // checked first
    private fun show(address: String?) {
        createChannel(this)
        val hub = hub
        val target = if (hub.hasPermission()) hub.pairedEarbuds().firstOrNull { it.address == address } else null
        val status = hub.connection.status.value
        val onIt = target != null && (
            (status as? LinkStatus.Connected)?.device?.address == target.address ||
                (status as? LinkStatus.Reconnecting)?.device?.address == target.address
            )
        // Android wants the notification at once, on every start: the earbuds as they stand when
        // the channel is open already, else connecting. A placeholder here would stay until the
        // earbuds next change something.
        val first = if (onIt) StatusNotification.build(this, target, hub.connection.state.value, status, hub.connection.settings.value) else StatusNotification.build(this, target, EarbudState(), LinkStatus.Idle, emptyList())
        ServiceCompat.startForeground(this, NOTIFICATION_ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        shown = key(first)
        if (target == null) return stop()
        if (device?.address != target.address) since = SystemClock.elapsedRealtime()
        device = target
        hub.audio.start()
        listen()
        hub.notification(holds = true)
        if (!onIt) hub.connection.connect(target)
        if (watching == null) {
            watching = scope.launch {
                launch { watchLink() }
                watch()
            }
        }
    }

    private fun listen() {
        if (listening) return
        listening = true
        val filter = IntentFilter(BluetoothDevice.ACTION_ACL_DISCONNECTED).apply { addAction(BluetoothAdapter.ACTION_STATE_CHANGED) }
        ContextCompat.registerReceiver(this, links, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /**
     * While the channel is not open, checks every few seconds (backing off as it keeps finding the earbuds still
     * connected, up to [MAX_LINK_CHECK_MS]) that they are still connected to the phone for sound, and ends the
     * notification once they are not: a missed disconnect broadcast otherwise left it on Connecting while PairFree
     * kept trying earbuds that were in their case. While the channel is open there is nothing to notice quickly, so
     * this still wakes rarely (every [IDLE_LINK_CHECK_MS]) as the fallback for a disconnect broadcast that never came.
     */
    private suspend fun watchLink() {
        var wait = LINK_CHECK_MS
        while (true) {
            // The disconnect broadcast is the fast path; this poll is the fallback for a broadcast that never came. While the
            // channel is open there is nothing to notice quickly, so it checks rarely instead of waking every two seconds.
            val connected = hub.connection.status.value is LinkStatus.Connected
            delay(if (connected) IDLE_LINK_CHECK_MS else wait)
            val current = device ?: return
            if (hub.connection.status.value is LinkStatus.Connected) {
                wait = LINK_CHECK_MS
                continue
            }
            if (SystemClock.elapsedRealtime() - since < LINK_GRACE_MS) continue
            if (hub.audio.connected(current.address) == false) return stop()
            wait = (wait * 2).coerceAtMost(MAX_LINK_CHECK_MS)
        }
    }

    /** What a notification shows, its buttons included, to post it again only when that changes. */
    private fun key(notification: Notification): String? = notification.extras.getString(StatusNotification.SHOWS)

    /** Follows the connection: updates the notification, opens the channel again a few times while the earbuds finish connecting, and ends when it is gone. */
    @SuppressLint("MissingPermission") // the permission was there when the notification started
    private suspend fun watch() {
        val hub = hub
        var retries = 0
        combine(hub.connection.status, hub.connection.state, hub.connection.settings) { s, st, groups -> Triple(s, st, groups) }.collect { (status, state, groups) ->
            val current = device ?: return@collect
            when (status) {
                // Not on to the lines below: they would post a notification again after stop() took it down.
                is LinkStatus.Idle -> return@collect stop()
                is LinkStatus.Connected -> {
                    retries = 0
                    if (status.device.address != current.address) {
                        // The screens switched earbuds: follow them if the user wants this notification for them.
                        if (wanted(this, status.device)) device = status.device else return@collect stop()
                    }
                }
                is LinkStatus.Failed -> {
                    if (status.device.address != current.address) return@collect stop()
                    if (status.reason == LinkStatus.Reason.COULD_NOT_OPEN && retries < MAX_RETRIES && hub.hasPermission() &&
                        hub.audio.connected(current.address) != false
                    ) {
                        retries++
                        delay(RETRY_MS)
                        hub.connection.connect(current)
                    } else {
                        return@collect stop()
                    }
                }
                else -> Unit
            }
            val notification = StatusNotification.build(this, device, state, status, groups)
            val key = key(notification)
            if (key != shown) {
                shown = key
                if (canNotify(this)) NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
            }
        }
    }

    /**
     * Android 14 and later let the user swipe away even a foreground service's notification
     * while the phone is unlocked; the earbuds are still connected, so it comes straight back
     * (owner, 2026-10-14). Choosing None on the Device tab is how to be rid of it.
     */
    @SuppressLint("MissingPermission") // canNotify checks the notification permission
    private fun putBack() {
        val earbuds = device ?: return
        scope.launch {
            delay(PUT_BACK_MS)
            if (device != earbuds || !canNotify(this@StatusService)) return@launch
            val hub = hub
            val notification = StatusNotification.build(this@StatusService, earbuds, hub.connection.state.value, hub.connection.status.value, hub.connection.settings.value)
            shown = key(notification)
            NotificationManagerCompat.from(this@StatusService).notify(NOTIFICATION_ID, notification)
        }
    }

    /** What button [n] is set to for these earbuds (issue 72): the noise modes, a switch, or nothing. */
    private fun runButton(n: Int) {
        val earbuds = device ?: return
        val connection = hub.connection
        if ((connection.status.value as? LinkStatus.Connected)?.device?.address != earbuds.address) return
        val live = ToggleKeys.offered(connection.state.value, connection.settings.value) { true }.toMap().keys
        when (val action = StatusSettings(hub.prefs).buttons(earbuds, live)[n - 1]) {
            StatusSettings.NOISE -> nextNoise(earbuds)
            StatusSettings.NONE -> Unit
            else -> flip(action, earbuds)
        }
    }

    /** Off, cancelling, transparency, and round again, in the order the Home tab shows them; only the modes the model has (issue 66: the Dime Evo has no noise cancelling). */
    private fun nextNoise(earbuds: Paired) {
        val connection = hub.connection
        if (connection.status.value !is LinkStatus.Connected) return
        // The same choices the widget and the tile cycle: the brand's table or the last connected state; null is unknown.
        val offered = WidgetOptions.noiseChoicesOrNull(this, earbuds)?.map { it.mode }?.distinct()
        val order = (offered ?: listOf("off", "anc", "transparency")).map { numberOf(Command.ANC_MODE, it) }
        if (order.size < 2) return
        val now = order.indexOf(connection.state.value.number(Command.ANC_MODE))
        connection.set(Command.ANC_MODE, order[(now + 1) % order.size])
    }

    /** Turns the switch [key] ([ToggleKeys]) the other way: a shared one by its command, a brand's by its row. */
    private fun flip(key: String, earbuds: Paired) {
        val connection = hub.connection
        if (connection.status.value !is LinkStatus.Connected) return
        val state = connection.state.value
        val command = ToggleKeys.commandOf(key)
        if (command != null) {
            val on = state.switch(command) ?: return
            // The official app offers game mode on some models only with LDAC off; nor does PairFree. Off always works.
            if (!on && state.blockedByLdac(command, modelOf(earbuds, state))) return
            connection.set(command, if (on) 0 else 1)
            return
        }
        val row = connection.settings.value.flatMap { it.settings }.firstOrNull { it.key == key } as? Setting.Toggle ?: return
        if (row.enabled) connection.changeSetting(SettingChange.Toggle(key, !row.on))
    }

    private fun stop() {
        watching?.cancel()
        watching = null
        device = null
        shown = null
        if (listening) {
            listening = false
            unregisterReceiver(links)
        }
        hub.notification(holds = false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        if (listening) {
            listening = false
            unregisterReceiver(links)
        }
        hub.notification(holds = false)
        super.onDestroy()
    }

    companion object {
        internal const val CHANNEL = "status"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_SHOW = "io.github.omegadestroyer.pairfree.status.SHOW"
        private const val ACTION_STOP = "io.github.omegadestroyer.pairfree.status.STOP"
        internal const val ACTION_NEXT_NOISE = "io.github.omegadestroyer.pairfree.status.NEXT_NOISE"
        internal const val ACTION_GAME_MODE = "io.github.omegadestroyer.pairfree.status.GAME_MODE"
        internal const val ACTION_DISMISSED = "io.github.omegadestroyer.pairfree.status.DISMISSED"

        /** Long enough for the swipe to finish before the notification comes back. */
        private const val PUT_BACK_MS = 600L
        private const val EXTRA_ADDRESS = "address"

        /** Earbuds can take a few seconds after connecting before their control channel opens. */
        private const val MAX_RETRIES = 5
        private const val RETRY_MS = 3_000L

        /** How often the earbuds' sound connection is checked while the channel is not open, and how long after the start it is not. */
        private const val LINK_CHECK_MS = 2_000L
        private const val MAX_LINK_CHECK_MS = 30_000L
        private const val IDLE_LINK_CHECK_MS = 30_000L
        private const val LINK_GRACE_MS = 10_000L

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.status_channel), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.status_channel_description)
                setShowBadge(false)
            }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        /** True when the user wants PairFree's notification for [device], and Android lets PairFree show it. */
        fun wanted(context: Context, device: Paired): Boolean {
            val settings = StatusSettings(context.hub.prefs)
            // The firmware the earbuds reported names a SOUNDPEATS model better than its Bluetooth name.
            val connection = context.hub.connection
            val connectedTo = (connection.status.value as? LinkStatus.Connected)?.device?.address
            val model = modelOf(device, if (connectedTo == device.address) connection.state.value else EarbudState())
            return settings.choice(device, settings.fastPair(device, model)) == StatusChoice.PAIRFREE && canNotify(context)
        }

        /**
         * Starts the notification for the earbuds at [address] if the user wants it. From the
         * screens it can always start; when the earbuds connect with PairFree closed, Android
         * allows it only once the user has linked PairFree to them ([CompanionLink]).
         */
        fun startIfWanted(context: Context, address: String, fromBackground: Boolean) {
            val hub = context.hub
            if (!hub.hasPermission()) return
            val device = hub.pairedEarbuds().firstOrNull { it.address == address } ?: return
            if (!wanted(context, device)) return
            if (fromBackground && !CompanionLink.isAssociated(context, address)) return
            val intent = Intent(context, StatusService::class.java).setAction(ACTION_SHOW).putExtra(EXTRA_ADDRESS, address)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: IllegalStateException) {
                // Android refused a start from the background; the notification shows next time PairFree is open.
            }
        }

        /** Ends the notification, for the earbuds at [address] only when one is given. */
        fun stop(context: Context, address: String? = null) {
            val intent = Intent(context, StatusService::class.java).setAction(ACTION_STOP).putExtra(EXTRA_ADDRESS, address)
            try {
                context.startService(intent)
            } catch (_: IllegalStateException) {
                // Not running, and not allowed to start from the background: nothing to stop.
            }
        }
    }
}

/** Starts the status notification when supported earbuds connect, and ends it when they disconnect. */
class ConnectionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        // The home screen widget shows the buttons of whichever earbuds are connected.
        io.github.omegadestroyer.pairfree.widget.PairFreeWidget.requestRefresh(context)
        io.github.omegadestroyer.pairfree.widget.PairFreeWidget.refreshSoon(context)
        if (intent.action == BluetoothDevice.ACTION_ACL_CONNECTED) io.github.omegadestroyer.pairfree.widget.WidgetService.syncIfWanted(context, device.address)
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> StatusService.startIfWanted(context, device.address, fromBackground = true)
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> StatusService.stop(context, device.address)
        }
    }
}

/** The status notification's look: the earbuds' name, their battery and noise mode, and the buttons they have. */
internal object StatusNotification {
    /**
     * The notification for [device] in [state]. Its own layout puts the noise mode on a real
     * button even while the notification is collapsed, where Android hides action buttons:
     * tapping it steps to the next mode. Expanded, game mode has a button too. Tapping
     * elsewhere opens PairFree.
     */
    fun build(context: Context, device: Paired?, state: EarbudState, status: LinkStatus, groups: List<io.github.omegadestroyer.pairfree.protocol.SettingGroup>): Notification = with(context) {
        val title = device?.shownName ?: getString(R.string.app_name)
        val connected = status is LinkStatus.Connected
        val line = when (status) {
            is LinkStatus.Connected -> batteryLine(state) ?: getString(R.string.status_connected)
            is LinkStatus.Reconnecting -> getString(R.string.status_reconnecting)
            else -> getString(R.string.status_connecting)
        }
        // What the two buttons do for these earbuds (issue 72): the noise modes, a switch the earbuds offer, or nothing.
        val settings = StatusSettings(hub.prefs)
        val switches = if (connected) ToggleKeys.offered(state, groups) { true }.toMap() else emptyMap()
        val (first, second) = device?.let { settings.buttons(it, switches.keys) }
            ?: listOf(StatusSettings.NONE, StatusSettings.NONE)
        fun switchLabel(key: String): String? = switches[key]?.let { on -> getString(if (on) R.string.status_toggle_on else R.string.status_toggle_off, WidgetLabels.toggle(context, key)) }
        val noiseName = noiseName(state)?.takeIf { connected && state.supports(Command.ANC_MODE) }
        val noise = when (first) {
            StatusSettings.NOISE -> noiseName
            StatusSettings.NONE -> null
            else -> switchLabel(first)
        }
        // The second button is game mode by default, as it was: some models offer game mode only with LDAC off (ldac_excludes); turning it off stays possible.
        // Issue #513 (HONOR Earbuds 3 Pro, which has no game mode): the default only shows while the model actually offers the switch.
        val gameModeKey = ToggleKeys.keyOf(Command.GAME_MODE)
        val game = if (second == gameModeKey && connected && !switches.containsKey(gameModeKey)) null else when (second) {
            StatusSettings.NOISE -> noiseName
            StatusSettings.NONE -> null
            else -> if (second == gameModeKey) state.switch(Command.GAME_MODE)?.takeIf { connected }?.let { if (it) getString(R.string.status_game_is_on) else getString(R.string.status_game_is_off) } else switchLabel(second)
        }
        val gameBlocked = second == ToggleKeys.keyOf(Command.GAME_MODE) && state.switch(Command.GAME_MODE) == false && connected && device != null && state.blockedByLdac(Command.GAME_MODE, modelOf(device, state))
        val nextNoise = action(context, StatusService.ACTION_NEXT_NOISE)
        val toggleGame = action(context, StatusService.ACTION_GAME_MODE)

        val look = Looks.chosen(context)
        val small = RemoteViews(packageName, R.layout.status_notification).apply {
            setTextViewText(R.id.status_title, title)
            setTextViewText(R.id.status_battery, line)
            firstButton(this, noise, nextNoise, first == StatusSettings.NOISE, expanded = false)
        }
        val big = RemoteViews(packageName, R.layout.status_notification_big).apply {
            setTextViewText(R.id.status_title, title)
            setTextViewText(R.id.status_battery, line)
            firstButton(this, noise, nextNoise, first == StatusSettings.NOISE, expanded = true)
            if (game == null) {
                setViewVisibility(R.id.status_game, View.GONE)
            } else if (gameBlocked) {
                // Shown dimmed, with no action of its own: a tap opens PairFree, where LDAC is.
                setViewVisibility(R.id.status_game, View.VISIBLE)
                setTextViewText(R.id.status_game, getString(R.string.status_game_needs_ldac_off))
                setFloat(R.id.status_game, "setAlpha", DIMMED)
            } else {
                setViewVisibility(R.id.status_game, View.VISIBLE)
                setTextViewText(R.id.status_game, game)
                setOnClickPendingIntent(R.id.status_game, toggleGame)
            }
            setViewVisibility(R.id.status_buttons, if (noise == null && game == null) View.GONE else View.VISIBLE)
        }

        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        NotificationCompat.Builder(context, StatusService.CHANNEL)
            .setSmallIcon(R.drawable.ic_status)
            // The look's accent on the icon. The rest stays in the system's own notification styles, which every look sits on.
            .setColor(look.palette(Looks.night(context)).accent.resolve(context))
            // The plain title and text stay for screen readers, the lock screen and the status bar's summaries.
            .setContentTitle(title)
            .setContentText(listOfNotNull(line, noise).joinToString("  ·  "))
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .setContentIntent(open)
            .setDeleteIntent(action(context, StatusService.ACTION_DISMISSED))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addExtras(Bundle().apply { putString(SHOWS, listOf(title, line, noise, game, gameBlocked, look.id).joinToString("|")) })
            .build()
    }

    /** The extra that holds everything the notification shows, for [StatusService] to compare. */
    const val SHOWS = "io.github.omegadestroyer.pairfree.status.SHOWS"

    private const val DIMMED = 0.45f

    private fun Context.firstButton(views: RemoteViews, text: String?, next: PendingIntent, isNoise: Boolean, expanded: Boolean) {
        if (text == null) {
            views.setViewVisibility(R.id.status_noise, View.GONE)
            return
        }
        views.setViewVisibility(R.id.status_noise, View.VISIBLE)
        views.setTextViewText(R.id.status_noise, if (isNoise && expanded) getString(R.string.status_noise_button, text) else text)
        views.setContentDescription(R.id.status_noise, if (isNoise) getString(R.string.status_noise_description, text) else text)
        views.setOnClickPendingIntent(R.id.status_noise, next)
    }

    private fun action(context: Context, action: String): PendingIntent =
        PendingIntent.getService(context, action.hashCode(), Intent(context, StatusService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    /** Left, case and right, as the earbuds report them: percent, or steps such as 3/5. One battery shows alone. */
    private fun Context.batteryLine(state: EarbudState): String? {
        fun text(level: BatteryLevel?): String? {
            val l = level?.level ?: return null
            return if (level.isPercent) "$l%" else "$l/${level.levels}"
        }
        val left = text(state.battery(Command.BATTERY_LEFT))
        val case = text(state.battery(Command.BATTERY_CASE))
        val right = text(state.battery(Command.BATTERY_RIGHT))
        if (right == null && case == null) return left?.let { getString(R.string.status_battery_one, it) }
        return listOfNotNull(
            left?.let { getString(R.string.status_battery_left, it) },
            case?.let { getString(R.string.status_battery_case, it) },
            right?.let { getString(R.string.status_battery_right, it) },
        ).joinToString("  ").ifEmpty { null }
    }

    private fun Context.noiseName(state: EarbudState): String? = when (state.number(Command.ANC_MODE)) {
        numberOf(Command.ANC_MODE, "off") -> getString(R.string.anc_off)
        numberOf(Command.ANC_MODE, "anc") -> getString(R.string.anc_cancelling)
        numberOf(Command.ANC_MODE, "transparency") -> getString(R.string.anc_transparency)
        else -> null
    }
}
