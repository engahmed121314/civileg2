package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/** The strap footing sheet carries both pads, the strap, the calc's cover and a PRELIMINARY schedule, with no placeholder text. */
class StrapFootingSheetTest {
    @Test
    fun strapFootingSheet_drawsPadsStrapAndSchedule() {
        val d = ElementDxfDrawings.strapFootingSheet(
            "STRAP FOOTING", 5000.0, 300.0, 600.0, 300.0, 300.0,
            ElementDxfDrawings.StrapPad(1500.0, 1200.0, 500.0, 8, 16.0, 160.0),
            ElementDxfDrawings.StrapPad(1800.0, 1800.0, 550.0, 10, 16.0, 180.0),
            400.0, 700.0, 60.0, 4, 20.0, 3, 20.0, 8.0, 150.0
        )
        val s = DxfExporter().renderToString(d)
        listOf("1500", "1800", "5000", "700", "TOTAL (PRELIMINARY)", "COVER 60 mm", "CODE COVER NOT VERIFIED", "PROPERTY LINE")
            .forEach { assertTrue(it, s.contains(it)) }
        assertTrue(!s.contains("NOT ASSESSED"))
    }

    @Test
    fun strapFootingSheet_namesTheTableWhenTheCoverCameFromOne() {
        // Where the cover came from a table, the sheet says which, and it no longer reads as an unverified number.
        val d = ElementDxfDrawings.strapFootingSheet(
            "STRAP FOOTING", 5000.0, 300.0, 600.0, 300.0, 300.0,
            ElementDxfDrawings.StrapPad(1500.0, 1200.0, 500.0, 8, 16.0, 160.0),
            ElementDxfDrawings.StrapPad(1800.0, 1800.0, 550.0, 10, 16.0, 180.0),
            400.0, 700.0, 75.0, 4, 20.0, 3, 20.0, 8.0, 150.0,
            coverBasis = "SBC 304-CR-18 Table 20.6.1.3.1: cast against ground, corrosive class"
        )
        val s = DxfExporter().renderToString(d)
        assertTrue(s.contains("COVER 75 mm"))
        assertTrue(s.contains("SBC 304-CR-18 Table 20.6.1.3.1"))
        assertTrue("a cover with a table behind it must not read as unverified", !s.contains("CODE COVER NOT VERIFIED"))
    }
}
