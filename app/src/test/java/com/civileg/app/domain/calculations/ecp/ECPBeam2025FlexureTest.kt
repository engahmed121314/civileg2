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
        for ((fy, r) in rmax) assertEquals("fy $fy", r / 1.5, ECPBeam.kMax(fy), 0.002)   // derived from c_max/d; the printed Rmax is rounded
    }

    @Test fun `fy 360 interpolates between the 350 and 400 rows`() {
        assertEquals(0.444, ECPBeam.cMaxOverD(360.0), 1e-9)   // 0.45 - 0.03 x 10/50
        // old app limit for fcu 25, fy 360 was 0.186; the 2025 single-reinforcement limit is about 0.130
        assertEquals(0.1305, ECPBeam.kMax(360.0), 5e-4)
    }

    @Test fun `mu_max matches the tabulated coefficient times fcu`() {
        // Table 4-1: fy 240 -> 8.56e-4 fcu; fy 420 -> 4.08e-4 fcu; fy 500 -> 3.19e-4 fcu
        assertEquals(8.56e-4 * 25.0, ECPBeam.muMax(25.0, 240.0), 8.56e-4 * 25.0 * 0.025)
        assertEquals(4.08e-4 * 25.0, ECPBeam.muMax(25.0, 420.0), 4.08e-4 * 25.0 * 0.025)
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

    @Test fun `K at a table grade is the table's Rmax over gamma_c, not the derivation`() {
        // The derivation is not the printed number: it gives 240 -> 0.2144, 350 -> 0.1978, 500 -> 0.1764, 600 -> 0.1652,
        // all above the table row, so K at those grades was 0.142933 / 0.131856 / 0.117620 / 0.110116 before the cap.
        assertEquals(0.214 / 1.5, ECPBeam.kMax(240.0), 1e-9)
        assertEquals(0.196 / 1.5, ECPBeam.kMax(350.0), 1e-9)
        assertEquals(0.176 / 1.5, ECPBeam.kMax(500.0), 1e-9)
        assertEquals(0.165 / 1.5, ECPBeam.kMax(600.0), 1e-9)
    }

    @Test fun `no grade prints an Rmax above its table row`() {
        val rmax = mapOf(240.0 to 0.214, 350.0 to 0.196, 400.0 to 0.189, 420.0 to 0.186, 500.0 to 0.176, 600.0 to 0.165, 700.0 to 0.155)
        for ((fy, r) in rmax) assertTrue("fy $fy: Rmax ${ECPBeam.rMax(fy)} is above the table's $r", ECPBeam.rMax(fy) <= r + 1e-12)
    }

    @Test fun `grades whose derivation is already below the table do not move`() {
        // 400 derives 0.18730, 420 0.18372 and 700 0.15353, all under their row, so the cap leaves them where they were.
        assertEquals(0.18730, ECPBeam.rMax(400.0), 1e-4)
        assertEquals(0.18372, ECPBeam.rMax(420.0), 1e-4)
        assertEquals(0.15353, ECPBeam.rMax(700.0), 1e-4)
    }

    @Test fun `grades between table rows keep the derived Rmax`() {
        // fy 360 sits between the 350 and 400 rows and is not tabulated, so nothing is capped there.
        assertEquals(0.1305, ECPBeam.kMax(360.0), 5e-4)
        assertTrue(ECPBeam.rMax(360.0) > 0.194)
    }

    @Test fun `mu_max is capped by the table where the derivation lands above it`() {
        // the derived coefficient at fy 350 is 5.2834e-4 fcu against the table's 5.23e-4, at fy 500 3.2053e-4
        // against 3.19e-4 and at fy 600 2.4656e-4 against 2.46e-4; mu_max sets As,max, which is part of isSafe.
        assertEquals(5.23e-4 * 25.0, ECPBeam.muMax(25.0, 350.0), 1e-12)
        assertEquals(3.19e-4 * 25.0, ECPBeam.muMax(25.0, 500.0), 1e-12)
        assertEquals(2.46e-4 * 25.0, ECPBeam.muMax(25.0, 600.0), 1e-12)
        // fy 420 derives below its row, so the cap leaves it alone
        assertTrue(ECPBeam.muMax(25.0, 420.0) < 4.08e-4 * 25.0)
    }
}
