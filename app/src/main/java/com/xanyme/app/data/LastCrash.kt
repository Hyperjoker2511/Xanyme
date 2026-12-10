package com.xanyme.app.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The last-crash recorder (1.17.3; full stack 1.17.7). The
 * crash investigation (2026-12-09) found the app kept NO
 * crash evidence by design: no uncaught-exception handler,
 * no record — a crash left nothing anywhere, and
 * Diagnostics (which only ever sees handled failures) could
 * never show one.
 *
 * [install] wraps the default uncaught-exception handler
 * with one that first writes a single small record to
 * `filesDir/last_crash.txt`, then chains to the previous
 * handler, so the process dies exactly as it would have.
 * One record only, overwritten by the next crash. The file
 * holds three parts, in order:
 *
 *  1. the headline line — time + exception class/message —
 *     which is all Diagnostics prints as "Last crash: …";
 *  2. ONE summary line naming the top focus/framework frame
 *     and the first app frame (`File.kt:line`), which
 *     Diagnostics prints under the headline — the two facts
 *     that say WHERE a crash was thrown from without dumping
 *     the trace on the card;
 *  3. the FULL stack trace, capped so the whole file stays
 *     under ~8 KB. It is read off the device file itself
 *     (`filesDir/last_crash.txt`, e.g. over ADB) when a
 *     headline + summary are not enough.
 *
 * A process KILL (the low-memory killer, a native death)
 * runs no app code and can never be recorded this way —
 * this covers the exception class of crash, which is the
 * class that can leave evidence at all.
 */
object LastCrash {

    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_FILE_CHARS = 8 * 1024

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
                val text = buildString {
                    append(time).append(" — ").append(headline).append('\n')
                    append(summaryLine(throwable)).append('\n')
                    append(throwable.stackTraceToString())
                }
                File(appContext.filesDir, FILE_NAME)
                    .writeText(text.take(MAX_FILE_CHARS))
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * The one-line "where" for a crash: the top
     * androidx.compose.ui.focus frame when the trace has one
     * (the focus crashes this recorder exists to convict),
     * else the top framework frame — plus the first app frame
     * as `File.kt:line`. Plain text, e.g.
     * "FocusRequester.findFocusTargetNode · App: HomeScreen.kt:164".
     */
    private fun summaryLine(throwable: Throwable): String {
        val frames = throwable.stackTrace
        val focusFrame = frames.firstOrNull {
            it.className.startsWith("androidx.compose.ui.focus")
        }
        val frameworkFrame = focusFrame ?: frames.firstOrNull {
            !it.className.startsWith("com.xanyme") &&
                !it.className.startsWith("java.lang.Thread")
        }
        val frameworkText = frameworkFrame?.let { frame ->
            val simpleClass = frame.className.substringAfterLast('.')
            if (focusFrame != null) {
                "$simpleClass.${frame.methodName}"
            } else {
                "$simpleClass.${frame.methodName} (${frame.fileName}:${frame.lineNumber})"
            }
        } ?: "no framework frame"
        val appFrame = frames.firstOrNull {
            it.className.startsWith("com.xanyme")
        }
        val appText = appFrame?.let { "App: ${it.fileName}:${it.lineNumber}" }
            ?: "App: no app frame"
        return "$frameworkText · $appText"
    }

    private fun readLines(context: Context): List<String> = runCatching {
        File(context.applicationContext.filesDir, FILE_NAME)
            .takeIf { it.exists() }
            ?.readText()
            ?.lines()
            ?: emptyList()
    }.getOrDefault(emptyList())

    /** The recorded headline line, or null if no crash is on record. */
    fun read(context: Context): String? =
        readLines(context).firstOrNull()?.trim()?.takeIf { it.isNotBlank() }

    /**
     * The recorded summary line (where the crash was thrown
     * from), or null when no crash is on record — or when the
     * record predates 1.17.7 and has no summary line.
     */
    fun readSummary(context: Context): String? =
        readLines(context).getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
}
