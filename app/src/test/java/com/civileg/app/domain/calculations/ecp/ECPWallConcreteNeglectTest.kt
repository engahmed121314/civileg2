// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The concrete term of Eq 6-65 falls on the neglected side at the threshold, not below it.
 *
 * ECP 203-2025 6-8-3-5 ج neglects the concrete shear resistance of a ductile wall when the maximum
 * axial compression under the earthquake combination is NOT LESS THAN 0.05 fcu Ac. The engine had the condition
 * inverted - it credited the concrete term above the threshold and withheld it below - which is the wrong branch on
 * the common case: a 200 x 3000 mm wall at fcu 30 crosses the 900 kN threshold under ordinary gravity load, so most
 * walls took the branch the print forbids. `58d6196d3` put the condition right; this pins it so it cannot come back.
 *
 * The three cases are the two sides and the threshold itself, because the print puts the threshold on the neglected
 * side and an off-by-one at a boundary is the shape the inversion would return as.
 */
class ECPWallConcreteNeglectTest {

    private val fcu = 30.0
    private val hw = 3000.0
    private val lw = 3000.0
    private val gc = 1.5
    private val ac = lw * 200.0                      // 200 mm thick, 3000 mm long: gross area in mm2
    private val threshold = 0.05 * fcu * ac          // N: 900 kN, the print's own boundary

    private fun concreteTerm(nuN: Double): Double =
        ECP2025WallShear.ductileConcreteStress(fcu, hw, lw, nuN, ac, gc)

    @Test
    fun `the concrete term is credited below the threshold and neglected at and above it`() {
        val credited = 0.9 * ECP2025WallShear.alphaC(hw, lw) * kotlin.math.sqrt(fcu / gc)
        assertTrue("the case must sit below the threshold to mean anything", threshold > 1.0)
        assertEquals("below 0.05 fcu Ac the print credits the concrete term", credited, concreteTerm(threshold - 1.0), 1e-12)
        assertEquals("at the threshold the print neglects it", 0.0, concreteTerm(threshold), 0.0)
        assertEquals("above the threshold the print neglects it", 0.0, concreteTerm(threshold + 1.0), 0.0)
    }

    @Test
    fun `a wall at ordinary gravity load lands on the neglected side`() {
        // A 200 x 3000 mm wall at fcu 30: the threshold is 900 kN, and a wall carrying 1200 kN is ordinary, not extreme.
        assertEquals("1200 kN is above the 900 kN threshold for this wall", 0.0, concreteTerm(1200.0 * 1000.0), 0.0)
        // And the same wall lightly loaded keeps its concrete term: the two branches are both reachable.
        assertTrue("600 kN is below the threshold, so the term is credited", concreteTerm(600.0 * 1000.0) > 0.0)
    }
}
