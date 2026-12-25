package io.github.omegadestroyer.pairfree.linux

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.io.readString
import kotlinx.io.writeString

/**
 * Simple file dialogs via zenity or kdialog when available. GTK4 GtkFileDialog is async; this keeps the Host
 * contract synchronous for now. Returns null/false on cancel or missing tool.
 */
internal object FileDialogs {
    fun openText(): String? {
        val path = choose(
            zenity = listOf("zenity", "--file-selection", "--title=Open"),
            kdialog = listOf("kdialog", "--getopenfilename", "."),
        ) ?: return null
        return try {
            SystemFileSystem.source(Path(path)).buffered().use { it.readString() }
        } catch (_: Exception) {
            null
        }
    }

    /** A binary file (the dialog's own filter shows every file): its name and bytes, or null. */
    fun openBytes(): Pair<String, ByteArray>? {
        val path = choose(
            zenity = listOf("zenity", "--file-selection", "--title=Open"),
            kdialog = listOf("kdialog", "--getopenfilename", "."),
        ) ?: return null
        return try {
            path.substringAfterLast('/') to SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() }
        } catch (_: Exception) {
            null
        }
    }

    fun saveText(name: String, text: String): Boolean {
        val path = choose(zenitySave(name), kdialogSave(name)) ?: return false
        return try {
            SystemFileSystem.sink(Path(path)).buffered().use { it.writeString(text) }
            true
        } catch (_: Exception) {
            false
        }
    }

    /** The suggested name is one argument whatever it holds: it can come from an imported profile. */
    fun zenitySave(name: String): List<String> = listOf("zenity", "--file-selection", "--save", "--confirm-overwrite", "--filename=$name")

    /** A name starting with a dash would read as an option, so it is given as a path. */
    fun kdialogSave(name: String): List<String> = listOf("kdialog", "--getsavefilename", if (name.startsWith("-")) "./$name" else name)

    /** The path chosen in the first of the two dialog programs there is. */
    private fun choose(zenity: List<String>, kdialog: List<String>): String? {
        val command = listOf(zenity, kdialog).firstOrNull { hasProgram(it.first()) } ?: return null
        return capture(command)?.trimEnd('\n', '\r')?.takeIf(String::isNotEmpty)
    }
}
