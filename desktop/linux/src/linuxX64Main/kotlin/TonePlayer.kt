@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.ui.TonePlayer
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.refTo
import kotlinx.cinterop.set
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.pclose
import platform.posix.popen
import kotlin.concurrent.AtomicInt
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Simple Linux tone player: renders 16-bit stereo PCM and pipes to `paplay`, `pw-play`, or `aplay`.
 * Looped tones restart while generation matches. Volume control is best-effort via pactl/wpctl.
 */
internal class LinuxTonePlayer(private val runOnUi: (() -> Unit) -> Unit) : TonePlayer {
    private val generation = AtomicInt(0)

    override val musicActive: Boolean get() = false // TODO: PulseAudio sink-input detection

    override fun begin() {
        // TODO: save/raise system volume
    }

    override fun end() {
        stop()
        // TODO: restore system volume
    }

    override fun stop() {
        generation.incrementAndGet()
    }

    override fun play(hz: Float, levelDb: Float, seconds: Int, side: Int, loop: Boolean, onEnd: () -> Unit) {
        stop()
        val mine = generation.value
        GlobalScope.launch(Dispatchers.Default) {
            val pcm = render(hz, levelDb, seconds, side)
            do {
                if (generation.value != mine) break
                playPcm(pcm)
            } while (loop && generation.value == mine)
            if (!loop && generation.value == mine) runOnUi { if (generation.value == mine) onEnd() }
        }
    }

    private fun render(hz: Float, levelDb: Float, seconds: Int, side: Int): ByteArray {
        val frames = RATE * seconds
        val amplitude = 10.0.pow(levelDb / 20.0)
        val fade = min(FADE_FRAMES, frames / 2)
        val out = ByteArray(frames * 4)
        for (i in 0 until frames) {
            val edge = min(1.0, min(i, frames - 1 - i).toDouble() / fade)
            val v = (amplitude * edge * sin(2 * PI * hz * i / RATE) * 32767.0).toInt()
            val left = if (side == TonePlayer.RIGHT) 0 else v
            val right = if (side == TonePlayer.LEFT) 0 else v
            out[4 * i] = left.toByte()
            out[4 * i + 1] = (left shr 8).toByte()
            out[4 * i + 2] = right.toByte()
            out[4 * i + 3] = (right shr 8).toByte()
        }
        return out
    }

    private fun playPcm(pcm: ByteArray) {
        // Prefer paplay (PulseAudio/PipeWire-Pulse), then pw-play, then aplay.
        val cmds = listOf(
            "paplay --raw --format=s16le --rate=$RATE --channels=2 -",
            "pw-play --raw --format=s16 --rate=$RATE --channels=2 -",
            "aplay -q -f S16_LE -r $RATE -c 2 -",
        )
        for (cmd in cmds) {
            val p = popen(cmd, "w") ?: continue
            val written = pcm.usePinned { pinned ->
                fwrite(pinned.addressOf(0), 1u, pcm.size.convert(), p)
            }
            pclose(p)
            if (written.toLong() > 0) return
        }
    }

    private companion object {
        const val RATE = 44100
        const val FADE_FRAMES = 2205
    }
}
