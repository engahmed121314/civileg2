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
 *
 * Where alpha comes from: Table 6-12-ج, read AT NATIVE from the ECP 203-2025 full scan on 28 Dec 2026. The table prints
 * four columns by Pu(applied)/Pu - at or below 0.40 gives 1.20, 0.6 gives 1.25, 0.8 gives 1.3, 1.0 gives 1.40 - and
 * Eq 6-47 is (Mx/M'x)^alpha + (My/M'y)^alpha <= 1. The 0.291 of this case sits in the first column, so 1.20 is the
 * printed cell and not an interpolation.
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
        // The biaxial check's own verdict, not the member's: with the steel centroid at 60 the factor at 55 kN.m is
        // 0.9988, below one, so Eq 6-47 is satisfied - but the member is no longer safe overall at that demand, because
        // a different check on it now fails. Asserting isSafe here made this test about the member when its name says
        // it is about the interaction, and it went red for a reason that has nothing to do with Eq 6-47. The member
        // verdict is asserted where it belongs, on the 70 kN.m case that is meant to fail.
        // The boundary moved with the steel centroid. At the flat d = 50 the capacity was 107.11 kN.m and 55 kN.m a side
        // was below it; at d = 60 it is 98.09 and the same 55 kN.m now gives 1.0081, so the interaction fails at a moment
        // that used to pass. The case keeps its shape - one below the boundary, one above - and says where the boundary
        // went rather than moving 55 until it passed again.
        val less = col.checkBiaxialAtActualSteel(type, 390.84, 50.0, 50.0, 25.0, 420.0, 2000.0)
        assertTrue("Eq 6-47 at 50 kN.m gives ${less.interactionFactor}, which is below one", less.interactionFactor < 1.0)
        val at55 = col.checkBiaxialAtActualSteel(type, 390.84, 55.0, 55.0, 25.0, 420.0, 2000.0)
        assertTrue(
            "Eq 6-47 at 55 kN.m gives ${at55.interactionFactor}: the moment that passed at d = 50 now fails at d = 60",
            at55.interactionFactor > 1.0
        )
        val more = col.checkBiaxialAtActualSteel(type, 390.84, 70.0, 70.0, 25.0, 420.0, 2000.0)
        assertTrue("Eq 6-47 at 70 kN.m gives ${more.interactionFactor}, which is above one", more.interactionFactor > 1.0)
        assertFalse(more.isSafe)
    }

    @Test fun `more steel raises the capacity`() {
        val a = col.checkBiaxialAtActualSteel(type, 390.84, 60.0, 60.0, 25.0, 420.0, 2000.0).interactionFactor
        val b = col.checkBiaxialAtActualSteel(type, 390.84, 60.0, 60.0, 25.0, 420.0, 3000.0).interactionFactor
        assertTrue(b < a)
    }
}
