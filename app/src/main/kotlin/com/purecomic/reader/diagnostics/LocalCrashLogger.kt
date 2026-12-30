package com.purecomic.reader.diagnostics

import android.content.Context
import android.os.Build
import com.purecomic.reader.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CrashLogEntry(
    val fileName: String,
    val timestampMs: Long,
    val content: String,
)

/**
 * Purely local crash logger (zero network uploads).
 * Stores uncaught exception stacktraces in `filesDir/crash_logs/`, keeping only the newest 5 files.
 */
object LocalCrashLogger {
    private const val DIR_NAME = "crash_logs"
    private const val MAX_LOGS = 5
    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeCrashLog(appContext, thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun listLogs(context: Context): List<CrashLogEntry> {
        val dir = logsDir(context)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".log") }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                CrashLogEntry(
                    fileName = file.name,
                    timestampMs = file.lastModified(),
                    content = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("读取日志失败"),
                )
            }
    }

    fun clearLogs(context: Context) {
        val dir = logsDir(context)
        if (dir.isDirectory) {
            dir.listFiles().orEmpty().forEach { it.delete() }
        }
    }

    private fun writeCrashLog(context: Context, thread: Thread, throwable: Throwable) {
        val dir = logsDir(context).apply { if (!exists()) mkdirs() }
        val now = System.currentTimeMillis()
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(now))
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val report = buildString {
            appendLine("Time: ${sdf.format(Date(now))}")
            appendLine("App: PureComic ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(sw.toString())
        }
        File(dir, "crash_$fileStamp.log").writeText(report, Charsets.UTF_8)
        val files = dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".log") }
            .sortedByDescending { it.lastModified() }
        files.drop(MAX_LOGS).forEach { it.delete() }
    }

    private fun logsDir(context: Context): File = File(context.applicationContext.filesDir, DIR_NAME)
}
