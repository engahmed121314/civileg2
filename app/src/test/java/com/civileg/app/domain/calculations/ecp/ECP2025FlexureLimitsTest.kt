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
        // A grade between the 500 and 600 rows takes the 600 row, not an interpolation of the two.
        assertEquals(0.36, ECP2025FlexureLimits.cMaxOverD(550.0), 1e-9)
        assertEquals(0.165 / 1.5, ECP2025FlexureLimits.kMax(550.0), 1e-12)
        assertEquals(2.46e-4, ECP2025FlexureLimits.muMax(1.0, 550.0), 1e-12)
    }
    @Test fun `K max matches Rmax over gamma_c of Table 4-1`() {
        assertEquals(0.186 / 1.5, ECP2025FlexureLimits.kMax(420.0), 1e-12)
        assertEquals(0.214 / 1.5, ECP2025FlexureLimits.kMax(240.0), 1e-12)
        // fy 360 takes the 400 row (Rmax 0.189), over gamma_c
        assertEquals(0.189 / 1.5, ECP2025FlexureLimits.kMax(360.0), 1e-12)
        assertTrue("old balanced K of 0.186 at fy 360 was unconservative", ECP2025FlexureLimits.kMax(360.0) < 0.15)
    }
    @Test fun `mu max reads the printed column times fcu`() {
        assertEquals(8.56e-4, ECP2025FlexureLimits.muMax(1.0, 240.0), 1e-12)
        assertEquals(4.08e-4, ECP2025FlexureLimits.muMax(1.0, 420.0), 1e-12)
        assertEquals(1.96e-4, ECP2025FlexureLimits.muMax(1.0, 700.0), 1e-12)
        assertEquals(0.0214, ECP2025FlexureLimits.muMax(25.0, 240.0), 1e-12)
    }
}
