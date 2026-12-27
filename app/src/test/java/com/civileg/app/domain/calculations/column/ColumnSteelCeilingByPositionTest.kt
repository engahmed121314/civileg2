// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ColumnPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP steel-ratio ceiling follows the column's position.
 *
 * ECP 203-2025 6-4-7 (ب): the maximum longitudinal steel is 4 per cent of the concrete section for a
 * middle column, 5 per cent for an edge column and 6 per cent for a corner column, with 8 per cent only at lap
 * splices. ColumnBarFit used to hold one flat 4 per cent for every ECP column, so an edge or corner column was
 * reported as over a ceiling the reference does not set for it.
 *
 * The ceiling itself is pinned on ratioLimits, not through the fit: the fit's own minimum clear spacing (70 mm, see
 * ColumnBarFit.minClear) caps what a section can hold, and no section in the table reaches 5 per cent while holding
 * its steel. Pinning the band directly keeps the rule under test independently of that geometry.
 */
class ColumnSteelCeilingByPositionTest {

    private fun input(position: ColumnPosition?) = ColumnBarFit.Input(
        code = ColumnBarFit.Code.ECP, widthMm = 400.0, depthMm = 400.0, circular = false,
        coverMm = 40.0, tieDiaMm = 10.0, asRequiredMm2 = 7854.0, position = position
    )

    @Test fun theBandIsFourFiveSixByPosition() {
        assertEquals(4.0, ColumnBarFit.ratioLimits(ColumnBarFit.Code.ECP, ColumnPosition.INTERIOR).second, 1e-9)
        assertEquals(5.0, ColumnBarFit.ratioLimits(ColumnBarFit.Code.ECP, ColumnPosition.EDGE).second, 1e-9)
        assertEquals(6.0, ColumnBarFit.ratioLimits(ColumnBarFit.Code.ECP, ColumnPosition.CORNER).second, 1e-9)
    }

    @Test fun noPositionFallsBackToTheMiddleColumnCeiling() {
        assertEquals(4.0, ColumnBarFit.ratioLimits(ColumnBarFit.Code.ECP, null).second, 1e-9)
    }

    @Test fun sbcKeepsItsOneToEightPerCentBand() {
        val (lo, hi) = ColumnBarFit.ratioLimits(ColumnBarFit.Code.SBC_ACI, ColumnPosition.INTERIOR)
        assertEquals(1.0, lo, 1e-9)
        assertEquals(8.0, hi, 1e-9)
    }

    @Test fun sixteenBarsOf25OnA400SquareAre4Point91PerCent() {
        // 16 x 491 mm2 over 160,000 mm2. The ratio is the section's, whatever the fit says about placing them.
        val f = ColumnBarFit.check(input(ColumnPosition.INTERIOR), 25, 16)
        assertEquals(4.91, f.ratioPercent, 0.01)
    }

    @Test fun theSameSteelSitsOverTheMiddleCeilingAndUnderTheEdgeAndCornerOnes() {
        val ratio = ColumnBarFit.check(input(ColumnPosition.INTERIOR), 25, 16).ratioPercent
        assertTrue("$ratio must be over the 4 per cent middle-column ceiling",
            ratio > ColumnBarFit.ratioLimits(ColumnBarFit.Code.ECP, ColumnPosition.INTERIOR).second)
        for (p in listOf(ColumnPosition.EDGE, ColumnPosition.CORNER)) {
            val ceiling = ColumnBarFit.ratioLimits(ColumnBarFit.Code.ECP, p).second
            assertFalse("$p ceiling $ceiling must take the same steel", ratio > ceiling)
        }
    }
}
