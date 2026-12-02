package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 6-47, Table 6-12-c (printed p.6-54). Square 300 x 300, fcu 25, fy 420, 2000 mm2 provided.
 * Uniaxial capacity at Pu = 390.84 kN is the hand point of ECPColumnEq412DomainTest: 108.11 kN.m (both axes, square).
 * Po = 0.8 x (11.1667 x 88 000 + 347.83 x 2000) = 1342.7 kN, Pu/Po = 0.291 -> alpha = 1.20.
 * Mx = My = 108.11 x 0.5^(1/1.2) = 60.67 kN.m gives (0.5612)^1.2 x 2 = 1.00.
 * Before: both capacities came from an assumed 1% steel, ignored Pu and the steel provided.
 */
class ECPAdvancedColumnBiaxialTest {
    private val col = ECPAdvancedColumn()
    private val type = ColumnType.Rectangular(300.0, 300.0)

    @Test fun `interaction factor is one at the hand-calculated biaxial limit`() {
        val r = col.checkBiaxialAtActualSteel(type, 390.84, 60.67, 60.67, 25.0, 420.0, 2000.0)
        assertEquals(1.0, r.interactionFactor, 0.02)
    }

    @Test fun `less moment passes and more moment fails`() {
        assertTrue(col.checkBiaxialAtActualSteel(type, 390.84, 55.0, 55.0, 25.0, 420.0, 2000.0).isSafe)
        assertFalse(col.checkBiaxialAtActualSteel(type, 390.84, 70.0, 70.0, 25.0, 420.0, 2000.0).isSafe)
    }

    @Test fun `more steel raises the capacity`() {
        val a = col.checkBiaxialAtActualSteel(type, 390.84, 60.0, 60.0, 25.0, 420.0, 2000.0).interactionFactor
        val b = col.checkBiaxialAtActualSteel(type, 390.84, 60.0, 60.0, 25.0, 420.0, 3000.0).interactionFactor
        assertTrue(b < a)
    }
}
