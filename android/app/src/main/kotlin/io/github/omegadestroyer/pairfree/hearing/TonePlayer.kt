package io.github.omegadestroyer.pairfree.hearing

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Plays a hearing test's tones: a steady sine at a level below full scale, in both ears, as the files SOUNDPEATS' app
 * plays (docs/soundpeats/PROTOCOL.md section 13). Like that app, it turns media volume to the top for the test and puts it
 * back after ([begin], [end]), since the tones' levels are only meaningful at a known volume.
 */
class TonePlayer(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private var savedVolume: Int? = null

    /** True while another app plays audio, which would sound at full volume during the test. */
    val musicActive: Boolean get() = audio.isMusicActive

    /** True while the phone has Bluetooth earbuds or headphones to play to, so a tone does not come out of its speaker. */
    val bluetoothOutput: Boolean
        get() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == BLE_HEADSET }

    /** True while the phone's media volume is at 0, where no tone can be heard (JBL's wizards ask for it to be turned up first, `pls_turn_up_volume`). */
    val volumeOff: Boolean get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0

    fun begin() {
        if (savedVolume == null) savedVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
    }

    /** Sets the media volume to [fraction] of its top for a test that plays at a fixed volume (JBL's PersoniFi 1 puts it at 0.6); [end] puts it back. */
    fun beginAt(fraction: Double) {
        if (savedVolume == null) savedVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * fraction).toInt(), 0)
    }

    /** [playWarble] with the same samples over and over until [stop]. */
    fun playWarbleLoop(mono: FloatArray, left: Boolean) {
        stop()
        val frames = mono.size
        if (frames == 0) return
        val samples = FloatArray(frames * 2)
        for (i in 0 until frames) samples[2 * i + if (left) 0 else 1] = mono[i]
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(WARBLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Float.SIZE_BYTES)
            .build()
        t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        t.setLoopPoints(0, frames, -1)
        track = t
        t.play()
    }

    fun end() {
        stop()
        savedVolume?.let { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }
        savedVolume = null
    }

    /** Plays [hz] at [levelDb] below full scale for [seconds]; [onEnd] runs on the main thread once it has played out. */
    fun play(hz: Float, levelDb: Float, seconds: Int, onEnd: () -> Unit) = playOnSide(hz, levelDb, seconds, BOTH, loop = false, onEnd = onEnd)

    /**
     * Like [play] in one earbud only ([LEFT] or [RIGHT]; [BOTH] is the hearing test's), and with [loop] the tone repeats until [stop], which the seal
     * check uses so a low tone is not missed in one burst.
     */
    fun playOnSide(hz: Float, levelDb: Float, seconds: Int, side: Int, loop: Boolean, onEnd: () -> Unit = {}) {
        stop()
        val frames = RATE * seconds
        val amplitude = 10.0.pow(levelDb / 20.0)
        val fade = min(FADE_FRAMES, frames / 2)
        val samples = FloatArray(frames * 2)
        for (i in 0 until frames) {
            // A short fade at each end keeps the start and stop from clicking.
            val edge = min(1.0, min(i, frames - 1 - i).toDouble() / fade)
            val v = (amplitude * edge * sin(2 * PI * hz * i / RATE)).toFloat()
            samples[2 * i] = if (side == RIGHT) 0f else v
            samples[2 * i + 1] = if (side == LEFT) 0f else v
        }
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Float.SIZE_BYTES)
            .build()
        t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        if (loop) t.setLoopPoints(0, frames, -1)
        t.notificationMarkerPosition = frames - 1
        t.setPlaybackPositionUpdateListener(
            object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(track: AudioTrack) {
                    if (track === this@TonePlayer.track) onEnd()
                }

                override fun onPeriodicNotification(track: AudioTrack) = Unit
            },
            main,
        )
        track = t
        t.play()
    }

    /**
     * Plays [mono] (JBL's warble, made at [WARBLE_RATE]) in the left or the right earbud only, from the start and once through; [onEnd] runs on the main thread when it
     * has played out.
     */
    fun playWarble(mono: FloatArray, left: Boolean, onEnd: () -> Unit) {
        stop()
        val frames = mono.size
        if (frames == 0) return
        val samples = FloatArray(frames * 2)
        for (i in 0 until frames) samples[2 * i + if (left) 0 else 1] = mono[i]
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(WARBLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Float.SIZE_BYTES)
            .build()
        t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        t.notificationMarkerPosition = frames - 1
        t.setPlaybackPositionUpdateListener(
            object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(track: AudioTrack) {
                    if (track === this@TonePlayer.track) onEnd()
                }

                override fun onPeriodicNotification(track: AudioTrack) = Unit
            },
            main,
        )
        track = t
        t.play()
    }

    /**
     * A steady tone of [hz] at [db] dB full scale in one earbud ([LEFT] or [RIGHT]) until [stop], without the fades [playOnSide] puts at the ends of its buffer: one
     * second of a whole number of cycles repeats without a seam. QCY's listening test (`BeepTool2`) plays its tones the same way, amplitude 10^(dB/20) of full scale.
     */
    fun playSteady(hz: Int, db: Double, side: Int) {
        stop()
        val amplitude = minOf(10.0.pow(db / 20.0), 1.0)
        val samples = FloatArray(RATE * 2)
        for (i in 0 until RATE) {
            val v = (amplitude * sin(2 * PI * hz * i / RATE)).toFloat()
            samples[2 * i] = if (side == RIGHT) 0f else v
            samples[2 * i + 1] = if (side == LEFT) 0f else v
        }
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Float.SIZE_BYTES)
            .build()
        t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        t.setLoopPoints(0, RATE, -1)
        track = t
        t.play()
    }

    /**
     * Three short beeps of [hz], at [db] dB full scale, in one earbud, over and over until [stop]: the Liberty 3 Pro's hearing test, whose app plays recordings timed this
     * way (beeps of about 0.2 s starting at 0.30, 0.66 and 1.00 s of 1.57 s).
     */
    fun playBeeps(hz: Int, db: Double, side: Int) {
        stop()
        val amplitude = minOf(10.0.pow(db / 20.0), 1.0)
        val frames = RATE * 157 / 100
        val samples = FloatArray(frames * 2)
        for ((from, to) in listOf(30 to 52, 66 to 86, 100 to 122)) {
            val first = RATE * from / 100
            val last = RATE * to / 100
            for (i in first until last) {
                val edge = min(1.0, min(i - first, last - 1 - i).toDouble() / FADE_FRAMES)
                val v = (amplitude * edge * sin(2 * PI * hz * (i - first) / RATE)).toFloat()
                samples[2 * i] = if (side == RIGHT) 0f else v
                samples[2 * i + 1] = if (side == LEFT) 0f else v
            }
        }
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Float.SIZE_BYTES)
            .build()
        t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        t.setLoopPoints(0, frames, -1)
        track = t
        t.play()
    }

    /** Plays [mono] (made at [rate]) in both ears over and over until [stop]: QCY's fit test sound. */
    fun playLoop(mono: FloatArray, rate: Int) {
        stop()
        val frames = mono.size
        if (frames == 0) return
        val samples = FloatArray(frames * 2)
        for (i in 0 until frames) {
            samples[2 * i] = mono[i]
            samples[2 * i + 1] = mono[i]
        }
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Float.SIZE_BYTES)
            .build()
        t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        t.setLoopPoints(0, frames, -1)
        track = t
        t.play()
    }

    fun stop() {
        track?.let {
            track = null
            it.release()
        }
    }

    companion object {
        const val BOTH = 0
        const val LEFT = 1
        const val RIGHT = 2
        private const val RATE = 48000

        /** The rate of the warble tones the hearing test of JBL's PersoniFi plays. */
        const val WARBLE_RATE = 48000
        private const val FADE_FRAMES = 480

        /** [AudioDeviceInfo.TYPE_BLE_HEADSET], named from Android 12. */
        private const val BLE_HEADSET = 26
    }
}
