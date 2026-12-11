package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ECP2025FlexureLimitsTest {
    @Test fun `Table 4-1 c_max over d rows and the next-higher-grade step`() {
        assertEquals(0.50, ECP2025FlexureLimits.cMaxOverD(240.0), 1e-9)
        assertEquals(0.41, ECP2025FlexureLimits.cMaxOverD(420.0), 1e-9)
        // fy 360 sits between the 350 and 400 rows: the print prescribes no interpolation, so the 400 row is used.
        assertEquals(0.42, ECP2025FlexureLimits.cMaxOverD(360.0), 1e-9)
        assertEquals(0.45, ECP2025FlexureLimits.cMaxOverD(280.0), 1e-9)
    }
    @Test fun `K max matches Rmax over gamma_c of Table 4-1`() {
        assertEquals(0.186 / 1.5, ECP2025FlexureLimits.kMax(420.0), 1e-12)
        assertEquals(0.214 / 1.5, ECP2025FlexureLimits.kMax(240.0), 1e-12)
        // fy 360 takes the 400 row (Rmax 0.189), over gamma_c
        assertEquals(0.189 / 1.5, ECP2025FlexureLimits.kMax(360.0), 1e-12)
        assertTrue("old balanced K of 0.186 at fy 360 was unconservative", ECP2025FlexureLimits.kMax(360.0) < 0.15)
    }
    @Test fun `every printed row is pinned`() {
        // fy, c_max/d, Rmax, mu_max per fcu, in the printed order.
        val rows = listOf(
            doubleArrayOf(240.0, 0.50, 0.214, 8.56e-4),
            doubleArrayOf(350.0, 0.45, 0.196, 5.23e-4),
            doubleArrayOf(400.0, 0.42, 0.189, 4.36e-4),
            doubleArrayOf(420.0, 0.41, 0.186, 4.08e-4),
            doubleArrayOf(500.0, 0.39, 0.176, 3.19e-4),
            doubleArrayOf(600.0, 0.36, 0.165, 2.46e-4),
            doubleArrayOf(700.0, 0.33, 0.155, 1.96e-4)
        )
        for (r in rows) {
            val fy = r[0]
            assertEquals("c_max/d at fy $fy", r[1], ECP2025FlexureLimits.cMaxOverD(fy), 1e-9)
            assertEquals("Rmax at fy $fy", r[2], ECP2025FlexureLimits.rMax(fy), 1e-9)
            assertEquals("mu_max at fy $fy", r[3], ECP2025FlexureLimits.muMax(1.0, fy), 1e-12)
            assertEquals("kMax at fy $fy", r[2] / 1.5, ECP2025FlexureLimits.kMax(fy), 1e-12)
        }
    }

    @Test fun `a grade between rows takes the next higher grade at both ends of the range`() {
        // 360 sits between 350 and 400; 550 sits between 500 and 600.
        assertEquals(0.189, ECP2025FlexureLimits.rMax(360.0), 1e-9)
        assertEquals(0.165, ECP2025FlexureLimits.rMax(550.0), 1e-9)
        assertEquals(0.42, ECP2025FlexureLimits.cMaxOverD(360.0), 1e-9)
        assertEquals(0.36, ECP2025FlexureLimits.cMaxOverD(550.0), 1e-9)
        assertEquals(4.36e-4 * 30.0, ECP2025FlexureLimits.muMax(30.0, 360.0), 1e-12)
        assertEquals(2.46e-4 * 30.0, ECP2025FlexureLimits.muMax(30.0, 550.0), 1e-12)
        assertEquals(0.189 / 1.5, ECP2025FlexureLimits.kMax(360.0), 1e-12)
        assertEquals(0.165 / 1.5, ECP2025FlexureLimits.kMax(550.0), 1e-12)
    }

    @Test fun `the flexure helper reads the same rows and cannot drift from them`() {
        for (fy in listOf(240.0, 280.0, 350.0, 360.0, 400.0, 420.0, 500.0, 550.0, 600.0, 700.0, 800.0)) {
            assertEquals("Rmax at fy $fy", ECP2025FlexureLimits.rMax(fy), ECP2025Flexure.rMax(fy), 0.0)
            assertEquals("kLimit at fy $fy", ECP2025FlexureLimits.kMax(fy), ECP2025Flexure.kLimit(fy), 0.0)
        }
    }

    @Test fun `mu max reads the printed column times fcu`() {
        assertEquals(8.56e-4, ECP2025FlexureLimits.muMax(1.0, 240.0), 1e-12)
        assertEquals(4.08e-4, ECP2025FlexureLimits.muMax(1.0, 420.0), 1e-12)
        assertEquals(1.96e-4, ECP2025FlexureLimits.muMax(1.0, 700.0), 1e-12)
        assertEquals(0.0214, ECP2025FlexureLimits.muMax(25.0, 240.0), 1e-12)
    }
}
