package com.whatsgo.app.core.crash

import android.content.Context
import android.os.Build
import android.util.Log
import com.whatsgo.app.BuildConfig
import java.io.File
import java.util.Date

private const val LIMIT_CHARS = 64 * 1024

/** Errors kept on this phone only, so they can be shared by hand. Nothing is uploaded. */
object CrashLog {
    fun file(context: Context): File = File(context.filesDir, "crash_log.txt")

    /** Records crashes, then lets Android handle them as before. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record(app, "crash on ${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
    }

    fun record(context: Context, what: String, error: Throwable) {
        runCatching {
            val header = "${Date()} $what, version ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.SDK_INT}"
            append(file(context), "$header\n${redact(error.stackTraceToString())}\n")
        }
    }

    /** Adds to the end, dropping the oldest text once the file is full. */
    @Synchronized
    internal fun append(file: File, entry: String, limit: Int = LIMIT_CHARS) {
        val old = if (file.exists()) file.readText() else ""
        file.writeText((old + entry).takeLast(limit))
    }

    /** Takes out chat addresses and long numbers, which could name a person or a message. */
    internal fun redact(text: String): String = text
        .replace(Regex("""[\w.:+-]+@(s\.whatsapp\.net|g\.us|lid|newsletter|broadcast)"""), "<address>")
        .replace(Regex("""\+?\d{7,}"""), "<number>")
        .replace(Regex("""\b[0-9A-F]{16,}\b"""), "<id>")

    fun logUncaught(context: Context, tag: String, error: Throwable) {
        Log.e(tag, "background work failed", error)
        record(context, "background error in $tag", error)
    }
}
