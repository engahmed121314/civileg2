// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI and SBC column moment capacity, against arithmetic done by hand.
 *
 * These are the two capacities the page could not confirm, which kept every ACI and SBC column at "NOT FULLY CHECKED".
 * The case is a 400 x 400 section with 4 Dia 20 bars, fcu 30 (fc' = 0.8 x 30 = 24 N/mm2), fy 420, at a factored axial
 * load of 1000 kN, and the moment is the capacity at that axial load - the number the biaxial review compares the demand
 * against.
 *
 * By hand, ACI:
 *   d' = cover 40 + tie 10 + bar/2 10 = 60 mm; d = 340 mm; two bars each face, As/face = 2 x 314.16 = 628.32 mm2.
 *   0.85 fc' = 20.4 N/mm2, beta1 = 0.85 (fc' = 24 <= 28), phi = 0.65 for a tied column, ecu = 0.003, Es = 200000.
 *   The nominal axial load to match is Pu/phi = 1000/0.65 = 1538.5 kN.
 *   Solving 1538.5e3 = 20.4 x 400 x a + 628.32 (fs' - 20.4) + 628.32 fs, with fs from the strain line and a = 0.85 c,
 *   gives c = 216.58 mm, a = 184.09 mm, the compression bars inside the block (60 < 184) and the tension bars outside
 *   it (340 > 184).
 *   Mn = 20.4 x 400 x 184.09 x (200 - 92.05) + 628.32 (fs' - 20.4)(200 - 60) + 628.32 fs (200 - 340)
 *   phi Mn = 147.81 kN.m.
 *
 * By hand, SBC: the same section with the 50 mm cover the SBC engine uses, so d' = 70 mm, d = 330 mm, and the same
 * equilibrium gives c = 215.73 mm, a = 183.37 mm, phi Mn = 142.66 kN.m.
 *
 * A cover of 20 mm costs 5.15 kN.m of capacity on this section, which is why the two codes are pinned separately.
 */
class ColumnMomentCapacityHandCaseTest {

    private fun design(code: DesignCode) = testCalculatorEngine().designColumn(
        width = 400.0, depth = 400.0, pu = 1000.0, mx = 0.0, my = 0.0,
        fcu = 30.0, fy = 420.0, code = code,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced,
        autoOptimize = false, manualNumBars = 4, preferredDiameter = 20,
        autoIncludeSelfWeight = false
    )

    @Test
    fun `the ACI moment capacity is the hand case`() {
        val r = design(DesignCode.ACI)
        assertNotNull("the capacity is computed at the applied axial load", r.mxCapacity)
        assertEquals("phi Mn at Pu = 1000 kN", 147.81, r.mxCapacity, 0.5)
    }

    @Test
    fun `the SBC moment capacity is the hand case`() {
        val r = design(DesignCode.SBC)
        assertEquals("phi Mn with the 50 mm cover", 142.66, r.mxCapacity, 0.5)
    }

    @Test
    fun `an ACI column with no moment demand is assessed, not left unconfirmed`() {
        val r = design(DesignCode.ACI)
        assertTrue("a placed layout on a hand-checked capacity is a complete assessment", r.assessmentComplete)
    }
}
