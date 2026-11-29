@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gtk.GtkSettings
import io.github.omegadestroyer.pairfree.linux.gtk.g_object_get
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_settings_get_default
import io.github.omegadestroyer.pairfree.ui.SystemColors
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.cinterop.IntVar

/** System accent/dark-mode: reads GTK's prefer-dark setting; accent is a reasonable default until portal accent is wired. */
fun linuxSystemColors(): SystemColors = memScoped {
    val settings = gtk_settings_get_default()
    var night = true
    if (settings != null) {
        val preferDark = alloc<IntVar>()
        // g_object_get is varargs in C; cinterop exposes it - pass property name + pointer + null terminator.
        g_object_get(settings, "gtk-application-prefer-dark-theme", preferDark.ptr, null)
        night = preferDark.value != 0
    }
    SystemColors(accent = 0xFF3584E4.toInt(), night = night)
}

/** Removes leftover files from a previous update attempt. No-op on Linux until self-update is wired. */
fun afterUpdateCleanUp(restarted: Boolean) {
    // TODO: Linux self-update cleanup
}
