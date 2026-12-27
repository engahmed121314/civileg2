// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils.exporters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sentence a failed report leaves behind.
 *
 * The reporter swallows the throwable and returns null, so this string is the only thing that reaches the page. A
 * message-only reason is not enough: a bare NullPointerException out of a layout carries no message at all, and an
 * empty snackbar is the same silence the page had before.
 */
class PdfReportFailureTest {

    @Test
    fun theReasonNamesTheClassAndTheMessage() {
        assertEquals(
            "IllegalStateException: the table could not be laid out",
            PdfReportFailure.reason(IllegalStateException("the table could not be laid out"))
        )
    }

    @Test
    fun aThrowableWithNoMessageStillNamesWhatThrew() {
        assertEquals("NullPointerException", PdfReportFailure.reason(NullPointerException()))
        assertEquals("OutOfMemoryError", PdfReportFailure.reason(OutOfMemoryError()))
    }

    @Test
    fun aBlankMessageIsNotPrintedAsAColon() {
        val reason = PdfReportFailure.reason(IllegalArgumentException("   "))
        assertEquals("IllegalArgumentException", reason)
        assertTrue("a reason is never empty", reason.isNotBlank())
    }
}
