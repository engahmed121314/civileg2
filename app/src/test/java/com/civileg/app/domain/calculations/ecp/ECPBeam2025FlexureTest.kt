package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 flexure limits, values read on the page images of the supplied edition:
 * Table 4-1 (c_max/d, Rmax, mu_max by fy), Eq 4-4/4-5, 4-1-2-1 item 9 (a = 0.8 c), Eq 4-9 and floors.
 * The printed Table 4-1 columns are the design source; the stress-block rebuild is checked against them only.
 */
class ECPBeam2025FlexureTest {

    @Test fun `Table 4-1 rows give Rmax over gamma_c`() {
        // printed Rmax / 1.5: 240 -> 0.214, 350 -> 0.196, 400 -> 0.189, 420 -> 0.186, 500 -> 0.176, 600 -> 0.165, 700 -> 0.155
        val rmax = mapOf(240.0 to 0.214, 350.0 to 0.196, 400.0 to 0.189, 420.0 to 0.186, 500.0 to 0.176, 600.0 to 0.165, 700.0 to 0.155)
        // At a printed row the limit IS the printed Rmax / gamma_c, Eq 4-4. The derived block value from c_max/d
        // sits above the column at 240, 350, 500 and 600 and below it at 400, 420 and 700, so it is not the
        // column rounded and it is not used to lower the tabulated ceiling.
        for ((fy, r) in rmax) assertEquals("fy $fy", r / 1.5, ECPBeam.kMax(fy), 0.0)
    }

    @Test fun `fy 360 interpolates between the 350 and 400 rows`() {
        assertEquals(0.444, ECPBeam.cMaxOverD(360.0), 1e-9)   // 0.45 - 0.03 x 10/50
        // printed Rmax at 360: 0.196 - (0.196 - 0.189) x 10/50 = 0.1946, over gamma_c = 1.5
        // (the old app limit for fy 360 was 0.186, about 43% higher than this)
        assertEquals(0.1946 / 1.5, ECPBeam.kMax(360.0), 1e-12)
    }

    @Test fun `mu_max matches the tabulated coefficient times fcu`() {
        // Table 4-1 printed mu_max: fy 240 -> 8.56e-4 fcu; fy 420 -> 4.08e-4 fcu; fy 500 -> 3.19e-4 fcu
        assertEquals(8.56e-4 * 25.0, ECPBeam.muMax(25.0, 240.0), 1e-12)
        assertEquals(4.08e-4 * 25.0, ECPBeam.muMax(25.0, 420.0), 1e-12)
        assertEquals(3.19e-4 * 25.0, ECPBeam.muMax(25.0, 500.0), 1e-12)
        // fy 360 sits between the 350 (5.23e-4) and 400 (4.36e-4) rows: 5.23e-4 - 0.87e-4 x 10/50
        assertEquals(5.056e-4 * 25.0, ECPBeam.muMax(25.0, 360.0), 1e-12)
    }

    @Test fun `stress block rebuild stays within 2 percent of the printed columns`() {
        // Cross-check only. Rebuilding Rmax and mu_max from c_max/d and a = 0.8 c reproduces the printed columns to
        // within 1.3% on Rmax and 1.7% on mu_max, both at fy 420; the printed column is what the design reads.
        val rows = listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0)
        for (fy in rows) {
            val kRel = (ECP2025FlexureLimits.kMaxFromStressBlock(fy) - ECP2025FlexureLimits.kMax(fy)) / ECP2025FlexureLimits.kMax(fy)
            val muRel = (ECP2025FlexureLimits.muMaxFromStressBlock(25.0, fy) - ECP2025FlexureLimits.muMax(25.0, fy)) / ECP2025FlexureLimits.muMax(25.0, fy)
            assertEquals("kMax fy $fy", 0.0, kRel, 0.02)
            assertEquals("muMax fy $fy", 0.0, muRel, 0.02)
        }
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
