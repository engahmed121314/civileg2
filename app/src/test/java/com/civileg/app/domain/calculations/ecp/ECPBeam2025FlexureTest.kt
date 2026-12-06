package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 flexure limits, values read on the page images of the supplied edition:
 * Table 4-1, Eq 4-4/4-5, 4-1-2-1 item 9 (a = 0.8 c), Eq 4-9 and floors.
 */
class ECPBeam2025FlexureTest {

    @Test fun `Table 4-1 rows give Rmax over gamma_c`() {
        // tabulated Rmax / 1.5: 240 -> 0.214, 350 -> 0.196, 400 -> 0.189, 420 -> 0.186, 500 -> 0.176, 600 -> 0.165, 700 -> 0.155
        val rmax = mapOf(240.0 to 0.214, 350.0 to 0.196, 400.0 to 0.189, 420.0 to 0.186, 500.0 to 0.176, 600.0 to 0.165, 700.0 to 0.155)
        // At a printed row the limit IS the printed Rmax / gamma_c, Eq 4-4. The derived block value from c_max/d
        // sits above the column at 240, 350, 500 and 600 and below it at 400, 420 and 700, so it is not the
        // column rounded and it is not used to lower the tabulated ceiling.
        for ((fy, r) in rmax) assertEquals("fy $fy", r / 1.5, ECPBeam.kMax(fy), 0.0)
    }

    @Test fun `fy 360 interpolates between the 350 and 400 rows`() {
        assertEquals(0.444, ECPBeam.cMaxOverD(360.0), 1e-9)   // 0.45 - 0.03 x 10/50
        // old app limit for fcu 25, fy 360 was 0.186; the 2025 limit here is the printed Rmax column interpolated
        // between the 350 and 400 rows, 0.196 - 0.007 x 10/50 = 0.1946, over gamma_c = 0.12973. The derived value
        // at this grade is 0.13048, above the printed column, so the printed column governs: this moved from 0.1305.
        assertEquals(0.1946 / 1.5, ECPBeam.kMax(360.0), 1e-12)
    }

    @Test fun `mu_max matches the tabulated coefficient times fcu`() {
        // Table 4-1: fy 240 -> 8.56e-4 fcu; fy 420 -> 4.08e-4 fcu; fy 500 -> 3.19e-4 fcu
        assertEquals(8.56e-4 * 25.0, ECPBeam.muMax(25.0, 240.0), 8.56e-4 * 25.0 * 0.025)
        // fy 420: the printed column governs, Eq 4-5. The derived value 4.0115e-4 fcu is 1.7% under it, and this
        // assertion used to pin the derived value, which held the As cap under the tabulated coefficient.
        assertEquals(4.08e-4 * 25.0, ECPBeam.muMax(25.0, 420.0), 1e-12)
        assertEquals(3.19e-4 * 25.0, ECPBeam.muMax(25.0, 500.0), 3.19e-4 * 25.0 * 0.025)
    }

    @Test fun `minimum steel Eq 4-9 and floors`() {
        // fcu 25, fy 360: 0.225 x 5 / 360 = 0.003125 (1.1 / 360 = 0.003056 is smaller)
        assertEquals(0.003125, ECPBeam.muMinEq49(25.0, 360.0), 1e-9)
        assertEquals(1.1 / 240.0, ECPBeam.muMinEq49(16.0, 240.0).coerceAtLeast(1.1 / 240.0), 1e-9)
        assertEquals(0.0025, ECPBeam.muMinFloor(25.0, 240.0), 1e-12)   // mild steel 0.25%
        assertEquals(0.0015, ECPBeam.muMinFloor(25.0, 360.0), 1e-12)   // high-grade, fcu <= 30: 0.15%
        assertEquals(0.00165, ECPBeam.muMinFloor(35.0, 360.0), 1e-12)  // linear between 30 and 40
        assertEquals(0.0018, ECPBeam.muMinFloor(45.0, 360.0), 1e-12)   // fcu >= 40: 0.18%
    }

    @Test fun `old limit is no longer the single reinforcement limit`() {
        assertTrue(ECPBeam.kMax(360.0) < 0.15)
    }
}
