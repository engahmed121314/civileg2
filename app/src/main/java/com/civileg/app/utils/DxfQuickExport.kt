package com.civileg.app.utils

import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.civileg.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.civileg.app.domain.calculations.utils.BbsEntry

/**
 * One-tap DXF export for design screens.
 *
 * Writes a standalone AC1027 DXF to the app documents folder and offers the
 * platform share/save sheet, so the file can be opened in AutoCAD, BricsCAD,
 * LibreCAD, DWG TrueView or any online CAD viewer.
 */
object DxfQuickExport {

    /** Sanitized, user-facing base name (ASCII only — ADR-009). */
    private fun safeName(baseName: String): String =
        baseName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "Drawing" }

    private const val TAG = "DxfQuickExport"

    private fun write(context: Context, drawing: DxfDrawable, baseName: String, bbsEntries: List<BbsEntry> = emptyList()): File? {
        val directory = File(
            context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir,
            "DXF"
        ).apply { mkdirs() }
        val target = File(directory, "${safeName(baseName)}_${System.currentTimeMillis()}.dxf")
        val written = DxfExporter.forExport(context).exportDxf(drawing, target.absolutePath, bbsEntries)
        // A toast disappears with the screen; this line is what a log, a bug report or a test can read. The
        // exporter returns null without throwing when the trial drawing quota refuses, and logs its own throw.
        if (written == null) {
            Log.e(TAG, "no dxf written for $baseName at ${target.absolutePath}: the exporter returned null " +
                "(trial drawing quota refused, or the write threw - DxfExporter logs the throw)")
        }
        return written
    }

    private fun share(context: Context, file: File, baseName: String) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, safeName(baseName))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, safeName(baseName)))
        } catch (_: Exception) {
            // No share target — the file is still written and the toast below reports it.
        }
    }

    /**
     * Export [drawing] off the main thread, then open the share sheet.
     *
     * @param onComplete receives the written file, or null when there was no
     *   drawing / writing failed. Always invoked on the main thread.
     */
    fun export(
        context: Context,
        drawing: DxfDrawable?,
        baseName: String,
        scope: CoroutineScope,
        bbsEntries: List<BbsEntry> = emptyList(),
        onComplete: (File?) -> Unit = {}
    ) {
        if (drawing == null) {
            // The page had nothing to draw: a result that is missing or refused. Recorded here as well as
            // reported by the page, so an export that produces no file always leaves a reason behind.
            Log.w(TAG, "no dxf written for $baseName: the page passed no drawing")
            onComplete(null)
            return
        }
        scope.launch {
            // A throw here is the one case that used to leave no trace at all: runCatching dropped the throwable, so
            // the only line printed was the "returned null" one below, which pointed at nothing.
            val file = withContext(Dispatchers.IO) {
                try {
                    write(context, drawing, baseName, bbsEntries)
                } catch (t: Throwable) {
                    Log.e(TAG, "dxf write threw for $baseName: ${t.javaClass.simpleName}: ${t.message}", t)
                    null
                }
            }
            withContext(Dispatchers.Main) {
                if (file != null) {
                    share(context, file, baseName)
                    Toast.makeText(
                        context,
                        context.getString(R.string.export_dxf_created, file.name),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    // A failed write must be visible; the drawing == null case is reported by the calling page.
                    Log.e(TAG, "no dxf file for $baseName: the write returned null (see the line above)")
                    Toast.makeText(context, context.getString(R.string.plan2d_dxf_failed), Toast.LENGTH_LONG).show()
                }
                onComplete(file)
            }
        }
    }
}
