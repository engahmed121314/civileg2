package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import org.junit.Assert.assertEquals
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
}
