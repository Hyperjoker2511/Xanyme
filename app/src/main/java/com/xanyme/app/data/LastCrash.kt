package com.xanyme.app.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The last-crash recorder (1.17.3). The crash investigation
 * (2026-12-09) found the app kept NO crash evidence by
 * design: no uncaught-exception handler, no record — a
 * crash left nothing anywhere, and Diagnostics (which only
 * ever sees handled failures) could never show one.
 *
 * This is the minimal answer: [install] wraps the default
 * uncaught-exception handler with one that first writes a
 * single small record — the time and the exception's
 * headline — to `filesDir/last_crash.txt`, then chains to
 * the previous handler, so the process dies exactly as it
 * would have. One record only, overwritten by the next
 * crash; the Diagnostics screen shows it as one line
 * ("Last crash: …"). No stack traces, no UI of its own,
 * no behaviour change beyond the record.
 *
 * A process KILL (the low-memory killer, a native death)
 * runs no app code and can never be recorded this way —
 * this covers the exception class of crash, which is the
 * class that can leave evidence at all.
 */
object LastCrash {

    private const val FILE_NAME = "last_crash.txt"

    @Volatile
    private var installed = false

    /** Wrap the default handler. Idempotent per process. */
    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val time = SimpleDateFormat(
                    "d MMM yyyy, HH:mm", Locale.ENGLISH
                ).format(Date())
                val headline = throwable.javaClass.simpleName +
                    (throwable.message?.takeIf { it.isNotBlank() }
                        ?.let { ": ${it.take(120)}" } ?: "")
                File(appContext.filesDir, FILE_NAME)
                    .writeText("$time — $headline")
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** The recorded line, or null if no crash is on record. */
    fun read(context: Context): String? = runCatching {
        File(context.applicationContext.filesDir, FILE_NAME)
            .takeIf { it.exists() }
            ?.readText()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
