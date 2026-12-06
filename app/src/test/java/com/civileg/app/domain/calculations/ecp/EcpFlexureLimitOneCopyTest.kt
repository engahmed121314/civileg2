package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Table 4-1 states Rmax by steel grade, and Eq 4-4 divides it by gamma_c. The app had two ways to
 * get that limit: the table itself, and a reconstruction from the c_max/d column, which lands 0.9 to 1.2% lower
 * because the two columns are rounded independently. Four pages used one route and two used the other, and the
 * staircase interpolated between rows while everything else rounded up.
 *
 * One function now: ECP2025Flexure.kMax, the tabulated Rmax over gamma_c, rounding a grade between rows up to the
 * next row. Hand checks, 0.186/1.5 = 0.124 at fy 420, and 0.189/1.5 = 0.126 at fy 360, which is the 400 row.
 */
class EcpFlexureLimitOneCopyTest {

    @Test fun `the limit is the tabulated Rmax over gamma_c`() {
        assertEquals(0.124, ECP2025Flexure.kMax(420.0), 1e-9)
        assertEquals(0.142667, ECP2025Flexure.kMax(240.0), 1e-6)
        assertEquals(0.103333, ECP2025Flexure.kMax(700.0), 1e-6)
    }

    @Test fun `a grade between table rows takes the next higher row, not an interpolation`() {
        // fy 360 sits between 350 (0.196) and 400 (0.189); the next higher row is 400.
        assertEquals(0.196 / 1.5, ECP2025Flexure.kMax(350.0), 1e-9)
        assertEquals(0.189 / 1.5, ECP2025Flexure.kMax(360.0), 1e-9)
        assertEquals(0.189 / 1.5, ECP2025Flexure.kMax(400.0), 1e-9)
    }

    @Test fun `every entry point answers with that one function`() {
        for (fy in listOf(240.0, 350.0, 360.0, 400.0, 420.0, 500.0, 600.0, 700.0)) {
            assertEquals("beam fy $fy", ECP2025Flexure.kMax(fy), ECPBeam.kMax(fy), 1e-12)
            assertEquals("limits fy $fy", ECP2025Flexure.kMax(fy), ECP2025FlexureLimits.kMax(fy), 1e-12)
            assertEquals("kLimit fy $fy", ECP2025Flexure.kMax(fy), ECP2025Flexure.kLimit(fy), 1e-12)
        }
    }

    @Test fun `the limit is below the raw Rmax it is divided from`() {
        for (fy in listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0)) {
            assertTrue("fy $fy", ECP2025Flexure.kMax(fy) < ECP2025Flexure.rMax(fy))
        }
    }
}
