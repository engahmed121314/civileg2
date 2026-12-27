// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 6-4-7 (أ) caps the longitudinal steel by position (4 per cent of Ag at an interior column, 5 at an edge, 6 at a
 * corner) and Eq 4-12-a carries that steel into the axial capacity. The capacity counted 4 per cent for every column, so
 * a corner column designed at 5.6 per cent had its capacity formed on 4 per cent of steel. That error runs the safe way,
 * it understates the capacity, but it is still a limit taken from a position nobody entered.
 *
 * One test per position, not one parametrised case: the point is that the position changes the number.
 * Section 400 x 400 mm, fcu 30, fy 420, 9000 mm2 provided (5.625 per cent of Ag):
 *   interior: capped at 4 per cent = 6400 mm2 -> 3413.76 kN
 *   edge:     capped at 5 per cent = 8000 mm2 -> 3847.2 kN
 *   corner:   9000 mm2 is below the 6 per cent ceiling, so nothing is capped -> 4118.1 kN
 */
class EcpAxialCapacityPositionTest {

    private fun capacity(position: ColumnPosition) = ECPColumn(40.0).calculateAxialCapacity(
        30.0, 420.0, 400.0, 400.0, 9000.0, LoadCombination.DEAD_LIVE, position
    )

    @Test
    fun `an interior column counts 4 per cent of its steel`() {
        assertEquals(3413.76, capacity(ColumnPosition.INTERIOR), 1e-6)
    }

    @Test
    fun `an edge column counts 5 per cent of its steel`() {
        assertEquals(3847.2, capacity(ColumnPosition.EDGE), 1e-6)
    }

    @Test
    fun `a corner column counts all of its steel, because 5-625 per cent is under its 6 per cent ceiling`() {
        assertEquals(4118.1, capacity(ColumnPosition.CORNER), 1e-6)
    }

    @Test
    fun `the three positions give three different capacities, so the argument changes the answer`() {
        val interior = capacity(ColumnPosition.INTERIOR)
        val edge = capacity(ColumnPosition.EDGE)
        val corner = capacity(ColumnPosition.CORNER)
        assertTrue("interior $interior must be below edge $edge", interior < edge)
        assertTrue("edge $edge must be below corner $corner", edge < corner)
    }

    @Test
    fun `the ceiling the capacity uses is the position's own`() {
        assertEquals(0.04, EcpColumnRules.maxSteelRatio(EcpColumnRules.steelPosition(ColumnPosition.INTERIOR)), 1e-12)
        assertEquals(0.05, EcpColumnRules.maxSteelRatio(EcpColumnRules.steelPosition(ColumnPosition.EDGE)), 1e-12)
        assertEquals(0.06, EcpColumnRules.maxSteelRatio(EcpColumnRules.steelPosition(ColumnPosition.CORNER)), 1e-12)
    }
}
