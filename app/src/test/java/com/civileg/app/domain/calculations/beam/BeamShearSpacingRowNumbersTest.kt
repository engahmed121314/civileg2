// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.BeamShearCodeReview
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page names a stirrup-spacing row, and the row carries the numbers behind its verdict.
 *
 * The page prints the shear review's rows by name, so a spacing failure is no longer hidden under "Shear
 * Capacity". What the row is a verdict on is the adopted spacing against the limit the code sets, and both of
 * those numbers travel with the row: a reader sees what was used, not only PASS. The value is the spacing the
 * design used, including when that spacing is a detailing minimum rather than a designed one.
 */
class BeamShearSpacingRowNumbersTest {

    private fun spacingRow(code: DesignCode, spacingMm: Double): BeamShearCodeReview.Check =
        BeamShearCodeReview.review(
            code = code, fcu = 25.0, fy = 420.0, width = 300.0, depth = 550.0, effectiveDepth = 500.0,
            demandKn = 50.0, diameterMm = 8.0, legs = 2, spacingMm = spacingMm
        ).checks.first { it.name == "Vertical-link longitudinal spacing" }

    @Test
    fun `ECP row names the adopted spacing against the 200 mm limit`() {
        val row = spacingRow(DesignCode.ECP, 200.0)
        assertEquals("the value is the spacing the design used", 200.0, row.value, 0.0)
        assertEquals("ECP 4-2-2-1-6 caps the longitudinal link spacing at 200 mm", 200.0, row.limit, 0.0)
        assertTrue(row.passed)
        assertEquals("200 mm / 200 mm", row.numbers)

        val over = spacingRow(DesignCode.ECP, 250.0)
        assertFalse("250 mm is over the limit and the row has to say so", over.passed)
        assertEquals("250 mm / 200 mm", over.numbers)
    }

    @Test
    fun `ACI row names the adopted spacing against d over 2`() {
        // b 300, d 500, fcu 25 -> f'c 20; the section needs no closer links than d/2 = 250 mm, and the 600 mm
        // ceiling does not govern here.
        val row = spacingRow(DesignCode.ACI, 200.0)
        assertEquals(200.0, row.value, 0.0)
        assertEquals(250.0, row.limit, 1e-9)
        assertTrue(row.passed)
        assertEquals("200 mm / 250 mm", row.numbers)
    }

    @Test
    fun `the numbers read in the row's own unit`() {
        val legs = BeamShearCodeReview.review(
            code = DesignCode.ECP, fcu = 25.0, fy = 420.0, width = 450.0, depth = 550.0, effectiveDepth = 500.0,
            demandKn = 50.0, diameterMm = 10.0, legs = 2, spacingMm = 200.0
        ).checks.first { it.name == "Number of link legs" }
        assertEquals("2 legs / 4 legs", legs.numbers)
        assertFalse("a 450 mm web needs four legs", legs.passed)
    }
}
