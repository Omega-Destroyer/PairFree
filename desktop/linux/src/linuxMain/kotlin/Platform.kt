@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gtk.g_object_get
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_settings_get_default
import io.github.omegadestroyer.pairfree.ui.SystemColors
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.concurrent.AtomicInt
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import platform.posix.getenv
import platform.posix.readlink
import platform.posix.uname
import platform.posix.utsname

private var darkAsked: TimeMark? = null
private var dark = true
private var colors = SystemColors(accent = 0xFF3584E4.toInt(), night = dark)

/**
 * System accent/dark-mode: the desktop's preference through the portal, else GTK's own setting; the accent is a default
 * until the portal's is read. The screens ask on every frame, so the answer is kept for two seconds.
 */
fun linuxSystemColors(): SystemColors {
    if (darkAsked.let { it == null || it.elapsedNow().inWholeMilliseconds > 2000 }) {
        val next = portalPrefersDark() ?: gtkPrefersDark()
        if (next != dark) {
            dark = next
            colors = SystemColors(accent = 0xFF3584E4.toInt(), night = dark)
        }
        darkAsked = TimeSource.Monotonic.markNow()
    }
    return colors
}

private fun gtkPrefersDark(): Boolean = memScoped {
    val settings = gtk_settings_get_default() ?: return true
    val preferDark = alloc<IntVar>()
    // g_object_get is varargs in C; cinterop exposes it - pass property name + pointer + null terminator.
    g_object_get(settings, "gtk-application-prefer-dark-theme", preferDark.ptr, null)
    preferDark.value != 0
}

/** Removes what a Linux update left beside the program: the copy it replaced and the download it did not use. */
fun afterUpdateCleanUp(restarted: Boolean) {
    val exe = installedProgramPath() ?: return
    cleanUpBeside(exe)
}

/** The program's own file path, from /proc/self/exe; null when the system does not expose it. */
internal fun programPath(): String? = memScoped {
    val buffer = allocArray<ByteVar>(4096)
    val length = readlink("/proc/self/exe", buffer, 4095u)
    if (length <= 0) return@memScoped null
    buffer[length.toInt()] = 0
    buffer.toKString()
}

/** True when the AppImage runtime started this copy. The program then runs from a read-only mount, so an update replaces the AppImage file itself. */
internal fun runningFromAppImage(): Boolean = getenv("APPIMAGE") != null

/**
 * True inside a Flatpak sandbox. Flatpak's own update mechanism supersedes PairFree's GitHub check there
 * (docs/LINUX.md, Updates; the Flatpak manifest, flatpak/io.github.omegadestroyer.PairFree.yml, requests no
 * general network for that reason), so the check and the install button are hidden under Flatpak
 * (AppWindow.kt's `canCheckUpdates`/`canInstallUpdates`) rather than failing without `--share=network`.
 * `FLATPAK_ID` is set for every sandboxed app; `/.flatpak-info` is Flatpak's own documented, file-based test and
 * stays as a fallback for a build that does not set the variable.
 */
internal fun runningFromFlatpak(): Boolean = getenv("FLATPAK_ID") != null || SystemFileSystem.exists(Path("/.flatpak-info"))

/** The file an update replaces and a restart starts: the AppImage file when running from one, else the program's own path. */
internal fun installedProgramPath(): String? = getenv("APPIMAGE")?.toKString()?.takeIf { it.isNotBlank() } ?: programPath()

/** The machine name the release assets use: x86_64 or aarch64. */
internal fun linuxArch(): String = memScoped {
    val info = alloc<utsname>()
    if (uname(info.ptr) != 0) return@memScoped "x86_64"
    when (val machine = info.machine.toKString()) {
        "arm64" -> "aarch64"
        else -> machine
    }
}

private val restartAfterUpdate = AtomicInt(0)

/** Asks the program to start the newly installed copy once the window has closed. */
internal fun requestRestartAfterUpdate() {
    restartAfterUpdate.value = 1
}

/** True once after an update asked for a restart. */
fun takeRestartAfterUpdate(): Boolean = restartAfterUpdate.compareAndSet(1, 0)

/** Starts the program at [programPath] again, with the flag that tells it to clean up after the update. */
fun restartUpdatedProgram(): Boolean {
    val exe = installedProgramPath() ?: return false
    return launchProgram(listOf(exe, "--restarted"))
}

/** Removes the temporary files a self-update leaves beside [executable]. */
internal fun cleanUpBeside(executable: String) {
    for (suffix in listOf(".old", ".new", ".tmp")) {
        try {
            SystemFileSystem.delete(Path("$executable$suffix"), mustExist = false)
        } catch (_: Exception) {
            // A leftover we cannot remove must not stop the program from starting.
        }
    }
}
