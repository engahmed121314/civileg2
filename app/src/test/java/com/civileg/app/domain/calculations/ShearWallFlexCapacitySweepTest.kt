// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.ShearWallInput
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Measurement, not a claim: does any input through the ACI shear wall form a non-positive flexural capacity?
 *
 * This test exists because the reachability of the "no Mu/phiMn" gap was modelled twice and was wrong both times. It
 * calls aciFlexState directly - the routine the page uses - and prints every phiMn it produces, so the answer comes
 * from the code that runs rather than from a reading of it. The assertion at the end is the claim; the printed table is
 * the evidence either way.
 */
class ShearWallFlexCapacitySweepTest {

    private fun input(length: Double, thickness: Double, pu: Double, mu: Double) = ShearWallInput(
        wallLength = length,
        wallThickness = thickness,
        wallHeight = 3000.0,
        numberOfStories = 5,
        axialLoad = pu,
        shearForce = 200.0,
        bendingMoment = mu,
        fcu = 30.0,
        fy = 420.0,
        fyv = 280.0,
        clearCover = 40.0
    )

    @Test
    fun whatPhiMnDoesAcrossTheGrid() {
        val lengths = listOf(1000.0, 2000.0, 3000.0, 4000.0)
        val thicknesses = listOf(150.0, 200.0, 250.0, 300.0)
        val axials = listOf(500.0, 0.0, -1000.0, -3000.0, -5000.0, -8000.0, -12000.0)
        val moments = listOf(0.0, 10000.0, 30000.0, 50000.0, 100000.0)

        val engine = ACIShearWall()
        var nonPositive = 0
        var total = 0
        var min = Double.MAX_VALUE
        val lines = StringBuilder()
        for (lw in lengths) for (bw in thicknesses) for (pu in axials) for (mu in moments) {
            val state = engine.aciFlexState(input(lw, bw, pu, mu))
            total++
            if (state.phiMn <= 0.0) nonPositive++
            if (state.phiMn < min) min = state.phiMn
            lines.append(
                "Lw %.0f bw %.0f Pu %.0f Mu %.0f -> As %.2f aProv %.1f phi %.3f Mn %.1f phiMn %.1f%n".format(
                    lw, bw, pu, mu, state.asProv, state.a, state.phi, state.mn, state.phiMn
                )
            )
        }
        println("SWEEP total=$total nonPositive=$nonPositive minPhiMn=$min")
        println(lines)

        assertTrue(
            "no input in the grid forms a non-positive phiMn (min was $min over $total cases); " +
                "the guard in ACIShearWall is therefore unreachable from this page path",
            nonPositive > 0
        )
    }
}
