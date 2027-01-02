@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gio.G_SPAWN_DO_NOT_REAP_CHILD
import io.github.omegadestroyer.pairfree.linux.gio.G_SPAWN_SEARCH_PATH
import io.github.omegadestroyer.pairfree.linux.gio.GError
import io.github.omegadestroyer.pairfree.linux.gio.g_error_free
import io.github.omegadestroyer.pairfree.linux.gio.g_spawn_async_with_pipes
import io.github.omegadestroyer.pairfree.ui.TonePlayer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.posix.EINTR
import platform.posix.SIGKILL
import platform.posix.SIGPIPE
import platform.posix.SIG_IGN
import platform.posix.WNOHANG
import platform.posix.errno
import platform.posix.kill
import platform.posix.signal
import platform.posix.waitpid
import kotlin.concurrent.AtomicInt
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Tones for the hearing, fit and seal tests: 16-bit stereo PCM written to `paplay`, `pw-play` or `aplay`. The tests' levels
 * mean something only at a known volume, which `pactl` (PulseAudio, and PipeWire through its Pulse side) sets and puts back;
 * without it [canSetLevel] is false and the screens do not start a test.
 */
internal class LinuxTonePlayer(
    private val scope: CoroutineScope,
    private val runOnUi: (() -> Unit) -> Unit,
) : TonePlayer {
    private val generation = AtomicInt(0)

    /** The output a test turned up, as it was before. */
    private var saved: SinkState? = null

    init {
        // A player that exits early must give a write error, not end PairFree.
        signal(SIGPIPE, SIG_IGN)
    }

    override val musicActive: Boolean
        get() = pactl("list", "sink-inputs")?.let(::soundIsPlaying) == true

    override val canSetLevel: Boolean
        get() = playerCommand(RATE) != null && readSink() != null

    override fun begin() = turnTo(1.0)

    private fun turnTo(share: Double) {
        val now = saved ?: readSink() ?: return
        saved = now
        pactl("set-sink-mute", now.name, "0")
        pactl("set-sink-volume", now.name, "${(share * 100).toInt()}%")
    }

    override fun end() {
        stop()
        val before = saved ?: return
        saved = null
        pactl(*(listOf("set-sink-volume", before.name) + before.volume.map(Int::toString)).toTypedArray())
        pactl("set-sink-mute", before.name, if (before.muted) "1" else "0")
    }

    override fun stop() {
        generation.incrementAndGet()
    }

    override fun play(hz: Float, levelDb: Float, seconds: Int, side: Int, loop: Boolean, onEnd: () -> Unit) {
        stop()
        val mine = generation.value
        val command = playerCommand(RATE) ?: return
        scope.launch {
            val pcm = render(hz, levelDb, seconds, side)
            var played = true
            while (generation.value == mine) {
                played = playPcm(command, pcm, mine)
                if (!loop || !played) break
            }
            // A tone the player could not play is not reported as played out: the test would take it for unheard.
            if (!loop && played && generation.value == mine) runOnUi { if (generation.value == mine) onEnd() }
        }
    }

    override fun playLoop(mono: FloatArray, rate: Int, volume: Double?) {
        stop()
        val mine = generation.value
        val command = playerCommand(rate) ?: return
        if (mono.isEmpty()) return
        volume?.let(::turnTo)
        scope.launch {
            val pcm = ByteArray(mono.size * 4)
            for (i in mono.indices) {
                val v = (mono[i] * 32767.0f).toInt()
                pcm[4 * i] = v.toByte()
                pcm[4 * i + 1] = (v shr 8).toByte()
                pcm[4 * i + 2] = v.toByte()
                pcm[4 * i + 3] = (v shr 8).toByte()
            }
            while (generation.value == mine) if (!playPcm(command, pcm, mine)) break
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

    /** The first of the three players there is; paplay speaks PulseAudio and PipeWire. */
    private fun playerCommand(rate: Int): List<String>? = listOf(
        listOf("paplay", "--raw", "--format=s16le", "--rate=$rate", "--channels=2"),
        listOf("pw-play", "--raw", "--format=s16", "--rate=$rate", "--channels=2", "-"),
        listOf("aplay", "-q", "-f", "S16_LE", "-r", "$rate", "-c", "2", "-"),
    ).firstOrNull { hasProgram(it.first()) }

    /**
     * Plays [pcm] through one run of the player, written in small pieces so that [stop] cuts a tone that is playing: the
     * player is killed as soon as [mine] is no longer the current tone. True when it played to the end.
     */
    private suspend fun playPcm(command: List<String>, pcm: ByteArray, mine: Int): Boolean {
        var pid = 0
        var input = -1
        memScoped {
            val child = alloc<IntVar>()
            val pipe = alloc<IntVar>()
            val error = alloc<CPointerVar<GError>>()
            error.value = null
            val started = g_spawn_async_with_pipes(
                null, argv(command), null, G_SPAWN_SEARCH_PATH or G_SPAWN_DO_NOT_REAP_CHILD, null, null,
                child.ptr, pipe.ptr, null, null, error.ptr,
            )
            error.value?.let { g_error_free(it) }
            if (started != 0) {
                pid = child.value
                input = pipe.value
            }
        }
        if (input < 0) return false

        var written = 0
        pcm.usePinned { pinned ->
            while (written < pcm.size && generation.value == mine) {
                val count = platform.posix.write(input, pinned.addressOf(written), min(CHUNK, pcm.size - written).convert()).toInt()
                if (count > 0) written += count else if (errno != EINTR) break
            }
        }
        platform.posix.close(input)

        // The player holds some sound after the last piece is written: wait for it, still listening for stop().
        memScoped {
            val status = alloc<IntVar>()
            while (generation.value == mine) {
                if (waitpid(pid, status.ptr, WNOHANG) != 0) return written == pcm.size && status.value == 0
                delay(20)
            }
            kill(pid, SIGKILL)
            waitpid(pid, status.ptr, 0)
        }
        return false
    }

    /** The default output's name, volume per channel and mute, or null where pactl cannot say. */
    private fun readSink(): SinkState? {
        val name = pactl("get-default-sink")?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val volume = pactl("get-sink-volume", name)?.let(::sinkVolume) ?: return null
        val mute = pactl("get-sink-mute", name) ?: return null
        return SinkState(name, volume, mute.contains("yes"))
    }

    /** pactl in the C locale, so its words are the ones read here. */
    private fun pactl(vararg arguments: String): String? =
        if (hasProgram("pactl")) capture(listOf("env", "LC_ALL=C", "pactl") + arguments) else null

    private class SinkState(val name: String, val volume: List<Int>, val muted: Boolean)

    private companion object {
        const val RATE = 44100
        const val FADE_FRAMES = 2205
        const val CHUNK = 4096
    }
}

/** The raw volume of each channel from `pactl get-sink-volume` ("front-left: 32768 /  50% / -18.06 dB, ..."). */
internal fun sinkVolume(text: String): List<Int>? =
    Regex(""":\s*(\d+)\s*/\s*\d+%""").findAll(text).map { it.groupValues[1].toInt() }.toList().ifEmpty { null }

/** True when `pactl list sink-inputs` lists a stream that is not paused (corked). */
internal fun soundIsPlaying(text: String): Boolean =
    text.split("Sink Input #").drop(1).any { "Corked: yes" !in it }
