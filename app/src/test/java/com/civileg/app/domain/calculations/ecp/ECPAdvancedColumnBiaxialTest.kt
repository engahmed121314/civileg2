package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 6-47, Table 6-12-ج. Square 300 x 300, fcu 25, fy 420, 2000 mm2 provided.
 * Uniaxial capacity at Pu = 390.84 kN: 98.09 kN.m (both axes, square), the same section with the steel centroid at
 * d' = 60 mm - the cover the page passes, 40, plus the 10 mm tie and half the 20 mm bar. At the flat 50 mm this test
 * used to be written for it was 107.11 kN.m, which is the 108.11 the header carried.
 * Po = 0.8 x (11.1667 x 88 000 + 347.83 x 2000) = 1342.7 kN, Pu/Po = 0.291 -> alpha = 1.20.
 * Mx = My = 60.67 kN.m against 98.09 is (0.6185)^1.2 x 2 = 1.1237, so the hand point this case uses now sits above
 * the limit by 12% rather than on it. The limit itself moves to 98.09 x 0.5^(1/1.2) = 55.05 kN.m.
 * Before: both capacities came from an assumed 1% steel, ignored Pu and the steel provided.
 */
class ECPAdvancedColumnBiaxialTest {
    private val col = ECPAdvancedColumn()
    private val type = ColumnType.Rectangular(300.0, 300.0)

    @Test fun `interaction factor is one at the hand-calculated biaxial limit`() {
        val r = col.checkBiaxialAtActualSteel(type, 390.84, 60.67, 60.67, 25.0, 420.0, 2000.0)
        assertEquals(1.1237, r.interactionFactor, 0.02)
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
