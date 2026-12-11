package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table 4-1 exists once, and the second object reads it instead of repeating it.
 *
 * ECP2025Flexure used to carry its own copy of the seven grades and their Rmax values. The numbers below are the
 * printed ones, written by hand from the table, so this fails if either object drifts: not because the two agree with
 * each other, but because both agree with the print.
 */
class ECP2025FlexureTableSingleSourceTest {

    /** Printed Rmax by grade, Table 4-1. */
    private val printedRMax = listOf(
        240.0 to 0.214,
        350.0 to 0.196,
        400.0 to 0.189,
        420.0 to 0.186,
        500.0 to 0.176,
        600.0 to 0.165,
        700.0 to 0.155
    )

    @Test
    fun `the delegated Rmax is the printed one on every row`() {
        for ((grade, rMax) in printedRMax) {
            assertEquals("Rmax at fy = $grade", rMax, ECP2025Flexure.rMax(grade), 1e-9)
        }
    }

    @Test
    fun `a grade between rows steps to the next higher printed grade`() {
        // 360 is not a Table 4-1 grade: the 400 row governs, and its Rmax is the lower one.
        assertEquals(400.0, ECP2025Flexure.rowGrade(360.0), 0.0)
        assertEquals(0.189, ECP2025Flexure.rMax(360.0), 1e-9)
        // Above the last row the 700 row governs, which is the table's own convention.
        assertEquals(700.0, ECP2025Flexure.rowGrade(750.0), 0.0)
        assertEquals(0.155, ECP2025Flexure.rMax(750.0), 1e-9)
    }

    @Test
    fun `the capacity coefficient is Rmax over gamma_c`() {
        assertEquals(0.186 / 1.5, ECP2025Flexure.kLimit(420.0), 1e-12)
    }
}
