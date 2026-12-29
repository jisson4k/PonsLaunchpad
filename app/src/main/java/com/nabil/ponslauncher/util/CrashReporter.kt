package com.nabil.ponslauncher.util

import android.content.Context
import com.nabil.ponslauncher.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Last-crash catcher. The default uncaught exception handler saves the stack trace,
 * time, app version and current screen to an app-private file, then delegates to the
 * previous handler. Every step is guarded so the reporter can never crash the app itself.
 */
object CrashReporter {
    const val FILE_NAME = "last_crash.txt"
    private const val HANDLED_FILE = "handled_errors.log"
    private const val HANDLED_MAX_BYTES = 16 * 1024

    @Volatile
    var currentScreen: String = "startup"

    @Volatile
    private var installed: Boolean = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        runCatching {
            val app = context.applicationContext
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    val report = buildReport(
                        throwable = throwable,
                        threadName = thread?.name ?: "unknown",
                        timeMs = System.currentTimeMillis(),
                        versionName = BuildConfig.VERSION_NAME,
                        versionCode = BuildConfig.VERSION_CODE,
                        screen = currentScreen
                    )
                    writeCrashFile(crashFile(app), report)
                }
                if (previous != null && previous !== Thread.getDefaultUncaughtExceptionHandler()) {
                    runCatching { previous.uncaughtException(thread, throwable) }
                }
            }
        }
    }

    fun crashFile(context: Context): File = File(context.filesDir, FILE_NAME)

    fun buildReport(
        throwable: Throwable,
        threadName: String,
        timeMs: Long,
        versionName: String,
        versionCode: Int,
        screen: String
    ): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date(timeMs))
        val stack = runCatching { throwable.stackTraceToString() }.getOrElse { throwable.toString() }
        return buildString {
            appendLine("time: $time")
            appendLine("version: $versionName ($versionCode)")
            appendLine("screen: $screen")
            appendLine("thread: $threadName")
            appendLine("error: ${throwable::class.qualifiedName}: ${throwable.message}")
            appendLine("--- stack trace ---")
            appendLine(stack)
        }
    }

    fun writeCrashFile(file: File, report: String): Boolean = runCatching {
        file.parentFile?.mkdirs()
        file.writeText(report, Charsets.UTF_8)
        true
    }.getOrDefault(false)

    fun readReport(file: File): String? = runCatching {
        if (file.exists() && file.length() > 0) file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() } else null
    }.getOrNull()

    fun read(context: Context): String? = readReport(crashFile(context))

    fun clear(context: Context): Boolean = runCatching {
        val f = crashFile(context)
        !f.exists() || f.delete()
    }.getOrDefault(false)

    /** Records a handled (non-fatal) coroutine error for debugging. Never throws. */
    fun noteHandled(context: Context, error: Throwable) {
        runCatching {
            val file = File(context.applicationContext.filesDir, HANDLED_FILE)
            val line = "${System.currentTimeMillis()} [${currentScreen}] ${error::class.simpleName}: ${error.message}\n"
            if (file.exists() && file.length() > HANDLED_MAX_BYTES) file.writeText("")
            file.appendText(line, Charsets.UTF_8)
        }
    }
}
