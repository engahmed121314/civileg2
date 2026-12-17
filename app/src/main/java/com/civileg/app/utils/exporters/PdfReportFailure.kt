package com.civileg.app.utils.exporters

import java.io.File

/**
 * What a PDF report that threw leaves behind, and what it says.
 *
 * The reporter opens an iText [com.itextpdf.layout.Document] on the output path and closes it only on the success
 * path. When a section throws, the writer is never closed, so no trailer and no cross-reference table are written:
 * the file on disk is a valid-looking `%PDF` header and a few objects that no reader will open. That file used to
 * stay where it was, which is how a page whose report failed looked exactly like a page whose report produced a
 * corrupt PDF - the page-artifact gate reported "not a readable PDF" and the reason was only ever in a log line
 * nothing captured.
 *
 * Two things, in one place so both are testable without iText and without a device: delete the half-written file,
 * and state the reason in one sentence a person can act on.
 */
object PdfReportFailure {

    /** Deletes the half-written report at [outputPath]. True when a file was there and is now gone. */
    fun clean(outputPath: String): Boolean {
        val file = File(outputPath)
        return try {
            file.isFile && file.delete()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * The reason, as the page and the log state it. An exception with no message still names what was thrown: "the
     * report failed" with no name behind it is the sentence this whole change exists to stop printing.
     */
    fun reason(t: Throwable): String =
        t.message?.trim()?.takeIf { it.isNotEmpty() } ?: t.javaClass.simpleName
}
