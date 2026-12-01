@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gtk.g_object_get
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_settings_get_default
import io.github.omegadestroyer.pairfree.ui.SystemColors
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.cinterop.IntVar
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private var darkAsked: TimeMark? = null
private var dark = true

/**
 * System accent/dark-mode: the desktop's preference through the portal, else GTK's own setting; the accent is a default
 * until the portal's is read. The screens ask on every frame, so the answer is kept for two seconds.
 */
fun linuxSystemColors(): SystemColors {
    if (darkAsked.let { it == null || it.elapsedNow().inWholeMilliseconds > 2000 }) {
        dark = portalPrefersDark() ?: gtkPrefersDark()
        darkAsked = TimeSource.Monotonic.markNow()
    }
    return SystemColors(accent = 0xFF3584E4.toInt(), night = dark)
}

private fun gtkPrefersDark(): Boolean = memScoped {
    val settings = gtk_settings_get_default() ?: return true
    val preferDark = alloc<IntVar>()
    // g_object_get is varargs in C; cinterop exposes it - pass property name + pointer + null terminator.
    g_object_get(settings, "gtk-application-prefer-dark-theme", preferDark.ptr, null)
    preferDark.value != 0
}

/** Removes leftover files from a previous update attempt. No-op on Linux until self-update is wired. */
fun afterUpdateCleanUp(restarted: Boolean) {
    // TODO: Linux self-update cleanup
}
