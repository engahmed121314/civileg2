// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object ExportUtils {
    
    fun sharePdf(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                file
            )
            
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Civil EG Design Report")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            
            context.startActivity(Intent.createChooser(intent, "Share Report"))
        } catch (e: Exception) {
            Toast.makeText(context, "Unable to share PDF: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    
    fun openPdf(context: Context, file: File) {
        openFile(context, file, "application/pdf")
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share File"))
        } catch (e: Exception) {
            Toast.makeText(context, "Unable to share file: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun openFile(context: Context, file: File, mimeType: String = "*/*") {
        try {
            if (!file.exists()) {
                Toast.makeText(context, "File not found", Toast.LENGTH_LONG).show()
                return
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            // No viewer installed: keep the file reachable. Save a copy where the user can find it
            // (app Downloads folder, no permission needed) and open the share sheet.
            val saved = try {
                context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
                    ?.let { copyToDir(file, it) }
            } catch (_: Exception) { null }
            val where = saved?.absolutePath ?: file.absolutePath
            Toast.makeText(context, "No viewer installed. Saved to $where", Toast.LENGTH_LONG).show()
            shareFile(context, file, mimeType)
        } catch (e: Exception) {
            Toast.makeText(context, "Error opening file: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** Copies [file] into [dir] (created if needed) and returns the copy. */
    fun copyToDir(file: File, dir: File): File {
        dir.mkdirs()
        val out = File(dir, file.name)
        file.copyTo(out, overwrite = true)
        return out
    }

    /**
     * Publishes [file] where the engineer can find it, and returns where that is in words he can act on.
     *
     * An export that lands only in the app's cache is a file he cannot reach: the cache can be cleared by the system
     * the moment the app closes, and no file manager on a modern Android shows it. On Android 10 and later the copy
     * goes into the system Downloads collection through MediaStore, so it appears in his Files app and in any
     * download list, needs no permission, and stays until he deletes it. On the older versions this app still runs
     * on, the public Downloads folder needs a permission the app does not hold, so the copy goes into the app's own
     * Downloads folder and the returned text names that path instead of claiming a place it did not reach.
     *
     * The copy is returned as text, not shown as a toast: a toast is gone in two seconds, and the one thing the
     * engineer needs after pressing export is where the file went.
     */
    fun saveToDownloads(context: Context, file: File, mimeType: String, displayName: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    val written = runCatching {
                        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
                    }.getOrDefault(false)
                    if (written) {
                        values.clear()
                        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        return Environment.DIRECTORY_DOWNLOADS + "/" + displayName
                    }
                    // A half-written row would show him a file that does not open: take it back out.
                    runCatching { resolver.delete(uri, null, null) }
                }
            } catch (e: Exception) {
                // Fall through to the app's own folder; the caller still gets a place that exists.
            }
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val copy = copyToDir(file, dir)
        return copy.absolutePath
    }
}
