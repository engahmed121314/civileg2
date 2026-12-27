// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One stirrup, one cut length: the quick rebar tool and the bar schedule must not disagree about the same bar.
 *
 * The tool used to build a stirrup as 2(w - 2c + 2d) + 2(h - 2c + 2d) + 20d, with no bend deduction at all, so on
 * a 250 x 500 beam at 40 cover with a 10 mm stirrup it read 1460 mm where the schedule cuts 1370: about 90 mm on
 * every stirrup, and the schedule is the one that gets cut. The tool now reads the schedule's own function,
 * [ElementDxfDrawings.Detailing.stirrupCut], and these cases hold the two together.
 *
 * The expected numbers are worked by hand from that function's rule, not read back out of it:
 *  - clear width 250 - 2 x 40 = 170, clear depth 500 - 2 x 40 = 420.
 *  - dia 10 is on the 4 db row (dia 10 to 16, SBC 304-CR-2018 Table 25.3.2), so the inside bend diameter is
 *    40 mm and the centreline radius rc = 40/2 + 10/2 = 25 mm.
 *  - perimeter on the bar's own lines: 2(170 - 10) + 2(420 - 10) = 320 + 820 = 1140 mm.
 *  - four 90 degree corners take out 4(2rc - (pi/2) rc) = 4(50 - 39.2699) = 42.92 mm.
 *  - two 135 degree hooks add 2((135/180) pi rc + max(6 db, 75)) = 2(58.9049 + 75) = 267.81 mm.
 *  - 1140 - 42.92 + 267.81 = 1364.89, rounded up to 10 mm: 1370.
 *  - dia 18 is on the 6 db row: bend 108, rc = 63, perimeter 2(152) + 2(402) = 1108, corners 108.16,
 *    hooks 2(148.4403 + 108) = 512.88, total 1512.72, rounded up: 1520.
 */
class RebarStirrupCutTest {

    /** The stirrup length the tool's own beam schedule carries, in mm. */
    private fun toolCut(widthMm: Double, depthMm: Double, diaMm: Int, coverMm: Double = 40.0): Double =
        RebarCalculator.generateBeamSchedule(
            beamWidth = widthMm, beamDepth = depthMm, beamLength = 6000.0, spanCount = 1,
            topBarsDia = 16, topBarsCount = 2, bottomBarsDia = 16, bottomBarsCount = 3,
            stirrupDia = diaMm, stirrupSpacing = 150.0, cover = coverMm
        ).items.first { it.shape.startsWith("Stirrup") }.barLength * 1000.0

    /** The same length from the function the BBS and the sheets cut from. */
    private fun sheetCut(widthMm: Double, depthMm: Double, diaMm: Int, coverMm: Double = 40.0): Double =
        ElementDxfDrawings.Detailing.stirrupCut(widthMm - 2 * coverMm, depthMm - 2 * coverMm, diaMm.toDouble())

    @Test
    fun the250x500Cover40Dia10StirrupIs1370InBoth() {
        assertEquals("the schedule's cut", 1370.0, sheetCut(250.0, 500.0, 10), 0.0)
        assertEquals("the tool's cut", 1370.0, toolCut(250.0, 500.0, 10), 0.0)
    }

    @Test
    fun theToolAndTheScheduleAgreeOnEveryBarSizeEitherSideOfThe16mmRow() {
        // 14 is the last size on the 4 db bend row and 18 the first on the 6 db row; the rest hold the
        // agreement across both rows rather than at the boundary alone.
        for (dia in listOf(8, 10, 12, 14, 16, 18, 20, 25)) {
            assertEquals("dia $dia mm: the tool and the schedule", sheetCut(250.0, 500.0, dia), toolCut(250.0, 500.0, dia), 0.0)
        }
    }

    @Test
    fun the18mmStirrupIsPinnedAt1520AndMovesWithTheRow() {
        assertEquals(1520.0, sheetCut(250.0, 500.0, 18), 0.0)
        assertEquals(1520.0, toolCut(250.0, 500.0, 18), 0.0)
        // The row above doubles the inside bend, so the step from 16 to 18 is not a bar-diameter step: it is
        // the bend row moving, and the hook extension following 6 db.
        assertEquals(1430.0, sheetCut(250.0, 500.0, 16), 0.0)
    }

    @Test
    fun theCoverIsStillTheUsersOnBoth() {
        // 50 cover instead of 40: both move together, so neither is reading a hardcoded cover.
        assertEquals(sheetCut(250.0, 500.0, 10, coverMm = 50.0), toolCut(250.0, 500.0, 10, coverMm = 50.0), 0.0)
    }
}
