package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
        val d = sheet()
        assertTrue(d.contains("C1") && d.contains("C2"))
        // The office's bar-mark grammar: <T><dia>-<spacing>, T their letter for a deformed high-grade bar.
        assertTrue(d.contains("X1 BOTTOM T16-150"))
        assertTrue(d.contains("Y2 BOTTOM T16-150"))
        // Column position chains: x 0-1000-5000-6000, y 0-1500-3000.
        assertTrue(d.contains("1000") && d.contains("4000") && d.contains("1500"))
        assertTrue(d.contains("note one"))
    }

    @Test fun bothDirectionSectionsAndTheDetailingPanelAreDrawn() {
        val d = sheet()
        assertTrue(d.contains("SECTION X1 (ALONG X)"))
        assertTrue(d.contains("SECTION Y1 (ALONG Y)"))
        assertTrue(d.contains("REINFORCEMENT DETAILING"))
        // Six marks: X1 bottom/top, Y1 bottom/top, Y2 bottom/top, scheduled cover to cover (5900 / 2900 cut lengths).
        assertTrue(d.contains("5900"))
        assertTrue(d.contains("2900"))
    }

    /**
     * The sheet renders geometry, not an empty page.
     *
     * This is the evidence for deleting the captured bitmap that used to stand behind the raft page's PDF export. The
     * capture was never set by anything - the raft screen has no capture area - so the field was a dead link, and the
     * only thing it could ever have covered for was a sheet that renders empty or throws. An empty sheet is what a
     * report with no drawing looks like, and nobody would see it: the export simply omits the page.
     */
    @Test fun theSheetDrawsGeometryNotAnEmptyPage() {
        val d = sheet()
        val start = d.indexOf("2\nENTITIES")
        assertTrue("no ENTITIES section", start >= 0)
        val e = d.substring(start, d.indexOf("0\nENDSEC\n", start))
        fun count(entity: String) = Regex("\n0\n$entity\n").findAll(e).count()
        assertTrue("no LINE entities", count("LINE") > 0)
        assertTrue("no TEXT entities", count("TEXT") > 0)
        // A plan, two sections and a detailing panel is hundreds of entities; 50 catches a sheet that renders almost
        // nothing without pinning a number that a drawing change would break.
        assertTrue("too few entities", count("LINE") + count("CIRCLE") + count("TEXT") > 50)
    }

    /**
     * A design cannot reach a result with a zero thickness, so this is the shape of a defect: the sheet throws while
     * it renders rather than drawing an empty page the export would silently leave out.
     */
    @Test fun aZeroThicknessRefusesInsteadOfDrawingNothing() {
        try {
            DxfExporter().renderToString(
                ElementDxfDrawings.raftSheet("RAFT", 6000.0, 3000.0, 0.0, 50.0, cols, bands(), listOf("note one"))
            )
            fail("a zero thickness drew a sheet instead of refusing")
        } catch (e: IllegalArgumentException) {
            assertTrue("refused for the wrong reason: ${e.message}", e.message?.contains("requirement") == true)
        }
    }
}
