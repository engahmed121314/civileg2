package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ACI 318-14 22.6.2.1 forms the two-way shear depth as the average of the two orthogonal effective depths.
 * The two directions sit in two layers, at cover + db1/2 and cover + db1 + db2/2, so the average is
 * h - cover - (db1 + db2)/2.
 *
 * Hand: h 500, cover 20. Equal bars: 500 - 20 - (12 + 12)/2 = 468. A phi 14 direction over a phi 12
 * direction: 500 - 20 - (14 + 12)/2 = 467, one millimetre shallower than the equal-bar answer, and the
 * old fixed phi 12 gave 468 for both cases.
 */
class FlatSlabPunchingDepthTest {

    @Test
    fun equalBarsGiveTheFullBarDepth() {
        assertEquals(468.0, punchingDepth(500.0, 20.0, 12.0, 12.0), 1e-9)
    }

    @Test
    fun twoDifferentBarsGiveTheirOwnAverage() {
        assertEquals(467.0, punchingDepth(500.0, 20.0, 14.0, 12.0), 1e-9)
        assertEquals(466.0, punchingDepth(500.0, 20.0, 16.0, 12.0), 1e-9)
    }

    @Test
    fun theOrderOfTheTwoDirectionsDoesNotChangeTheDepth() {
        assertEquals(punchingDepth(500.0, 20.0, 14.0, 12.0), punchingDepth(500.0, 20.0, 12.0, 14.0), 1e-9)
    }
}
