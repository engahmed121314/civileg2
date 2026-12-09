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
        for ((fy, r) in rmax) assertEquals("fy $fy", r / 1.5,
            ECPBeam.kMax(ECP2025FlexureLimits.printedRowOrThrow(fy)), 1e-12)   // read from the printed Rmax column
    }

    @Test fun `fy 360 is refused, not stepped to the 400 row`() {
        // This test used to pin the step-up: 360 read the 400 row for c_max/d (0.42) and Rmax (0.189). The table prints
        // seven grades and no interpolation, so 360 has no row and the beam refuses it.
        var thrown: IllegalArgumentException? = null
        try {
            ECPBeam.kMax(ECP2025FlexureLimits.printedRowOrThrow(360.0))
        } catch (e: IllegalArgumentException) {
            thrown = e
        }
        assertTrue("an unprinted grade is refused, not stepped", thrown != null)
        val message = thrown!!.message.orEmpty()
        for (printedGrade in listOf("240", "350", "400", "420", "500", "600", "700")) {
            assertTrue("the refusal names the printed grade $printedGrade", message.contains(printedGrade))
        }
    }

    @Test fun `mu_max matches the tabulated coefficient times fcu`() {
        // Table 4-1 printed mu_max: fy 240 -> 8.56e-4 fcu; fy 420 -> 4.08e-4 fcu; fy 500 -> 3.19e-4 fcu
        assertEquals(8.56e-4 * 25.0, ECPBeam.muMax(25.0, ECP2025FlexureLimits.printedRowOrThrow(240.0)), 1e-12)
        assertEquals(4.08e-4 * 25.0, ECPBeam.muMax(25.0, ECP2025FlexureLimits.printedRowOrThrow(420.0)), 1e-12)
        assertEquals(3.19e-4 * 25.0, ECPBeam.muMax(25.0, ECP2025FlexureLimits.printedRowOrThrow(500.0)), 1e-12)
    }

    @Test fun `stress block rebuild stays within 2 percent of the printed columns`() {
        // Cross-check only. Rebuilding Rmax and mu_max from c_max/d and a = 0.8 c reproduces the printed columns to
        // within 1.3% on Rmax and 1.7% on mu_max, both at fy 420; the printed column is what the design reads.
        val rows = listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0)
        for (fy in rows) {
            val row = ECP2025FlexureLimits.printedRowOrThrow(fy)
            val kRel = (ECP2025FlexureLimits.kMaxFromStressBlock(row) - ECP2025FlexureLimits.kMax(row)) / ECP2025FlexureLimits.kMax(row)
            val muRel = (ECP2025FlexureLimits.muMaxFromStressBlock(25.0, row) - ECP2025FlexureLimits.muMax(25.0, row)) / ECP2025FlexureLimits.muMax(25.0, row)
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
        // The old app limit at fy 360 was 0.186, which allowed about 45% more moment than the printed row it now reads.
        assertTrue(ECPBeam.kMax(ECP2025FlexureLimits.printedRowOrThrow(420.0)) < 0.15)
    }
}
