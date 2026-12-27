// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.*
import org.junit.Test

/**
 * The two passes, on the two cases that decide the row.
 *
 * Table 4-13 gives the cover by exposure class and fcu; the clause floor makes it not less than the bar diameter. So the
 * cover depends on a bar the design has not chosen yet, and the engine used to place every column at 40 mm instead.
 *
 * The table values used here are the GENERAL group's: 20/25/30/40 for fcu above 25 and 25/30/35/45 at or below it.
 */
class ColumnCoverPassTest {

    /** The resolver: the table value, floored at the bar diameter. */
    private fun resolver(tableMm: Double) = { bar: Double -> maxOf(tableMm, bar) }

    /** A stand-in design: it picks a bar from the cover it is given, the way a real one trades cover for bar size. */
    private fun designPicking(barAtCover: (Double) -> Double) = { cover: Double -> barAtCover(cover) }

    @Test
    fun `a class 4 low strength column lands at 45 on the second pass`() {
        // fcu at or below 25, class 4: the table gives 45. The first pass assumes the large-bar row, so it starts at
        // max(45, 50) = 50; the design then picks Dia 20, and 45 governs.
        val outcome = ColumnCoverPass.run(
            conservativeCoverMm = 50.0,
            design = designPicking { 20.0 },
            barDiameterOf = { it },
            resolveCover = resolver(45.0)
        )
        assertEquals(2, outcome.pass)
        assertEquals(50.0, outcome.assumedCoverMm, 1e-9)
        assertEquals("the design ends at the table value, not at the assumption", 45.0, outcome.coverMm, 1e-9)
        assertEquals(20.0, outcome.barDiameterMm, 1e-9)
        assertTrue("and the answer is confirmed, not oscillating", outcome.confirmed)
    }

    @Test
    fun `a class 1 column whose bar falls under the table value lands on the small bar row`() {
        // Class 1 above 25 gives 20. The first pass assumes a 50 mm bar, so it starts at 50; the design picks Dia 16, and
        // 20 governs. This is the mirror: the first pass over-covered, and the second pass brings it back.
        val outcome = ColumnCoverPass.run(
            conservativeCoverMm = 50.0,
            design = designPicking { 16.0 },
            barDiameterOf = { it },
            resolveCover = resolver(20.0)
        )
        assertEquals(2, outcome.pass)
        assertEquals(50.0, outcome.assumedCoverMm, 1e-9)
        assertEquals(20.0, outcome.coverMm, 1e-9)
        assertEquals(16.0, outcome.barDiameterMm, 1e-9)
        assertTrue(outcome.confirmed)
    }

    @Test
    fun `an assumption that holds costs one pass and says so`() {
        // Class 2 above 25 gives 25, and the design picks a bar no larger than that: the first pass is already right.
        val outcome = ColumnCoverPass.run(
            conservativeCoverMm = 25.0,
            design = designPicking { 16.0 },
            barDiameterOf = { it },
            resolveCover = resolver(25.0)
        )
        assertEquals(1, outcome.pass)
        assertEquals(25.0, outcome.coverMm, 1e-9)
        assertNull("nothing was re-run, so there is no third answer", outcome.thirdAnswerMm)
    }

    @Test
    fun `a third answer is reported rather than looped on`() {
        // A resolver that flips with the bar: pass 1 at 40 picks a bar asking 50, pass 2 at 50 picks a bar asking 40.
        val outcome = ColumnCoverPass.run(
            conservativeCoverMm = 40.0,
            design = designPicking { cover -> if (cover >= 45.0) 16.0 else 20.0 },
            barDiameterOf = { it },
            resolveCover = { bar -> if (bar <= 16.0) 40.0 else 50.0 }
        )
        assertEquals("it stops at two passes", 2, outcome.pass)
        assertEquals(50.0, outcome.coverMm, 1e-9)
        assertEquals("the oscillation is returned as a finding", 40.0, outcome.thirdAnswerMm!!, 1e-9)
        assertFalse(outcome.confirmed)
    }
}
