package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 6-47, Table 6-12-c. Square 300 x 300, fcu 25, fy 420, 2000 mm2 provided as 8 D20,
 * so d' = cover 40 + tie 10 + 10 = 60 mm.
 * Uniaxial capacity at Pu = 390.84 kN is 97.34 kN.m on the 20-point diagram the check builds (the hand point of
 * ECPColumnEq412DomainTest, 108.11 kN.m at d' = 50, moves with the centroid: a shorter lever arm is less capacity).
 * Po = 0.35 x 25 x 88 000 + 0.67 x 420 x 2000 = 1332.8 kN, Pu/Po = 0.293 -> alpha = 1.20.
 * Mx = My = 97.34 x 0.5^(1/1.2) = 54.63 kN.m gives (0.5612)^1.2 x 2 = 1.00, so 54.6 is the biaxial limit of this section.
 * Before the centroid came from the geometry, the same section carried 60.67 kN.m biaxially: the diagram was built at
 * the literal d' = 50 and reported a capacity the section does not have.
 */
class ECPAdvancedColumnBiaxialTest {
    private val col = ECPAdvancedColumn()
    private val type = ColumnType.Rectangular(300.0, 300.0)

    /**
     * The old assertion was assertEquals(1.0, factor, 0.02), a band wider than the margin it was testing: the engine
     * returns 1.00037 at this input and its own verdict on that number is unsafe, so a two per cent band let an engine
     * two per cent into the unsafe side pass while the test claimed to be pinning the limit.
     *
     * What is pinned now is the number and the relationship, not a claimed margin: the factor at the hand-calculated
     * limit, and the verdict equal to the engine's own comparison. A hand calculation and a numerical diagram differ by
     * more than 0.037 per cent, so calling this side "the truth" would be asserting the hand calc is wrong by a hair.
     */
    @Test fun `the interaction factor is the hand-calculated limit and the verdict follows it`() {
        val r = col.checkBiaxialAtActualSteel(type, 390.84, 54.6, 54.6, 25.0, 420.0, 2000.0, 20.0)
        assertEquals("the factor at the hand-calculated biaxial limit", 1.000371, r.interactionFactor, 1e-4)
        assertEquals(
            "the verdict follows the engine's own number, not a band around it",
            r.interactionFactor <= 1.0, r.isSafe
        )
    }

    @Test fun `the boundary is where the code says it is`() {
        val inside = col.checkBiaxialAtActualSteel(type, 390.84, 54.5, 54.5, 25.0, 420.0, 2000.0, 20.0)
        val outside = col.checkBiaxialAtActualSteel(type, 390.84, 54.6, 54.6, 25.0, 420.0, 2000.0, 20.0)
        assertEquals("54.5 kN.m a side is inside", 0.998426, inside.interactionFactor, 1e-4)
        assertTrue("and reads safe", inside.isSafe)
        assertEquals("54.6 kN.m a side is outside", 1.000371, outside.interactionFactor, 1e-4)
        assertFalse("and reads unsafe", outside.isSafe)
        assertTrue(
            "a tenth of a kN.m crosses the boundary, and the two verdicts differ",
            outside.interactionFactor > inside.interactionFactor
        )
    }

    @Test fun `less moment passes and more moment fails`() {
        assertTrue(col.checkBiaxialAtActualSteel(type, 390.84, 50.0, 50.0, 25.0, 420.0, 2000.0, 20.0).isSafe)
        assertFalse(col.checkBiaxialAtActualSteel(type, 390.84, 60.0, 60.0, 25.0, 420.0, 2000.0, 20.0).isSafe)
    }

    @Test fun `more steel raises the capacity`() {
        val a = col.checkBiaxialAtActualSteel(type, 390.84, 60.0, 60.0, 25.0, 420.0, 2000.0, 20.0).interactionFactor
        val b = col.checkBiaxialAtActualSteel(type, 390.84, 60.0, 60.0, 25.0, 420.0, 3000.0, 20.0).interactionFactor
        assertTrue(b < a)
    }
}
