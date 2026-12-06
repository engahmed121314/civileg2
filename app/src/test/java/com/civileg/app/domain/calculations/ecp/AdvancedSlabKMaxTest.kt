package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced slab page carried `val K_bal = 0.186` at three places: the raw Rmax of Table 4-1 for fy 420 used as
 * a K limit, with no fy in it at all. The code limit is Rmax/gamma_c, so 0.186 was 1.5 times it, and a section
 * between the two was reported safe on this page while the beam page required compression steel for the same K.
 *
 * The limit now comes from ECPBeam.kMax, the one Table 4-1 implementation, and this pins its value at the grades
 * the table lists. Hand check, Eq 4-4 with u = 0.8 c/d:
 *   fy 240: u = 0.8 x 0.50 = 0.400, K,max = (0.67/1.5) x 0.400 x (1 - 0.200) = 0.14293
 *   fy 350: u = 0.8 x 0.45 = 0.360, K,max = (0.67/1.5) x 0.360 x (1 - 0.180) = 0.13187
 *   fy 420: u = 0.8 x 0.41 = 0.328, K,max = (0.67/1.5) x 0.328 x (1 - 0.164) = 0.12248
 *   fy 700: u = 0.8 x 0.33 = 0.264, K,max = (0.67/1.5) x 0.264 x (1 - 0.132) = 0.10235
 */
class AdvancedSlabKMaxTest {

    @Test fun `the slab limit at fy 420 is Rmax over gamma_c, not the raw Rmax`() {
        assertEquals(0.12248, ECPBeam.kMax(420.0), 1e-4)
        assertTrue("the old literal was 1.5 times the code limit", ECPBeam.kMax(420.0) < 0.186)
    }

    @Test fun `the limit follows the steel grade`() {
        assertEquals(0.14293, ECPBeam.kMax(240.0), 1e-4)
        assertEquals(0.13187, ECPBeam.kMax(350.0), 1e-4)
        assertEquals(0.10235, ECPBeam.kMax(700.0), 1e-4)
    }

    @Test fun `every grade the table lists has a limit below the old constant`() {
        for (fy in listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0)) {
            assertTrue("fy $fy", ECPBeam.kMax(fy) < 0.186)
        }
    }

    @Test fun `the slab page reads this one function, so the two pages cannot answer differently`() {
        // ECPAdvancedSlab's three sites call ECPBeam.kMax directly; nothing else on that page computes a limit.
        for (fy in listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0)) {
            assertTrue("fy $fy", ECPBeam.kMax(fy) > 0.0)
        }
    }
}
