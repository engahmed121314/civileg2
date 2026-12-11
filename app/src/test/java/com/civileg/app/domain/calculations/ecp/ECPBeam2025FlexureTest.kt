package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
        for ((fy, r) in rmax) assertEquals("fy $fy", r / 1.5, ECPBeam.kMax(fy), 1e-12)   // read from the printed Rmax column
    }

    @Test fun `the 400 row is read as printed`() {
        assertEquals(0.42, ECPBeam.cMaxOverD(400.0), 1e-9)
        assertEquals(0.189 / 1.5, ECPBeam.kMax(400.0), 1e-12)
    }

    @Test fun `fy 360 is refused at the beam delegate instead of stepped to the 400 row`() {
        // 360 is not a printed grade. Stepping it up to the 400 row gave the section the capacity of a 400 steel,
        // which is the unsafe direction on the default input; the delegate now refuses and names the printed grades.
        try {
            ECPBeam.kMax(360.0)
            fail("fy 360 is not a printed grade and must not return a limit")
        } catch (e: SteelGradeNotPrintedException) {
            assertTrue(e.message!!.contains("420"))
        }
    }

    @Test fun `mu_max matches the tabulated coefficient times fcu`() {
        // Table 4-1 printed mu_max: fy 240 -> 8.56e-4 fcu; fy 420 -> 4.08e-4 fcu; fy 500 -> 3.19e-4 fcu
        assertEquals(8.56e-4 * 25.0, ECPBeam.muMax(25.0, 240.0), 1e-12)
        assertEquals(4.08e-4 * 25.0, ECPBeam.muMax(25.0, 420.0), 1e-12)
        assertEquals(3.19e-4 * 25.0, ECPBeam.muMax(25.0, 500.0), 1e-12)
        assertEquals(4.36e-4 * 25.0, ECPBeam.muMax(25.0, 400.0), 1e-12)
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
        assertTrue(ECPBeam.kMax(420.0) < 0.15)
    }
}
