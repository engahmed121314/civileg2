package com.civileg.app.domain.calculations.detailing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

/**
 * The app-wide tie-count rule: ceil(length / spacing) + 1.
 *
 * A count that is not the ceiling leaves gaps wider than the spacing the design used, and the schedule is read as that
 * spacing. floor(length / spacing) + 1 does: 3100 mm at 200 mm gives 16 ties, 15 gaps of 206.7 mm.
 */
class TieCountTest {

    @Test fun noGapIsWiderThanTheDesignedSpacing() {
        for (length in listOf(2900.0, 3000.0, 3100.0, 3450.0, 6000.0)) {
            for (spacing in listOf(75.0, 100.0, 150.0, 200.0, 300.0)) {
                val n = TieCount.forLength(length, spacing)
                val gap = length / (n - 1)
                assertTrue("$length mm at $spacing mm gives a $gap mm gap", gap <= spacing + 1e-9)
                assertEquals("$length mm at $spacing mm", ceil(length / spacing).toInt() + 1, n)
            }
        }
    }

    @Test fun anExactMultipleTakesOneMoreThanItsGaps() {
        // 3000 mm at 200 mm is 15 gaps: 16 ties.
        assertEquals(16, TieCount.forLength(3000.0, 200.0))
        // 3100 mm at 200 mm is 15.5 gaps: 17 ties. The floor count gave 16, spaced at 206.7 mm.
        assertEquals(17, TieCount.forLength(3100.0, 200.0))
        // 3050 mm at 150 mm is 20.33 gaps: 22 ties.
        assertEquals(22, TieCount.forLength(3050.0, 150.0))
    }
}
