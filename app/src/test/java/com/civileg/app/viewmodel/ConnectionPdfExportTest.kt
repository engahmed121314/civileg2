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
        assertTrue(error!!.startsWith("Bolt PDF export failed"))
    }

    @Test fun thrownErrorIsReportedWithItsReason() {
        val (file, error) = outcome { throw IllegalStateException("font missing") }
        assertNull(file)
        assertEquals("Bolt PDF export failed: font missing", error)
    }

    @Test fun thrownErrorWithoutMessageNamesItsType() {
        val (_, error) = outcome { throw IllegalStateException() }
        assertEquals("Bolt PDF export failed: IllegalStateException", error)
    }

    @Test fun producedFileIsPassedOnAndNoErrorIsRaised() {
        val f = File("x.pdf")
        val (file, error) = outcome { f }
        assertEquals(f, file)
        assertNull(error)
    }
}
