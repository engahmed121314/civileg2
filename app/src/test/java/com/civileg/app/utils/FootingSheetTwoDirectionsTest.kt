package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The exported footing sheet carries two marks, and they are not the same steel any more: mark 1 runs along the width
 * (the short direction, spaced across the length), mark 2 along the length (the long direction, spaced across the
 * width). With one selection the sheet printed the governing bars on both marks and said so in a review note.
 *
 * The mark frame is the reverse of the screen drawing's axes, so these assertions name the marks rather than an axis:
 * a fabricator reads the marks, not the engine's field names.
 */
class FootingSheetTwoDirectionsTest {
    private fun dxf(secondDia: Double, secondSpacing: Double, code: String = "SBC") = DxfExporter().renderToString(
        ElementDxfDrawings.footingSheet(
            title = "FOOTING Isolated", widthMm = 2000.0, lengthMm = 2600.0, thicknessMm = 500.0, coverMm = 75.0,
            barDiaMm = 16.0, barSpacingMm = 150.0,
            columnWidthMm = 300.0, columnDepthMm = 500.0,
            fyMpa = 360.0, fcuMpa = 25.0, code = code, soilPressureKpa = 135.0, codeLabel = code,
            barDiaMmMark2 = secondDia, barSpacingMmMark2 = secondSpacing
        )
    )

    @Test fun eachMarkPrintsItsOwnBarAndSpacing() {
        val d = dxf(12.0, 200.0)
        assertTrue(
            "mark 1 must print its own 16 mm bar at 150 mm",
            Regex("1: \\d+ \u00D816@150").containsMatchIn(d)
        )
        assertTrue(
            "mark 2 must print its own 12 mm bar at 200 mm",
            Regex("2: \\d+ \u00D812@200").containsMatchIn(d)
        )
    }

    @Test fun oneSelectionStillPrintsBothMarksTheSame() {
        val d = dxf(0.0, 0.0)
        assertTrue(Regex("1: \\d+ \u00D816@150").containsMatchIn(d))
        assertTrue(Regex("2: \\d+ \u00D816@150").containsMatchIn(d))
    }

    @Test fun theMinimumSteelNoteReportsTheTighterDirectionAndNamesIt() {
        // Mark 1 is 16 at 150 (1340 mm2/m) and mark 2 is 12 at 200 (565 mm2/m), so the note must report mark 2. The
        // minimum-steel note is the ECP one, so this case is designed under ECP.
        val d = dxf(12.0, 200.0, code = "ECP")
        assertTrue("the note must name the direction it reports", d.contains("mark 2, along the length"))
    }
}
