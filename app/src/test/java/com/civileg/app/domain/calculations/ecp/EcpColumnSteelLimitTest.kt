package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-4-7 (ب): the maximum longitudinal steel is 4 per cent of the gross area for a
 * middle column, 5 per cent for an edge column and 6 per cent for a corner column, and not more than 8 per cent at a
 * lap splice. The four numbers are read off the page, not copied from another engine.
 *
 * The second test is the wiring, and it is the one that can fail: both ECP column engines take the limit from the
 * position they were given, and a caller that gave none gets the strictest of the three rather than a claim of
 * "interior". If either engine went back to the middle-column figure, its corner assertion fails here.
 */
class EcpColumnSteelLimitTest {

    @Test
    fun theFourLimitsAreTheOnesOnThePage() {
        assertEquals(0.04, EcpColumnRules.maxSteelRatio(ColumnPosition.INTERIOR), 1e-12)
        assertEquals(0.05, EcpColumnRules.maxSteelRatio(ColumnPosition.EDGE), 1e-12)
        assertEquals(0.06, EcpColumnRules.maxSteelRatio(ColumnPosition.CORNER), 1e-12)
        assertEquals(0.08, EcpColumnRules.maxSteelRatio(ColumnPosition.INTERIOR, atLap = true), 1e-12)
        assertEquals(0.08, EcpColumnRules.maxSteelRatio(ColumnPosition.CORNER, atLap = true), 1e-12)
    }

    @Test
    fun bothEnginesTakeTheLimitFromThePositionTheyWereGiven() {
        assertEquals(0.04, ECPColumn(ColumnPosition.INTERIOR).getMaxReinforcementRatio(), 1e-12)
        assertEquals(0.05, ECPColumn(ColumnPosition.EDGE).getMaxReinforcementRatio(), 1e-12)
        assertEquals(0.06, ECPColumn(ColumnPosition.CORNER).getMaxReinforcementRatio(), 1e-12)
        assertEquals(0.04, ECPColumn(null).getMaxReinforcementRatio(), 1e-12)

        assertEquals(0.04, ECPAdvancedColumn(ColumnPosition.INTERIOR).getMaxReinforcementRatio(), 1e-12)
        assertEquals(0.05, ECPAdvancedColumn(ColumnPosition.EDGE).getMaxReinforcementRatio(), 1e-12)
        assertEquals(0.06, ECPAdvancedColumn(ColumnPosition.CORNER).getMaxReinforcementRatio(), 1e-12)
        assertEquals(0.04, ECPAdvancedColumn(null).getMaxReinforcementRatio(), 1e-12)
    }

    /**
     * The load case that makes the limit visible: 300 x 300, fcu 30, fy 400, Pu 2000 kN, M 40 kN.m.
     *
     * At 4 per cent the section's interaction diagram tops out at 1872 kN of axial capacity (0.35 fcu (Ag - As) +
     * 0.67 fy As on 3600 mm2), so no trial in the loop reaches the applied 2000 kN and the design is reported at the
     * 4 per cent cap: 3600 mm2, not a design. At 6 per cent the same loop finds a passing trial at 4500 mm2, which is
     * a section that carries the load and is a steel the interior limit forbids.
     *
     * The assertions are the property, not the arithmetic: the interior design sits exactly at its cap, and the corner
     * design sits strictly below its own. If either engine went back to the middle-column figure the corner would cap
     * at 3600 as well and the second pair of assertions fails. Nothing here reads a bar area, so the bar choice cannot
     * make this pass or fail for its own reasons.
     */
    @Test
    fun theCornerSectionIsDesignedWithSteelTheInteriorLimitRefuses() {
        val fcu = 30.0
        val fy = 400.0
        val side = 300.0
        val ag = side * side

        val interior = ECPColumn(ColumnPosition.INTERIOR)
            .calculateReinforcement(fcu, fy, side, side, 2000.0, 40.0, 0.0, LoadCombination.DEAD_LIVE)
        val corner = ECPColumn(ColumnPosition.CORNER)
            .calculateReinforcement(fcu, fy, side, side, 2000.0, 40.0, 0.0, LoadCombination.DEAD_LIVE)

        assertEquals("the interior design stops at the 4 per cent cap", 0.04 * ag, interior.astRequired, 1e-6)
        assertEquals("and is not a design for this load", false, interior.isSafe)

        assertTrue("the corner design gets past 4 per cent of Ag", corner.astRequired > 0.04 * ag)
        assertTrue("and finds a section below its own 6 per cent cap", corner.astRequired < 0.06 * ag - 1e-6)
    }
}
