package com.civileg.app.utils.exporters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * A report that throws leaves a file no reader will open: the writer never got its trailer. That file is deleted, and
 * the reason it is gone is stated in one sentence. Both halves are pure, so they are tested here rather than left to a
 * device run that cannot see them.
 */
class PdfReportFailureTest {

    @Test
    fun `the half-written report is deleted`() {
        val file = Files.createTempFile("RetainingWall_Report_", ".pdf").toFile()
        file.writeBytes(ByteArray(8191) { 0x20 })
        assertTrue("the file exists before the failure is handled", file.isFile)
        assertTrue("clean must report that it removed the file", PdfReportFailure.clean(file.absolutePath))
        assertFalse("a file no reader can open must not survive the failure", file.exists())
    }

    @Test
    fun `cleaning a path with no file says so and does not throw`() {
        val dir = Files.createTempDirectory("pdf-failure-").toFile()
        val missing = File(dir, "never-written.pdf")
        assertFalse("nothing to delete", PdfReportFailure.clean(missing.absolutePath))
        // A directory is not a report: deleting it would be worse than leaving it, and the failure path must not throw.
        assertFalse("a directory is not a half-written report", PdfReportFailure.clean(dir.absolutePath))
        assertTrue("the directory is still there", dir.isDirectory)
    }

    @Test
    fun `the reason is the exception's own message`() {
        assertEquals("Couldn't find trailer dictionary",
            PdfReportFailure.reason(RuntimeException("Couldn't find trailer dictionary")))
        assertEquals("padding is not part of the reason",
            "trailer", PdfReportFailure.reason(RuntimeException("  trailer \n")))
    }

    @Test
    fun `an exception with no message still names what was thrown`() {
        // "PDF export failed: null" is the sentence this exists to stop printing.
        assertEquals("NullPointerException", PdfReportFailure.reason(NullPointerException()))
        assertEquals("IllegalStateException", PdfReportFailure.reason(IllegalStateException("   ")))
    }

    @Test
    fun `a Throwable that is not an Exception is reported the same way`() {
        // The reporter's second catch is a Throwable: an OutOfMemoryError mid-report takes the same path.
        assertEquals("OutOfMemoryError", PdfReportFailure.reason(OutOfMemoryError()))
        assertEquals("Failed to allocate a 16777228 byte allocation",
            PdfReportFailure.reason(OutOfMemoryError("Failed to allocate a 16777228 byte allocation")))
    }
}
