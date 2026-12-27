// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Validation of the one biaxial method the ACI column keeps, rather than a preference for it.
 *
 * A contour that cannot reproduce the uniaxial capacity is not a biaxial contour, it is a different number. On a square
 * section the uniaxial capacity about either axis is the same quantity the base engine's uniaxial solver
 * ([ACIColumn.checkInteraction]) returns for the same section, so the contour is required to reproduce it in both
 * directions.
 *
 * The ratio the advanced column reports is demand over that capacity, so the accepted steel must read at or below 1.0
 * and half that steel must read above it.
 */
class AciColumnBiaxialMethodValidationTest {

    private val engine = ACIColumn()

    private fun bars(count: Int, side: Double, dPrime: Double, area: Double) =
        engine.layoutPerimeterBars(count, side, side, dPrime)
            .map { Triple(it.first - side / 2.0, it.second - side / 2.0, area) }

    private fun ordinates(count: Int, side: Double, dPrime: Double, area: Double) =
        engine.layoutPerimeterBars(count, side, side, dPrime).map { it.second to area }

    @Test
    fun `the contour reproduces the uniaxial capacity in the x direction`() {
        val side = 400.0
        val dPrime = 62.5
        val area = 3928.0 / 8
        val puN = 1500.0 * 1000.0
        val uniaxial = engine.checkInteraction(30.0, 420.0, side, side, ordinates(8, side, dPrime, area), puN)
        assertTrue("the uniaxial solver must find a neutral axis at this axial load", uniaxial != null)
        val contour = engine.biaxialCapacityAtDemand(
            30.0, 420.0, side, side, bars(8, side, dPrime, area), puN, uniaxial!!.phiMn, 0.0
        )
        assertTrue("the contour must find a capacity at this axial load", contour != null)
        assertEquals(
            "the contour's capacity in the x direction is the uniaxial capacity",
            uniaxial.phiMn, contour!!, 0.01 * uniaxial.phiMn
        )
    }

    @Test
    fun `the contour reproduces the uniaxial capacity in the y direction`() {
        val side = 400.0
        val dPrime = 62.5
        val area = 3928.0 / 8
        val puN = 1500.0 * 1000.0
        val uniaxial = engine.checkInteraction(30.0, 420.0, side, side, ordinates(8, side, dPrime, area), puN)!!
        val contour = engine.biaxialCapacityAtDemand(
            30.0, 420.0, side, side, bars(8, side, dPrime, area), puN, 0.0, uniaxial.phiMn
        )
        assertTrue(contour != null)
        assertEquals(
            "the contour's capacity in the y direction is the uniaxial capacity",
            uniaxial.phiMn, contour!!, 0.01 * uniaxial.phiMn
        )
    }

    /**
     * The page enters at [ACIColumn.biaxialUtilization] with kN and kN.m, so the test enters there too. A test that
     * calls the contour with N.mm and asserts the same number walks around the boundary, and the boundary is exactly
     * where a unit defect lives: an earlier version of this entry point took kN.m and handed it to the contour
     * unconverted, and the tests that entered below it passed while the page printed 0.000.
     */
    @Test
    fun `the page's entry point reports demand over capacity in the units the page holds`() {
        val accepted = engine.biaxialUtilization(30.0, 420.0, 400.0, 400.0, 7854.0, 16, 25.0, 1500.0, 60.0, 200.0)
        assertEquals("400x400, Pu 1500 kN, Mx 60, My 200 with 16 dia 25", 0.910, accepted!!, 0.002)
        val half = engine.biaxialUtilization(30.0, 420.0, 400.0, 400.0, 3928.0, 8, 25.0, 1500.0, 60.0, 200.0)
        assertEquals("the same demand on half the steel", 1.276, half!!, 0.002)
    }

    @Test
    fun `the reported ratio is demand over capacity at the demand direction`() {
        val accepted = engine.biaxialUtilization(30.0, 420.0, 400.0, 400.0, 7854.0, 16, 25.0, 1500.0, 60.0, 200.0)
        val half = engine.biaxialUtilization(30.0, 420.0, 400.0, 400.0, 3928.0, 8, 25.0, 1500.0, 60.0, 200.0)
        assertTrue("the accepted steel must read at or below 1.0, read $accepted", accepted != null && accepted <= 1.0)
        assertTrue("half the steel must read above 1.0, read $half", half == null || half > 1.0)
    }
}
