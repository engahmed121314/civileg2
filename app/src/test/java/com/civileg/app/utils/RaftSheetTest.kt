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
}
