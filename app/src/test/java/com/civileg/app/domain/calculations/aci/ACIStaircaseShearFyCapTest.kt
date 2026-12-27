// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.StaircaseInput
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI stair shear reinforcement is designed with fyt = min(fy, 420) MPa. The 420 MPa limit is printed in
 * SBC 304-CR-18 Table 20.2.2.4a and ECP 203-2025 clause 4-2-2-1-6-1 item (هـ), and capping can only reduce the
 * reinforcement credited.
 *
 * The assertions are contracts, not pinned outputs: the printed spacing is rebuilt here from the result's own
 * effective depth and shear row at 420 MPa, so any design on the entered fy above the cap fails the test without
 * naming a number the engine printed.
 */
class ACIStaircaseShearFyCapTest {

    private val phi = 0.75
    private val b = 1000.0
    private val fcu = 25.0
    private val fc = 0.8 * fcu
    private val stirrupArea = 2 * Math.PI * 10.0 * 10.0 / 4.0

    private fun design(fy: Double) = ACIStaircase().designStaircase(
        StaircaseInput(
            span = 5.5, totalRise = 2.1, stairWidth = 1.2, waistThickness = 180.0,
            fcu = fcu, fy = fy, deadLoad = 25.0, liveLoad = 5.0
        )
    )

    @Test
    fun steelAboveTheLimitIsCreditedAtTheLimit() {
        assertEquals(design(420.0).requiredStirrups, design(500.0).requiredStirrups)
        assertEquals(design(420.0).stirrupSpacing, design(500.0).stirrupSpacing, 1e-9)
    }

    @Test
    fun thePrintedSpacingIsTheOneTheCappedRequirementGives() {
        val r = design(500.0)
        val row = r.safetyChecks.first { it.name == "Shear Vu <= phi*Vc (no stirrups)" }
        val vs = (row.value - row.limit) / phi
        val required = vs * 1000.0 / (420.0 * r.effectiveDepth) * 1000.0
        val minimum = maxOf(0.062 * sqrt(fc) * b / 420.0, 0.35 * b / 420.0) * 1000.0
        val expected = (stirrupArea * 1000.0 / maxOf(required, minimum)).coerceIn(50.0, 300.0)
        assertEquals(expected, r.stirrupSpacing, 1e-6)
    }

    @Test
    fun belowTheLimitTheEnteredYieldStillGoverns() {
        // 300 MPa is under the cap, so a lower yield has to tighten the spacing: less capacity per bar means more
        // Av/s required, and ACIStaircase divides the bar area by that requirement, so more steel means a closer
        // spacing. This is what makes the equality at 420 and 500 a cap rather than the engine ignoring fy.
        assertTrue(design(300.0).stirrupSpacing < design(420.0).stirrupSpacing - 1e-6)
    }

    @Test
    fun theNoteNamesTheCapOnlyAboveIt() {
        assertTrue(
            "a stair designed above the cap has to say so on the page",
            design(500.0).codeNotes.any { it.contains("fyt = 420") }
        )
        assertFalse(
            "a stair at or below the cap carries no cap note",
            design(420.0).codeNotes.any { it.contains("fyt = 420") }
        )
    }
}
