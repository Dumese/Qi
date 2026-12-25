package com.dumese.qi.core.common.crash

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Local-only crash log recorder. No telemetry or network upload. */
object CrashLogger {
    private const val DIR_NAME = "crashes"
    private const val MAX_FILES = 10

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeCrash(appContext, thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun writeCrash(context: Context, thread: Thread, throwable: Throwable) {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "crash_$stamp.log")
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        file.writeText("Thread: ${thread.name}\nTime: $stamp\n\n$sw")

        val files = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        files.drop(MAX_FILES).forEach { it.delete() }
    }

    fun listLogs(context: Context): List<File> {
        val dir = File(context.filesDir, DIR_NAME)
        return dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    fun clearLogs(context: Context) {
        File(context.filesDir, DIR_NAME).listFiles()?.forEach { it.delete() }
    }
}
