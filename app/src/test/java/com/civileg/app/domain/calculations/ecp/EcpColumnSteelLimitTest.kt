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
 * The second test is the wiring: both ECP column engines take the limit from the position they were given, and a
 * caller that gave none gets the strictest of the three rather than a claim of "interior". If either engine went back
 * to the middle-column figure, its corner assertion fails here.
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
     * The figures are what the two engines on this tree print for it, measured by running them, not a port:
     *
     *  - interior: 4097.1 mm2. The section cannot be designed within 4 per cent of Ag, so the axial branch carries
     *    the demand that governs rather than the cap - Eq 4-12-a's 4097 mm2 against the 3600 mm2 the 4.0% limit
     *    allows - and a warning names both figures and the clause. It is not a design for this load.
     *  - corner: 4500 mm2, which is 5 per cent of Ag. Steel the interior limit refuses, at a ratio the corner limit
     *    allows, with no steel-limit warning of its own.
     *
     * Each assertion can fail, which is the point of the test:
     *
     *  - if either engine went back to the middle-column figure, the corner would carry the same 4097 mm2 demand and
     *    "designs more steel than the interior limit refuses" fails;
     *  - if the corner limit collapsed to the interior's, the corner would report the 4.0% warning and "no steel-limit
     *    warning of its own" fails;
     *  - if the axial branch clamped the area back to the cap, the 4097 assertion fails.
     *
     * Both sections come back unsafe here for a reason that has nothing to do with the limit: no bar diameter from 12
     * to 25 mm fits the required steel on a 300 x 300 perimeter at 70 mm clear. That is the bar-fit check, and this
     * test asserts nothing about it either way, so a change to bar fitting cannot make this pass or fail.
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

        assertEquals(
            "the interior cannot be designed within its 4 per cent cap, so it carries the Eq 4-12-a demand above it",
            4097.09, interior.astRequired, 0.01
        )
        assertTrue(
            "and the warning names the clause, the demand and the cap it is over",
            interior.warnings.any { it.contains("Eq 4-12-a") && it.contains("4.0%") && it.contains("3600") }
        )
        assertEquals("so it is not a design for this load", false, interior.isSafe)

        assertTrue(
            "the corner designs more steel than the interior limit refuses",
            corner.astRequired > interior.astRequired
        )
        assertTrue("above 4 per cent of Ag", corner.astRequired > 0.04 * ag)
        assertTrue("and below its own 6 per cent cap", corner.astRequired < 0.06 * ag - 1e-6)
        assertTrue(
            "with no steel-limit warning of its own",
            corner.warnings.none { it.contains("steel limit") || it.contains("exceeds the") }
        )
    }
}
