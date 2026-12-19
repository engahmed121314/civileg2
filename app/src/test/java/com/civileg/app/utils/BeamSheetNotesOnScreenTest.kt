package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam sheet's notes band is the exported sheet's. The on-screen preview passes includeNotes = false, so the
 * canvas holds the drawing alone and the paper-fit scale is not answering a page of text.
 *
 * Two things are asserted, and both are needed: the notes are gone from the preview, and the drawing is not. A flag
 * that leaked into the export would print a sheet without its remarks, which is worse than a crowded canvas.
 */
class BeamSheetNotesOnScreenTest {

    private fun sheet(includeNotes: Boolean): String = DxfExporter().renderToString(
        ElementDxfDrawings.beamSheet(
            title = "BEAM HINGED-HINGED",
            widthMm = 250.0,
            depthMm = 600.0,
            spanMm = 6000.0,
            coverMm = 50.0,
            bottomDiaMm = 16.0,
            bottomCount = 3,
            topDiaMm = 12.0,
            topCount = 2,
            stirrupDiaMm = 8.0,
            supportSpacingMm = 150.0,
            midSpacingMm = 200.0,
            reviewNotes = listOf("ZQXNOTE1", "ZQXNOTE2"),
            includeNotes = includeNotes
        )
    )

    @Test
    fun theExportKeepsEveryNote() {
        val d = sheet(includeNotes = true)
        assertTrue("the exported sheet lost its first note", d.contains("ZQXNOTE1"))
        assertTrue("the exported sheet lost its second note", d.contains("ZQXNOTE2"))
    }

    @Test
    fun theScreenPreviewCarriesNoNotes() {
        val d = sheet(includeNotes = false)
        assertFalse("a note reached the on-screen canvas", d.contains("ZQXNOTE1"))
        assertFalse("a note reached the on-screen canvas", d.contains("ZQXNOTE2"))
    }

    @Test
    fun droppingTheNotesKeepsTheDrawing() {
        val withNotes = sheet(includeNotes = true)
        val withoutNotes = sheet(includeNotes = false)
        // The elevation title and the span dimension are the drawing, not the notes band.
        assertTrue(withoutNotes.contains("ELEVATION"))
        assertTrue(withoutNotes.contains("6000"))
        // And the preview is smaller on the sheet: the band it used to occupy is gone.
        assertTrue(
            "the preview did not shed the notes band (with=$withNotes)",
            withoutNotes.length < withNotes.length
        )
    }
}
