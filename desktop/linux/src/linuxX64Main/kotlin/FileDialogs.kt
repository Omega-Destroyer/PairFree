@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import platform.posix.fclose
import platform.posix.fgets
import platform.posix.pclose
import platform.posix.popen
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.refTo
import kotlinx.cinterop.toKString

/**
 * Simple file dialogs via zenity/kdialog when available. GTK4 GtkFileDialog is async; this keeps the Host
 * contract synchronous for now. Returns null/false on cancel or missing tool.
 */
internal object FileDialogs {
    fun openText(): String? {
        val path = commandOutput("zenity --file-selection --title='Open' 2>/dev/null")
            ?: commandOutput("kdialog --getopenfilename . 2>/dev/null")
            ?: return null
        val p = path.trim().takeIf { it.isNotEmpty() } ?: return null
        return try {
            SystemFileSystem.source(Path(p)).buffered().use { it.readString() }
        } catch (_: Exception) {
            null
        }
    }

    fun saveText(name: String, text: String): Boolean {
        val safeName = name.replace("\"", "")
        val path = commandOutput("zenity --file-selection --save --confirm-overwrite --filename=\"$safeName\" 2>/dev/null")
            ?: commandOutput("kdialog --getsavefilename \"$safeName\" 2>/dev/null")
            ?: return false
        val p = path.trim().takeIf { it.isNotEmpty() } ?: return false
        return try {
            SystemFileSystem.sink(Path(p)).buffered().use { it.writeString(text) }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun commandOutput(command: String): String? = memScoped {
        val f = popen(command, "r") ?: return null
        try {
            val buf = ByteArray(4096)
            val line = fgets(buf.refTo(0), buf.size, f) ?: return null
            buf.toKString().trimEnd('\n', '\r')
        } finally {
            pclose(f)
        }
    }
}
