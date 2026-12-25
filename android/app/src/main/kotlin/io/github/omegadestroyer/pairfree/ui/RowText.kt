package io.github.omegadestroyer.pairfree.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import io.github.omegadestroyer.pairfree.rows.Signed
import io.github.omegadestroyer.pairfree.rows.Word
import java.util.concurrent.ConcurrentHashMap

/**
 * The text of a [Word] the rows' lookups (`Rows.words`, in android/core) chose: the entry of strings.xml it names, in the app's language, with its
 * arguments. The core knows names only; this is the Android half, finding each name's resource (the names are kept from shrinking by res/raw/keep.xml).
 * A name no resource has shows as itself, so a missing word is seen at once and never crashes a screen.
 */
private val ids = ConcurrentHashMap<String, Int>()

private fun Context.stringId(name: String): Int = ids.getOrPut(name) { resources.getIdentifier(name, "string", packageName) }

internal fun Context.rowText(word: Word): String {
    if (word.name.isEmpty()) return word.args.first().let { if (it is Signed) signed(it.text) else it.toString() }
    val id = stringId(word.name)
    if (id == 0) return word.name
    val args = word.args.map { when (it) { is Word -> rowText(it); is Signed -> signed(it.text); else -> it } }.toTypedArray()
    if (args.isEmpty()) return getString(id)
    // A format the arguments do not fit (a number's %d given text) shows the name and the arguments, and never crashes the screen.
    return try { getString(id, *args) } catch (e: java.util.IllegalFormatException) { "${word.name} ${args.joinToString(" ")}" }
}

@Composable
internal fun rowText(word: Word): String {
    LocalConfiguration.current // a change of language recomposes, as stringResource does
    return LocalContext.current.rowText(word)
}
