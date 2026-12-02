package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

class RaftSheetTest {
    @Test fun planCarriesColumnsBandsAndBarTexts() {
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.raftSheet(
                "RAFT", 6000.0, 3000.0, 600.0, 50.0,
                listOf(Triple(1000.0, 1500.0, Pair(400.0, 400.0)), Triple(5000.0, 1500.0, Pair(400.0, 400.0))),
                listOf(ElementDxfDrawings.RaftBand("X1", true, 0.0, 3000.0, "D16 @ 150 mm/m", "D12 @ 200 mm/m")),
                listOf("note one")
            )
        )
        assertTrue(d.contains("C1") && d.contains("C2"))
        assertTrue(d.contains("X1  BOT D16 @ 150 mm/m"))
        assertTrue(d.contains("X1  TOP D12 @ 200 mm/m"))
        assertTrue(d.contains("note one"))
    }

    @Test fun sectionAboveThePlanShowsTheColumnsAndBothMats() {
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.raftSheet(
                "RAFT", 6000.0, 3000.0, 600.0, 50.0,
                listOf(Triple(1000.0, 1500.0, Pair(400.0, 400.0))),
                listOf(ElementDxfDrawings.RaftBand("X1", true, 0.0, 3000.0, "D16 @ 150 mm/m", "D12 @ 200 mm/m")),
                emptyList(),
                section = ElementDxfDrawings.RaftSection("X1", listOf(1000.0), listOf(400.0), "D16 @ 150 mm/m", "D12 @ 200 mm/m")
            )
        )
        assertTrue(d.contains("SECTION X1 (ALONG X)"))
        assertTrue(d.contains("BOTTOM D16 @ 150 mm/m"))
        assertTrue(d.contains("TOP D12 @ 200 mm/m"))
    }
}
