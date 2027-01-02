package io.github.omegadestroyer.pairfree

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The last crash, kept on the phone so that a report can carry it: release builds log nothing, and a crash is otherwise
 * lost (issue #598). Only the exception's type and the lines of code it passed are kept, never its message, which could
 * hold an address or a device's name. Nothing is sent anywhere; the user copies the report.
 */
internal object CrashRecord {
    private const val PREFS = "crash"
    private const val KEY = "last"
    private const val FRAMES = 25
    private const val CAUSES = 3

    fun install(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { prefs.edit(commit = true) { putString(KEY, describe(version, error)) } }
            next?.uncaughtException(thread, error)
        }
    }

    private fun describe(version: String?, error: Throwable): String = buildString {
        append("PairFree $version, Android API ${Build.VERSION.SDK_INT}, ")
        append(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").format(LocalDateTime.now(ZoneOffset.UTC)))
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth++ < CAUSES) {
            append("\n").append(if (depth > 1) "caused by " else "").append(cause.javaClass.name)
            for (frame in cause.stackTrace.take(FRAMES)) append("\n  at ${frame.className}.${frame.methodName}:${frame.lineNumber}")
            cause = cause.cause?.takeIf { it !== cause }
        }
    }

    /** The section a report ends with, or nothing when the app has never crashed. */
    fun section(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.let { "\n\nLast crash\n$it\n" }.orEmpty()
}
