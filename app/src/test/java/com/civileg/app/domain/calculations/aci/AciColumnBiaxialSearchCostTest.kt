// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI column design runs a biaxial contour search once per bar count it considers, and that search is the most
 * expensive computation on the column page: a 360-direction scan with a 60-step bisection inside each direction, about
 * 2e4 section evaluations per call, over up to six diameters and eleven counts. These tests pin that a design on the
 * smallest section in the app returns at all, with a timeout that fails if the search regresses to paying for every
 * count it will reject. The spacing screen is what keeps the count down; the accepted layout is unchanged by it.
 */
class AciColumnBiaxialSearchCostTest {
    private val engine = testCalculatorEngine()

    private fun design(width: Double, depth: Double, pu: Double, mx: Double, my: Double): CalculatorEngine.ColumnResult =
        engine.designColumn(
            width = width, depth = depth, pu = pu, mx = mx, my = my, fcu = 30.0, fy = 420.0,
            code = DesignCode.ACI, clearHeight = 3000.0, autoOptimize = false,
            manualNumBars = 8, preferredDiameter = 16, autoIncludeSelfWeight = false
        )

    @Test(timeout = 120_000)
    fun `a 300x300 under a biaxial demand returns a design instead of searching without end`() {
        val r = design(300.0, 300.0, 500.0, 90.0, 0.0)
        assertTrue("the bar count is one the page can draw: ${r.reinforcement.numBars}", r.reinforcement.numBars in 4..24)
        assertTrue("the design reports a steel area: ${r.reinforcementArea}", r.reinforcementArea > 0.0)
    }

    @Test(timeout = 120_000)
    fun `a section that can be reinforced still finds its layout`() {
        // The screen must not change what is accepted: 400 x 400, ACI, Pu 800 kN, Mx 100 kN.m has a legal layout.
        val r = design(400.0, 400.0, 800.0, 100.0, 0.0)
        assertTrue("a legal layout is found: ${r.reinforcement.numBars} bars", r.reinforcement.numBars in 4..24)
        assertTrue("steel is reported", r.reinforcementArea > 0.0)
    }
}
