// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table 4-1, read off the print, row by row.
 *
 * The literals below are the printed values for the seven steel grades, written out here rather than read back
 * from the constant they check: a test that compares a table to itself proves only that nobody mistyped it twice.
 * Each row is fy, then the printed c_max/d, the printed Rmax, and the printed mu_max as the coefficient that
 * multiplies fcu. mu_max is read through ECP2025FlexureLimits.muMax with fcu = 1, which returns the coefficient.
 */
class ECP2025FlexureLimitsPrintTest {

    private data class Printed(val fy: Double, val cMaxOverD: Double, val rMax: Double, val muMaxPerFcu: Double)

    private val printed = listOf(
        Printed(240.0, 0.50, 0.214, 8.56e-4),
        Printed(350.0, 0.45, 0.196, 5.23e-4),
        Printed(400.0, 0.42, 0.189, 4.36e-4),
        Printed(420.0, 0.41, 0.186, 4.08e-4),
        Printed(500.0, 0.39, 0.176, 3.19e-4),
        Printed(600.0, 0.36, 0.165, 2.46e-4),
        Printed(700.0, 0.33, 0.155, 1.96e-4)
    )

    @Test
    fun `every printed row is the row the code uses`() {
        for (p in printed) {
            assertEquals("c_max/d at fy ${p.fy}", p.cMaxOverD, ECP2025FlexureLimits.cMaxOverD(p.fy), 1e-9)
            assertEquals("Rmax at fy ${p.fy}", p.rMax, ECP2025FlexureLimits.rMax(p.fy), 1e-9)
            assertEquals("mu_max coefficient at fy ${p.fy}", p.muMaxPerFcu,
                ECP2025FlexureLimits.muMax(1.0, p.fy), 1e-12)
        }
    }

    @Test
    fun `the printed grades are the only grades`() {
        assertEquals(7, printed.size)
        assertEquals(240.0, printed.first().fy, 0.0)
        assertEquals(700.0, printed.last().fy, 0.0)
    }
}
