package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

class StripSheetTest {
    @Test fun planAndSectionCarryColumnsBarTextsAndNotes() {
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.stripSheet(
                "STRIP", 6000.0, 1000.0, 700.0, 50.0,
                listOf(Triple(1000.0, 400.0, 400.0), Triple(5000.0, 400.0, 400.0)),
                300.0, "5 D16", "4 D12", "D12 @ 150 mm/m", listOf("note one")
            )
        )
        assertTrue(d.contains("C1") && d.contains("C2"))
        assertTrue(d.contains("SECTION ALONG THE STRIP"))
        assertTrue(d.contains("BOTTOM 5 D16") && d.contains("TOP 4 D12"))
        assertTrue(d.contains("TRANSVERSE (BOTTOM) D12 @ 150 mm/m"))
        assertTrue(d.contains("WALL 300 MM"))
        assertTrue(d.contains("note one"))
    }
}
