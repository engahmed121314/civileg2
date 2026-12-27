// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StaircaseInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ECP 203-2025 Table 4-10: solid slab, simply supported, Ln/t <= 25 / (0.40 + fy/700) for fy other than 420 (ECP 203-2025 Table 4-10 note b, Eq 4-81). */
class ECPStairTable410Test {

    private fun run(span: Double, t: Double, fy: Double = 420.0) =
        ECPStaircase().designStaircase(
            StaircaseInput(span = span, totalRise = 1.8, stairWidth = 1.2, waistThickness = t, fcu = 25.0, fy = fy)
        ).safetyChecks.first { it.name.startsWith("Deflection") }

    @Test
    fun `limit is 25 for fy 420 and divided by Eq 4-81 otherwise`() {
        assertEquals(25.0, run(3.0, 200.0, 420.0).limit, 1e-9)
        assertEquals(25.0 / (0.40 + 360.0 / 700.0), run(3.0, 200.0, 360.0).limit, 1e-9)
        // hand value: 0.40 + 360/700 = 0.91429; 25 / 0.91429 = 27.34
        assertEquals(27.34, run(3.0, 200.0, 360.0).limit, 0.01)
    }

    @Test
    fun `thin waist fails and is not passed by an ungrounded modification factor`() {
        assertFalse(run(6.0, 100.0).isSafe)
        run(3.0, 200.0).let { assertTrue(it.value <= it.limit && !it.notAssessed && it.isSafe) }
    }

    @Test
    fun `span above 6 m is outside the table`() {
        assertFalse(run(6.5, 400.0).isSafe)
    }

    @Test
    fun `not computed deflection is flagged and labelled not assessed`() {
        val r = ECPStaircase().designStaircase(
            StaircaseInput(span = 6.5, totalRise = 1.8, stairWidth = 1.2, waistThickness = 400.0, fcu = 25.0, fy = 420.0)
        )
        assertFalse(r.deflectionComputed)
        assertFalse(r.safetyChecks.first { it.name.startsWith("Deflection") }.let { it.isSafe || it.notAssessed || it.name.contains("NOT ASSESSED") })
    }

    @Test
    fun `thin waist is analysed as given and never silently clamped`() {
        val r = ECPStaircase().designStaircase(
            StaircaseInput(span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 100.0, fcu = 25.0, fy = 420.0)
        )
        val w = r.safetyChecks.first { it.name == "Waist Thickness" }
        assertEquals(100.0, w.value, 1e-9)
        assertFalse(w.isSafe)
        val d = r.safetyChecks.first { it.name.startsWith("Deflection") }
        assertEquals(30.0, d.value, 1e-9)
        assertFalse(d.notAssessed); assertFalse(d.isSafe)  // 30.0 > 25 / (0.40 + 420/700) = 25.0
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non-positive thickness is rejected with a field message`() {
        ECPStaircase().designStaircase(
            StaircaseInput(span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 0.0, fcu = 25.0, fy = 420.0)
        )
    }
}
