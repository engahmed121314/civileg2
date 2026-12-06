package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StripSheetTest {
    @Test fun planSectionsAndDetailingCarryMarksCalloutsAndDims() {
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.stripSheet(
                "STRIP", 6000.0, 1000.0, 700.0, 50.0,
                listOf(Triple(1000.0, 400.0, 400.0), Triple(5000.0, 400.0, 400.0)),
                300.0,
                ElementDxfDrawings.SheetBar(16.0, 6, 180.0),
                ElementDxfDrawings.SheetBar(12.0, 5, 200.0),
                ElementDxfDrawings.SheetBar(12.0, 31, 193.0),
                listOf("note one")
            )
        )
        val t = dxfTexts(d)
        assertTrue("the column marks C1 and C2 must be printed as their own text", t.printed("C1") && t.printed("C2"))
        assertTrue("the strip section heading must be printed", t.printed("SECTION ALONG THE STRIP"))
        assertTrue("the transverse section heading must be printed", t.printed("SECTION A-A"))
        assertTrue("the detailing panel heading must be printed", t.printed("REINFORCEMENT DETAILING"))
        // The diameter sign leaves addText as the AutoCAD %%c code.
        assertTrue("the bottom bar callout must be printed whole", t.printed("BOTTOM BARS %%c16 @ 180"))
        assertTrue("the transverse bar callout must be printed whole", t.printed("TRANSVERSE BARS %%c12 @ 193"))
        assertTrue("the wall callout must be printed whole", t.printed("WALL 300 MM"))
        // Column chain dimensions above the plan: 0 -> 1000 -> 5000 -> 6000, so 1000 and 4000 on one dimension line.
        // Read as dimension texts, not as substrings: every entity in the file carries coordinates, so "1000" in the
        // file says nothing about the chain having been drawn.
        val dims = t.filter { it.layer == "DIMENSIONS" }
        assertTrue(
            "the column chain must print 1000 and 4000 on one dimension line. Dimension texts: ${dims.map { it.value }}",
            dims.sameRow("1000", "4000")
        )
        assertTrue("the sheet must carry the note", t.printed("note one"))
    }

    @Test fun aWallOnlyStripDrawsTheWallInSectionAAAndSkipsTheChainDims() {
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.stripSheet(
                "STRIP", 5000.0, 1500.0, 500.0, 50.0,
                emptyList(), 300.0,
                ElementDxfDrawings.SheetBar(12.0, 8, 207.0),
                ElementDxfDrawings.SheetBar(12.0, 8, 207.0),
                ElementDxfDrawings.SheetBar(12.0, 25, 204.0),
                listOf("note one")
            )
        )
        val t = dxfTexts(d)
        assertTrue("the transverse section heading must be printed", t.printed("SECTION A-A"))
        assertTrue("the wall callout must be printed whole", t.printed("WALL 300 MM"))
        assertTrue("the detailing panel heading must be printed", t.printed("REINFORCEMENT DETAILING"))
        // The test's name says the chain dimensions are skipped, and nothing checked it. With no columns there is no
        // segment of the 1000 mm chain to dimension, so 1000 may not appear as a dimension text anywhere on the sheet.
        assertFalse(
            "a wall-only strip has no column chain, so 1000 may not be a dimension text. " +
                "Dimension texts: ${t.filter { it.layer == "DIMENSIONS" }.map { it.value }}",
            t.filter { it.layer == "DIMENSIONS" }.printed("1000")
        )
    }
}
