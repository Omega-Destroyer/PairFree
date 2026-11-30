package io.github.omegadestroyer.pairfree.sleep

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.omegadestroyer.pairfree.MainActivity
import io.github.omegadestroyer.pairfree.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Plays a user-selected file on the phone audio route and stops it when the sleep timer expires. */
internal class LocalSleepPlayback : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ change -> if (change < 0) finish() }, handler)
        .build()
    private var player: MediaPlayer? = null
    private var holdsFocus = false
    private val timeout = Runnable { finish() }
    private val audioRoute = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) finish()
        }
    }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(this, audioRoute, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            finish()
            return START_NOT_STICKY
        }
        val file = intent?.data
        val minutes = intent?.getIntExtra(MINUTES, -1) ?: -1
        if (file?.scheme != "content" || minutes !in TIMER_OPTIONS) {
            finish(error = true)
            return START_NOT_STICKY
        }
        clearPlayer()
        startForeground(NOTIFICATION, notification())
        holdsFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!holdsFocus) {
            finish(error = true)
            return START_NOT_STICKY
        }
        status.value = State.PREPARING
        try {
            val next = MediaPlayer()
            player = next
            next.setAudioAttributes(attributes)
            next.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            next.setDataSource(this, file)
            next.setOnErrorListener { source, _, _ ->
                if (source === player) finish(error = true)
                true
            }
            next.setOnPreparedListener { source ->
                if (source !== player) return@setOnPreparedListener
                try {
                    source.isLooping = true
                    source.start()
                    status.value = State.PLAYING
                    if (minutes > 0) handler.postDelayed(timeout, minutes * 60_000L)
                } catch (_: IllegalStateException) {
                    finish(error = true)
                }
            }
            next.prepareAsync()
        } catch (_: Exception) {
            finish(error = true)
        }
        return START_NOT_STICKY
    }

    private fun notification(): android.app.Notification {
        val title = getString(R.string.baseus_sleep_player_title)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 0, Intent(this, LocalSleepPlayback::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(title)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, getString(R.string.baseus_sleep_player_stop), stop)
            .build()
    }

    private fun clearPlayer() {
        handler.removeCallbacks(timeout)
        player?.release()
        player = null
        if (holdsFocus) audio.abandonAudioFocusRequest(focus)
        holdsFocus = false
    }

    private fun finish(error: Boolean = false) {
        clearPlayer()
        status.value = if (error) State.ERROR else State.IDLE
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        clearPlayer()
        unregisterReceiver(audioRoute)
        if (status.value != State.ERROR) status.value = State.IDLE
        super.onDestroy()
    }

    enum class State { IDLE, PREPARING, PLAYING, ERROR }

    companion object {
        private const val CHANNEL = "sleep_audio"
        private const val NOTIFICATION = 780
        private const val MINUTES = "minutes"
        private const val STOP = "stop_sleep_audio"
        val TIMER_OPTIONS = listOf(0, 15, 30, 60, 90, 120)
        private val status = MutableStateFlow(State.IDLE)
        val state = status.asStateFlow()

        fun play(context: Context, file: Uri, minutes: Int) {
            val intent = Intent(context, LocalSleepPlayback::class.java).setData(file).putExtra(MINUTES, minutes)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: IllegalStateException) {
                status.value = State.ERROR
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LocalSleepPlayback::class.java))
        }
    }
}
