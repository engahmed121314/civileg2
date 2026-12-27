// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash evidence, on the device and nowhere else.
 *
 * An uncaught exception on Android closes the process with no message the engineer can read, so a page that
 * "just closes" costs a report, a question and a day. This writes one file the next launch can show: the
 * exception, the top frames, the app version, the device and the last lines of logcat.
 *
 * Nothing is uploaded. The file is written to the app's own external files directory, read back by
 * [CrashReportCard] on the next launch, and leaves the device only if the engineer taps Share.
 *
 * This is an instrument, not a fix. It names nothing and hides nothing.
 */
object CrashReporter {

    private const val FILE_NAME = "crash_last.txt"
    private const val LOGCAT_LINES = 40

    /** Set once so a second install() cannot chain the handler onto itself. */
    private var previous: Thread.UncaughtExceptionHandler? = null

    /** Install the handler. Call as the first statement of Application.onCreate. */
    fun install(context: Context) {
        if (previous != null) return
        val app = context.applicationContext
        previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Write first, then let the platform do what it was going to do: the process still dies.
            runCatching { write(app, thread, error) }
            val chain = previous
            if (chain != null) chain.uncaughtException(thread, error)
        }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val file = File(dir, FILE_NAME)
        val report = StringBuilder()
        report.appendLine("CRASH REPORT")
        report.appendLine("app: " + versionName(context) + " (" + versionCode(context) + ")")
        report.appendLine("device: " + Build.MANUFACTURER + " " + Build.MODEL)
        report.appendLine("android: " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")")
        report.appendLine("time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        report.appendLine("thread: " + thread.name)
        report.appendLine("EXCEPTION: " + error.javaClass.name + ": " + (error.message ?: ""))
        // The three frames the card shows, in the same shape the card reads back.
        error.stackTrace.take(3).forEach { report.appendLine("AT: " + it.toString()) }
        report.appendLine("--- stack trace ---")
        report.appendLine(error.stackTraceToString())
        report.appendLine("--- logcat, last " + LOGCAT_LINES + " lines ---")
        report.appendLine(logcat())
        file.writeText(report.toString())
    }

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    private fun versionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrDefault(0L)

    /**
     * The last lines this app wrote. Since Android 4.1 an app sees only its own log, so this is the app's own
     * trail and not the whole system's; on some builds it comes back empty, which the report says by being empty.
     */
    private fun logcat(): String = runCatching {
        val process = ProcessBuilder("logcat", "-d", "-t", LOGCAT_LINES.toString()).redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        text.trim()
    }.getOrDefault("")

    fun file(context: Context): File? =
        context.getExternalFilesDir(null)?.let { File(it, FILE_NAME) }?.takeIf { it.isFile && it.length() > 0L }

    fun text(context: Context): String {
        val f = file(context) ?: return ""
        return runCatching { f.readText() }.getOrDefault("")
    }

    /** The exception line and the top three frames, exactly as the file holds them. */
    fun headline(context: Context): List<String> =
        text(context).lines().filter { it.startsWith("EXCEPTION: ") || it.startsWith("AT: ") }.take(4)

    fun clear(context: Context) {
        runCatching { file(context)?.delete() }
    }
}

/**
 * The card the home screen shows while a report is waiting: what died, where, and a way to get it to a human.
 * English on an English build, Arabic on an Arabic one, the same way the rest of the page is chosen.
 */
@Composable
fun CrashReportCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var lines by remember { mutableStateOf(CrashReporter.headline(context)) }
    if (lines.isEmpty()) return
    val arabic = com.civileg.app.ui.compose.components.common.isArabicUi()
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (arabic) "تقرير عن آخر توقف" else "Last crash report",
                style = MaterialTheme.typography.titleSmall
            )
            lines.forEach { line ->
                Text(text = line, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp)
            }
            Row {
                TextButton(onClick = {
                    val clip = context.getSystemService(ClipboardManager::class.java)
                    clip?.setPrimaryClip(ClipData.newPlainText("crash", CrashReporter.text(context)))
                }) { Text(if (arabic) "نسخ" else "Copy") }
                TextButton(onClick = { share(context) }) { Text(if (arabic) "مشاركة" else "Share") }
                TextButton(onClick = {
                    CrashReporter.clear(context)
                    lines = emptyList()
                }) { Text(if (arabic) "حذف" else "Delete") }
            }
        }
    }
}

/** Share the report file itself through the app's existing FileProvider (external_root covers its directory). */
private fun share(context: Context) {
    val f = CrashReporter.file(context) ?: return
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".provider", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Crash report " + f.name)
            putExtra(Intent.EXTRA_TEXT, CrashReporter.text(context))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Crash report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
