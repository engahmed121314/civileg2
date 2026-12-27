// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.trial

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.civileg.app.BuildConfig
import com.civileg.app.R
import com.itextpdf.kernel.pdf.PdfWriter
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Thrown by a PDF writer when the free trial has no exports left. */
class TrialEndedException(val kind: TrialKind, message: String) : IOException(message)

/**
 * Free-version daily export quota: 10 PDF reports and 10 drawing exports (DXF or IFC)
 * per day in the free flavor's release build, resetting at local midnight. Debug builds
 * and the play flavor are never limited.
 *
 * What counts: every PDF file written is one report, every DXF or IFC file written is one
 * drawing, so a combined PDF + DXF export costs one of each. CSV and re-sharing a file that
 * already exists are not counted. A re-export counts again.
 *
 * Only exporting is limited. Screens, calculations and saving stay free.
 *
 * Counters are kept in SharedPreferences and in a file under noBackupFilesDir, stamped with
 * the local epoch day; the higher value of each of today's counters wins, and yesterday's
 * counts do not carry over. This is a deterrent, not DRM: nothing here needs Google Play.
 */
object TrialQuota {
    const val MAX_REPORTS = 10
    const val MAX_DRAWINGS = 10

    /** True only for the free flavor's release build. */
    val enabled: Boolean get() = enabledOverride ?: (BuildConfig.FLAVOR == "free" && !BuildConfig.DEBUG)

    @Volatile internal var enabledOverride: Boolean? = null

    private var appContext: Context? = null
    @Volatile private var core: TrialQuotaCore? = null

    private val _ended = MutableSharedFlow<TrialKind>(extraBufferCapacity = 4)
    /** Emits when an export is refused because the trial is used up. */
    val ended: SharedFlow<TrialKind> = _ended.asSharedFlow()

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        core = TrialQuotaCore(MAX_REPORTS, MAX_DRAWINGS, PrefsStore(app), FileStore(File(app.noBackupFilesDir, ".tq")))
    }

    fun remaining(kind: TrialKind): Int = core?.remaining(kind) ?: Int.MAX_VALUE

    /**
     * Ask to write one file of [kind]. True means go ahead: the export was counted and a
     * "N reports and M drawings left" line was shown. False means the trial is over and the
     * trial-ended dialog was requested.
     */
    fun tryExport(kind: TrialKind): Boolean {
        if (!enabled) return true
        val c = core ?: return true
        val next = c.tryConsume(kind)
        if (next == null) {
            _ended.tryEmit(kind)
            return false
        }
        showRemaining(c.maxReports - next.reportsUsed, c.maxDrawings - next.drawingsUsed)
        return true
    }

    /** For PDF writers: counts one report, or throws [TrialEndedException]. */
    fun consumeReport() {
        if (!tryExport(TrialKind.REPORT)) throw TrialEndedException(TrialKind.REPORT, endedMessage())
    }

    fun pdfWriter(file: File): PdfWriter {
        consumeReport()
        return PdfWriter(file)
    }

    fun pdfWriter(out: () -> OutputStream): PdfWriter {
        consumeReport()
        return PdfWriter(out())
    }

    fun endedMessage(): String =
        appContext?.getString(R.string.trial_ended_message) ?: "Free trial ended"

    private fun showRemaining(reports: Int, drawings: Int) {
        val app = appContext ?: return
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(app, app.getString(R.string.trial_remaining_line, reports, drawings), Toast.LENGTH_SHORT).show()
        }
    }

    private class PrefsStore(context: Context) : CounterStore {
        private val prefs = context.getSharedPreferences("civileg_trial", Context.MODE_PRIVATE)
        override fun read(): TrialState? =
            if (prefs.contains("r") && prefs.contains("d") && prefs.contains("day"))
                TrialState(prefs.getInt("r", 0), prefs.getInt("d", 0), prefs.getLong("day", 0L)) else null
        override fun write(state: TrialState) {
            prefs.edit().putInt("r", state.reportsUsed).putInt("d", state.drawingsUsed).putLong("day", state.day).commit()
        }
    }

    private class FileStore(private val file: File) : CounterStore {
        override fun read(): TrialState? {
            if (!file.exists()) return null
            val p = file.readText().trim().split(":")
            if (p.size != 4) return null
            val r = p[0].toIntOrNull() ?: return null
            val d = p[1].toIntOrNull() ?: return null
            val day = p[2].toLongOrNull() ?: return null
            return if (p[3] == check(r, d, day)) TrialState(r, d, day) else null
        }
        override fun write(state: TrialState) {
            file.parentFile?.mkdirs()
            file.writeText("${state.reportsUsed}:${state.drawingsUsed}:${state.day}:${check(state.reportsUsed, state.drawingsUsed, state.day)}")
        }
        private fun check(r: Int, d: Int, day: Long) = ((r * 31 + d * 17 + day * 13 + 0x5A17) xor 0x3C3C).toString(16)
    }
}
