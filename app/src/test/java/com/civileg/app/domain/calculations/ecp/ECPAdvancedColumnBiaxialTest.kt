package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 6-47, Table 6-12-c (printed p.6-54). Square 300 x 300, fcu 25, fy 420, 2000 mm2 provided as 8 D20,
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

    @Test fun `interaction factor is one at the hand-calculated biaxial limit`() {
        val r = col.checkBiaxialAtActualSteel(type, 390.84, 54.6, 54.6, 25.0, 420.0, 2000.0, 20.0)
        assertEquals(1.0, r.interactionFactor, 0.02)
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
