package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

class RaftSheetTest {
    private val cols = listOf(
        Triple(1000.0, 1500.0, Pair(400.0, 400.0)),
        Triple(5000.0, 1500.0, Pair(400.0, 400.0))
    )

    /** X1 spans the whole 3000 mm width; Y1 and Y2 split the 6000 mm length. 21 bars across a 3000 mm band at 150 mm. */
    private fun bands() = listOf(
        ElementDxfDrawings.RaftBand("X1", true, 0.0, 3000.0,
            ElementDxfDrawings.SheetBar(16.0, 21, 150.0), ElementDxfDrawings.SheetBar(12.0, 16, 200.0)),
        ElementDxfDrawings.RaftBand("Y1", false, 0.0, 3000.0,
            ElementDxfDrawings.SheetBar(16.0, 21, 150.0), ElementDxfDrawings.SheetBar(12.0, 16, 200.0)),
        ElementDxfDrawings.RaftBand("Y2", false, 3000.0, 3000.0,
            ElementDxfDrawings.SheetBar(16.0, 21, 150.0), ElementDxfDrawings.SheetBar(12.0, 16, 200.0))
    )

    private fun sheet() = DxfExporter().renderToString(
        ElementDxfDrawings.raftSheet("RAFT", 6000.0, 3000.0, 600.0, 50.0, cols, bands(), listOf("note one"))
    )

    @Test fun planCarriesColumnsSpacingCalloutsAndChainDimensions() {
        val t = dxfTexts(sheet())
        assertTrue("the column marks C1 and C2 must be printed as their own text", t.printed("C1") && t.printed("C2"))
        // The diameter sign is written as %%c in DXF text.
        assertTrue("the X1 bottom callout must be printed whole", t.printed("X1 BOTTOM %%c16 @ 150"))
        assertTrue("the Y2 bottom callout must be printed whole", t.printed("Y2 BOTTOM %%c16 @ 150"))
        // Column position chains: x 0-1000-5000-6000, y 0-1500-3000. Each number is a dimension text, and the two
        // numbers of one chain sit on one dimension line. Read as entities, not as substrings: every entity in the
        // file carries coordinates, so "1000" in the file says nothing about the chain having been drawn.
        val dims = t.filter { it.layer == "DIMENSIONS" }
        assertTrue(
            "the x chain must print 1000 and 4000 on one dimension line. Dimension texts: ${dims.map { it.value }}",
            dims.sameRow("1000", "4000")
        )
        assertTrue("the y chain must print 1500 as a dimension text", dims.printed("1500"))
        assertTrue("the sheet must carry the note", t.printed("note one"))
    }

    @Test fun bothDirectionSectionsAndTheDetailingPanelAreDrawn() {
        val t = dxfTexts(sheet())
        assertTrue("the X1 section heading must be printed", t.printed("SECTION X1 (ALONG X)"))
        assertTrue("the Y1 section heading must be printed", t.printed("SECTION Y1 (ALONG Y)"))
        assertTrue("the detailing panel heading must be printed", t.printed("REINFORCEMENT DETAILING"))
        // Six marks: X1 bottom/top, Y1 bottom/top, Y2 bottom/top, scheduled cover to cover. The cut length is the
        // plan dimension less two covers: 6000 - 2 x 50 = 5900 along x, 3000 - 2 x 50 = 2900 along y. Each one must
        // be on the schedule row of the bar it belongs to, beside that bar's diameter, not merely in the file.
        assertTrue(
            "no 5900 cut length is scheduled on a row with a %%c16 bar. Schedule texts: ${t.map { it.value }}",
            t.sameRow("5900", "%%c16")
        )
        assertTrue("no 2900 cut length is scheduled on a row with a %%c16 bar", t.sameRow("2900", "%%c16"))
    }
}
