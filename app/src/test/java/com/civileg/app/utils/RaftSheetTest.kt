package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.RaftTakeoff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val d = sheet()
        assertTrue(d.contains("C1") && d.contains("C2"))
        // The office's bar-mark grammar: <T><dia>-<spacing>, T their letter for a deformed high-grade bar.
        assertTrue(d.contains("X1 BOTTOM T16-150"))
        assertTrue(d.contains("Y2 BOTTOM T16-150"))
        // Column position chains: x 0-1000-5000-6000, y 0-1500-3000.
        assertTrue(d.contains("1000") && d.contains("4000") && d.contains("1500"))
        assertTrue(d.contains("note one"))
    }

    /** One band with a single drawn bar, so a line count is a count of that bar's pieces and nothing else. */
    private fun oneBarSheet(cut: RaftTakeoff.Cut?) = DxfExporter().renderToString(
        ElementDxfDrawings.raftSheet(
            "RAFT", 6000.0, 3000.0, 600.0, 50.0, cols,
            listOf(
                ElementDxfDrawings.RaftBand("X1", true, 0.0, 3000.0,
                    ElementDxfDrawings.SheetBar(16.0, 1, 150.0), ElementDxfDrawings.SheetBar(12.0, 1, 200.0))
            ),
            cuts = if (cut == null) emptyMap() else mapOf("X1|B" to cut),
            notes = emptyList()
        )
    )

    @Test fun theBarBreaksWhereTheTakeoffCutsIt() {
        val lines = { d: String -> Regex("(?m)^LINE$").findAll(d).count() }
        val whole = oneBarSheet(null)
        // 5900 mm over a 2000 mm stock, from RaftTakeoff.cut: three pieces and two laps at 2000 and 4000 mm from the start.
        val spliced = oneBarSheet(RaftTakeoff.Cut(5900.0, 2000.0, 700.0, listOf(2000.0, 2000.0, 1900.0), listOf(2000.0, 4000.0)))
        // One bar was one line; it is now three pieces plus the two laps drawn beside them, and the bar is drawn twice - in
        // the plan and in the section along X - so the break appears in both: 4 extra lines each. A joint that draws nothing
        // is the sheet claiming a continuous bar over a schedule that prices three.
        assertEquals(8, lines(spliced) - lines(whole))
        assertTrue(spliced.contains("LAP 700"))
        assertFalse("a bar with no cut carries no lap mark", whole.contains("LAP "))
        // The detailing table prices the same cut: the piece count of the bar, the cut length of one piece, and the stock
        // line the split came from. A table still printing 5900 x 1 next to a plan drawing three pieces is the defect.
        // 5900 mm of bar plus two 700 mm laps: the length the schedule prices for that bar.
        assertTrue("the table prints the cut length of the bar, laps included", spliced.contains("7300"))
        assertTrue(spliced.contains("STOCK 2000 mm: 2000 + 2000 + 1900 mm, 2 LAP x 700.0 mm"))
        assertFalse(whole.contains("STOCK 2000 mm"))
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
}
