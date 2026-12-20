package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The notes band is the exported sheet's, on every page that draws one. The on-screen preview passes
 * includeNotes = false so the canvas holds the drawing alone; the export keeps every note.
 *
 * One case per sheet builder that carries the flag. A builder that ignored it, or a screen that passed the flag
 * the wrong way round, fails here - a sheet that lost its remarks in the export is worse than a crowded canvas.
 */
class SheetNotesPreviewTest {

    @Test
    fun slabSheetKeepsItsNotesOnTheExportOnly() {
        fun draw(includeNotes: Boolean): String = DxfExporter().renderToString(
            ElementDxfDrawings.slabSheet(
                title = "SLAB SOLID",
                lxMm = 4000.0,
                lyMm = 5000.0,
                thicknessMm = 200.0,
                coverMm = 25.0,
                mainDiaMm = 12.0,
                mainSpacingMm = 200.0,
                secDiaMm = 12.0,
                secSpacingMm = 200.0,
                code = DesignCode.ECP,
                reviewNotes = listOf("ZQXNOTE1"),
                includeNotes = includeNotes
            )
        )
        assertTrue("the exported slab sheet lost its note", draw(true).contains("ZQXNOTE1"))
        assertFalse("a note reached the on-screen slab canvas", draw(false).contains("ZQXNOTE1"))
    }

    @Test
    fun footingSheetKeepsItsNotesOnTheExportOnly() {
        fun draw(includeNotes: Boolean): String = DxfExporter().renderToString(
            ElementDxfDrawings.footingSheet(
                title = "FOOTING ISOLATED",
                widthMm = 2000.0,
                lengthMm = 2000.0,
                thicknessMm = 500.0,
                coverMm = 50.0,
                barDiaMm = 16.0,
                barSpacingMm = 150.0,
                columnWidthMm = 400.0,
                columnDepthMm = 400.0,
                reviewNotes = listOf("ZQXNOTE1"),
                includeNotes = includeNotes
            )
        )
        assertTrue("the exported footing sheet lost its note", draw(true).contains("ZQXNOTE1"))
        assertFalse("a note reached the on-screen footing canvas", draw(false).contains("ZQXNOTE1"))
    }

    @Test
    fun columnSheetKeepsItsNotesOnTheExportOnly() {
        // The column gate is compound - part == 0 AND includeNotes - so both halves are exercised: the sheet part with
        // and without notes, and a non-sheet part that carries no band either way.
        fun draw(includeNotes: Boolean, part: Int = 0): String = DxfExporter().renderToString(
            ElementDxfDrawings.columnSheet(
                title = "COLUMN RECTANGULAR",
                widthMm = 400.0,
                depthMm = 600.0,
                heightMm = 3000.0,
                coverMm = 40.0,
                barDiaMm = 16.0,
                barCount = 8,
                tieDiaMm = 8.0,
                tieSpacingMm = 200.0,
                // The fixture's grade, as every columnSheet fixture in this package carries it: ColumnSheetPaperTest:50
                // and :226 both pass 420.0 for the same COLUMN RECTANGULAR sheet, and the production caller passes the
                // designed grade, snap.fy. Not a number chosen to make the call compile.
                fyMpa = 420.0,
                reviewNotes = listOf("ZQXNOTE1"),
                part = part,
                includeNotes = includeNotes
            )
        )
        assertTrue("the exported column sheet lost its note", draw(true).contains("ZQXNOTE1"))
        assertFalse("a note reached the on-screen column canvas", draw(false).contains("ZQXNOTE1"))
        assertFalse("a non-sheet part printed the notes band", draw(true, part = 1).contains("ZQXNOTE1"))
    }

    @Test
    fun stairSectionKeepsItsNotesOnTheExportOnly() {
        fun draw(includeNotes: Boolean): String = DxfExporter().renderToString(
            ElementDxfDrawings.stairSection(
                title = "STAIR",
                runMm = 3000.0,
                riseMm = 1750.0,
                steps = 10,
                waistThicknessMm = 150.0,
                coverMm = 25.0,
                barDiaMm = 12.0,
                barSpacingMm = 150.0,
                reviewNotes = listOf("ZQXNOTE1"),
                includeNotes = includeNotes
            )
        )
        assertTrue("the exported stair sheet lost its note", draw(true).contains("ZQXNOTE1"))
        assertFalse("a note reached the on-screen stair canvas", draw(false).contains("ZQXNOTE1"))
    }
}
