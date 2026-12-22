package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ColumnPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP steel-ratio ceiling follows the column's position.
 *
 * ECP 203-2025 6-4-7 (b), printed page 6-55: the maximum longitudinal steel is 4 per cent of the concrete section for a
 * middle column, 5 per cent for an edge column and 6 per cent for a corner column, with 8 per cent only at lap
 * splices. Sixteen bars of dia 25 on a 400 x 400 section are 7854 mm2, which is 4.91 per cent: over the middle-column
 * ceiling and under the edge and corner ones. ColumnBarFit used to hold one flat 4 per cent for every ECP column, so
 * an edge or corner column was reported as over a ceiling the reference does not set for it.
 */
class ColumnSteelCeilingByPositionTest {

    private fun input(position: ColumnPosition) = ColumnBarFit.Input(
        code = ColumnBarFit.Code.ECP, widthMm = 400.0, depthMm = 400.0, circular = false,
        coverMm = 40.0, tieDiaMm = 10.0, asRequiredMm2 = 7854.0, position = position
    )

    @Test fun sixteenBarsOf25OnA400SquareAre4Point91PerCent() {
        val f = ColumnBarFit.check(input(ColumnPosition.INTERIOR), 25, 16)
        assertEquals(4.91, f.ratioPercent, 0.01)
    }

    @Test fun theSameSteelIsOverTheMiddleColumnCeiling() {
        val f = ColumnBarFit.check(input(ColumnPosition.INTERIOR), 25, 16)
        assertFalse(f.fits)
        assertTrue(f.countError ?: "", (f.countError ?: "").contains("above the 4% maximum"))
    }

    @Test fun theSameSteelIsUnderTheEdgeAndCornerCeilings() {
        for (p in listOf(ColumnPosition.EDGE, ColumnPosition.CORNER)) {
            val f = ColumnBarFit.check(input(p), 25, 16)
            assertFalse("$p must not be over a ratio ceiling: ${f.countError}",
                (f.countError ?: "").contains("above the"))
        }
    }
}
