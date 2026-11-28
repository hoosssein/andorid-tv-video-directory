package dev.kidstv.shelf

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Saves crash details to a file so the next app start can show them on screen.
 *
 * - [pending]: a crash the user has not seen yet. The app opens the error screen instead of the home screen.
 * - [last]: the newest crash, kept until cleared from the phone editor, so a parent can copy it.
 */
object CrashReporter {

    private const val PENDING_FILE = "crash-pending.txt"
    private const val LAST_FILE = "crash-last.txt"

    /** Shorter text makes a less dense QR code, which a phone can scan from the sofa. */
    const val QR_LIMIT = 1_600

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { save(app, error, "Crash in thread \"${thread.name}\"") }
            if (previous != null) previous.uncaughtException(thread, error) else exitProcess(10)
        }
    }

    fun save(context: Context, error: Throwable, where: String) {
        val report = buildReport(context, error, where)
        File(context.filesDir, PENDING_FILE).writeText(report)
        File(context.filesDir, LAST_FILE).writeText(report)
    }

    fun pending(context: Context): String? = read(File(context.filesDir, PENDING_FILE))

    fun last(context: Context): String? = read(File(context.filesDir, LAST_FILE))

    /** The user saw the error screen. The report stays available as [last]. */
    fun markSeen(context: Context) {
        File(context.filesDir, PENDING_FILE).delete()
    }

    fun clearAll(context: Context) {
        File(context.filesDir, PENDING_FILE).delete()
        File(context.filesDir, LAST_FILE).delete()
    }

    /** A shorter report that fits in a QR code: header, causes, and the first lines of each stack. */
    fun compact(report: String): String {
        if (report.length <= QR_LIMIT) return report
        val out = StringBuilder()
        var framesInBlock = 0
        for (line in report.lineSequence()) {
            val trimmed = line.trim()
            val isFrame = trimmed.startsWith("at ")
            if (!isFrame) framesInBlock = 0
            if (isFrame && ++framesInBlock > 6) continue
            if (trimmed.startsWith("...")) continue
            if (out.length + line.length + 1 > QR_LIMIT) break
            out.append(line).append('\n')
        }
        return out.toString()
    }

    private fun read(file: File): String? = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()

    private fun buildReport(context: Context, error: Throwable, where: String): String {
        val version = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        return buildString {
            appendLine("Kids TV Shelf $version")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Time: $time")
            appendLine(where)
            append(stack)
        }
    }
}
