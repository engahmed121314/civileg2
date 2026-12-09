package com.civileg.app.utils.exporters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The report prints a numbered drawing section whether or not it has a drawing. A page that generates its own drawing
 * passes the sentence that section prints when the render fails, so the reader is told the drawing is missing rather
 * than left with an empty section that reads as one nobody needed.
 */
class PdfDrawingMissingNoteTest {
    @Test fun theCallersOwnSentenceIsPrinted() {
        val note = "The drawing sheet could not be rendered, so this report carries no drawing page. The design and its checks are unaffected."
        assertEquals(note, ProfessionalEnglishPdfReporter.drawingSectionNote(note))
    }

    @Test fun aPageWithNoSentenceKeepsTheReporterDefault() {
        val printed = ProfessionalEnglishPdfReporter.drawingSectionNote(null)
        assertTrue(printed.contains("No drawing image was supplied"))
    }
}
