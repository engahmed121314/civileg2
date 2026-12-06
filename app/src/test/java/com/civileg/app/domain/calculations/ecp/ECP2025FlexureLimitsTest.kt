package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ECP2025FlexureLimitsTest {
    @Test fun `Table 4-1 c_max over d rows and interpolation`() {
        assertEquals(0.50, ECP2025FlexureLimits.cMaxOverD(240.0), 1e-9)
        assertEquals(0.41, ECP2025FlexureLimits.cMaxOverD(420.0), 1e-9)
        assertEquals(0.444, ECP2025FlexureLimits.cMaxOverD(360.0), 1e-9)
    }
    @Test fun `K max matches Rmax over gamma_c of Table 4-1`() {
        assertEquals(0.186 / 1.5, ECP2025FlexureLimits.kMax(420.0), 1e-12)
        assertEquals(0.214 / 1.5, ECP2025FlexureLimits.kMax(240.0), 1e-12)
        // printed Rmax at 360 = 0.196 - 0.007 x 10/50 = 0.1946, over gamma_c
        assertEquals(0.1946 / 1.5, ECP2025FlexureLimits.kMax(360.0), 1e-12)
        assertTrue("old balanced K of 0.186 at fy 360 was unconservative", ECP2025FlexureLimits.kMax(360.0) < 0.15)
    }
    @Test fun `the table covers 240 to 700 and refuses a grade outside it`() {
        assertTrue(ECP2025FlexureLimits.covers(240.0))
        assertTrue(ECP2025FlexureLimits.covers(700.0))
        assertTrue(ECP2025FlexureLimits.covers(360.0))
        assertTrue(!ECP2025FlexureLimits.covers(230.0))
        assertTrue(!ECP2025FlexureLimits.covers(800.0))
        // No row for the grade, and the end row is not it: every value is NaN, never 240's or 700's.
        assertTrue(ECP2025FlexureLimits.kMax(200.0).isNaN())
        assertTrue(ECP2025FlexureLimits.kMax(800.0).isNaN())
        assertTrue(ECP2025FlexureLimits.cMaxOverD(200.0).isNaN())
        assertTrue(ECP2025FlexureLimits.muMax(25.0, 800.0).isNaN())
    }

    @Test fun `mu max reads the printed column times fcu`() {
        assertEquals(8.56e-4, ECP2025FlexureLimits.muMax(1.0, 240.0), 1e-12)
        assertEquals(4.08e-4, ECP2025FlexureLimits.muMax(1.0, 420.0), 1e-12)
        assertEquals(1.96e-4, ECP2025FlexureLimits.muMax(1.0, 700.0), 1e-12)
        assertEquals(0.0214, ECP2025FlexureLimits.muMax(25.0, 240.0), 1e-12)
    }
}
