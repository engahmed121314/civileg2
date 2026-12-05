package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ConnectionPdfExportTest {
    private fun outcome(generate: () -> File?): Pair<File?, String?> {
        var file: File? = null
        var error: String? = null
        ConnectionPdfExport.run("Bolt", generate, { file = it }, { error = it })
        return file to error
    }

    @Test fun nullPdfIsReportedNotSwallowed() {
        val (file, error) = outcome { null }
        assertNull(file)
        assertTrue(error!!.startsWith("Bolt PDF export failed at generation"))
    }

    @Test fun thrownErrorIsReportedWithItsReason() {
        val (file, error) = outcome { throw IllegalStateException("font missing") }
        assertNull(file)
        assertEquals("Bolt PDF export failed at generation: font missing", error)
    }

    @Test fun thrownErrorWithoutMessageNamesItsType() {
        val (_, error) = outcome { throw IllegalStateException() }
        assertEquals("Bolt PDF export failed at generation: IllegalStateException", error)
    }

    @Test fun producedFileIsPassedOnAndNoErrorIsRaised() {
        val f = File.createTempFile("conn", ".pdf").apply { writeText("%PDF-1.4"); deleteOnExit() }
        val (file, error) = outcome { f }
        assertEquals(f, file)
        assertNull(error)
    }

    @Test fun missingOrEmptyFileIsAFileWriteFailure() {
        val missing = File("does-not-exist-conn.pdf")
        val (f1, e1) = outcome { missing }
        assertNull(f1)
        assertTrue(e1!!.startsWith("Bolt PDF export failed at file write"))
        val empty = File.createTempFile("conn", ".pdf").apply { deleteOnExit() }
        val (f2, e2) = outcome { empty }
        assertNull(f2)
        assertTrue(e2!!.startsWith("Bolt PDF export failed at file write"))
    }
}
