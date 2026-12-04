package io.github.omegadestroyer.pairfree.shell

/**
 * The test double of the desktop's string table for the legacy words lookup (SettingWords.kt, copied here by the `legacyWords` task): it says the name of
 * the string a lookup chose, with its arguments, instead of the English text, so the golden snapshot records which entry names each word.
 */
class DesktopStrings {
    fun text(key: String, vararg args: Any?): String = if (args.isEmpty()) key else key + "(" + args.joinToString(",") + ")"
}
