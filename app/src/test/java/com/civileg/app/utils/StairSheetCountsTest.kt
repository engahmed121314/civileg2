package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.StairQuantityReviewer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One count rule on the stair page. Hand calculation (width 1200, run 3900, rise 2100, cover 25, main D10 @ 111, distribution D8 @ 250):
 * main across = 1200 - 2*25 - 10 = 1140; ceil(1140/111) = ceil(10.27) = 11 spaces, 12 bars.
 * slope = sqrt(3900^2 + 2100^2) = 4429.4; distribution across = 4429.4 - 50 - 8 = 4371.4; ceil(4371.4/250) = ceil(17.49) = 18 spaces, 19 bars.
 * The sheet bar table must print 12 and 19, as the card and the quantity table do.
 */
class StairSheetCountsTest {
    private fun text(d: DxfDrawable): String {
        val dxf = DxfExporter().renderToString(d)
        return dxf.substring(dxf.indexOf("2\nENTITIES"))
    }

    @Test fun reviewCountsAreTwelveAndNineteen() {
        val r = StairQuantityReviewer.review(1200.0, 3900.0, 2100.0, 25.0, 10, 111.0, 8, 250.0)
        assertEquals(12, r.main.count)
        assertEquals(19, r.distribution.count)
    }

    @Test fun sheetTableUsesTheReviewCounts() {
        val sheet = ElementDxfDrawings.stairSection(
            "STAIR", 3900.0, 150.0, 14, 180.0, 25.0, 10.0, 111.0, treadCount = 13,
            distBarDiaMm = 8.0, distBarSpacingMm = 250.0, stairWidthMm = 1200.0,
            mainBarCount = 12, distBarCount = 19
        )
        val s = text(sheet)
        // table cells are TEXT entities: group code 1 lines
        val cells = Regex("\n1\n([^\n]*)\n").findAll(s).map { it.groupValues[1] }.toList()
        assertTrue(cells.contains("12"))
        assertTrue(cells.contains("19"))
        assertTrue(!cells.contains("11"))
        assertTrue(!cells.contains("18"))
    }
}
