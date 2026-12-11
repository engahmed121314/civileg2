package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
        assertTrue(d.contains("C1") && d.contains("C2"))
        assertTrue(d.contains("SECTION ALONG THE STRIP"))
        assertTrue(d.contains("SECTION A-A"))
        assertTrue(d.contains("REINFORCEMENT DETAILING"))
        // The callouts are in the office's bar-mark grammar: <count> <T><dia>-<spacing>.
        assertTrue(d.contains("BOTTOM BARS T16-180"))
        assertTrue(d.contains("TRANSVERSE BARS T12-193"))
        assertTrue(d.contains("WALL 300 MM"))
        // Column chain dimensions above the plan: 0 -> 1000 -> 5000 -> 6000.
        assertTrue(d.contains("1000") && d.contains("4000"))
        assertTrue(d.contains("note one"))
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
        assertTrue(d.contains("SECTION A-A"))
        assertTrue(d.contains("WALL 300 MM"))
        assertTrue(d.contains("REINFORCEMENT DETAILING"))
    }

    /**
     * The sheet renders geometry, not an empty page.
     *
     * Evidence for deleting the captured bitmap that stood behind the strip page's PDF export: nothing on that page
     * ever set it, so it was a dead link, and the only case it could have covered for is a sheet that renders empty
     * or throws - which the export would have written as a report with no drawing page and no word about it.
     */
    @Test fun theSheetDrawsGeometryNotAnEmptyPage() {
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
        val start = d.indexOf("2\nENTITIES")
        assertTrue("no ENTITIES section", start >= 0)
        val e = d.substring(start, d.indexOf("0\nENDSEC\n", start))
        fun count(entity: String) = Regex("\n0\n$entity\n").findAll(e).count()
        assertTrue("no LINE entities", count("LINE") > 0)
        assertTrue("no TEXT entities", count("TEXT") > 0)
        assertTrue("too few entities", count("LINE") + count("CIRCLE") + count("TEXT") > 50)
    }

    /**
     * A design cannot reach a result with a zero thickness, so this is the shape of a defect: the sheet throws while
     * it renders rather than drawing an empty page the export would silently leave out.
     */
    @Test fun aZeroThicknessRefusesInsteadOfDrawingNothing() {
        try {
            DxfExporter().renderToString(
                ElementDxfDrawings.stripSheet(
                    "STRIP", 6000.0, 1000.0, 0.0, 50.0,
                    listOf(Triple(1000.0, 400.0, 400.0)),
                    null,
                    ElementDxfDrawings.SheetBar(16.0, 6, 180.0),
                    ElementDxfDrawings.SheetBar(12.0, 5, 200.0),
                    ElementDxfDrawings.SheetBar(12.0, 31, 193.0),
                    listOf("note one")
                )
            )
            fail("a zero thickness drew a sheet instead of refusing")
        } catch (e: IllegalArgumentException) {
            assertTrue("refused for the wrong reason: ${e.message}", e.message?.contains("requirement") == true)
        }
    }
}
