// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.deepbeam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The ECP lane's concrete shear and steel strength, pinned to the code's own arithmetic.
 *
 * Two defects are fixed here and both are numbers, not wording:
 *  - the concrete shear stress was 0.24 sqrt(fcu/gamma_c). ECP 203 Eq 4-29 prints 0.16 sqrt(fcu/gamma_c); 0.24 is Eq
 *    4-39, the ceiling on what bent-up bars may be credited with, and it was being used as a concrete resistance - 50 per
 *    cent more concrete shear than the code prints, on a page that disagreed with the live beam page on the same section.
 *  - the tie steel and the stirrup steel both took the full fy where ECP divides steel by gamma_s = 1.15: the tie asked
 *    for 1/1.15 of the steel the code does, and the stirrup contribution was 15 per cent strong.
 *
 * The worked case, so a reader can redo it: 300 x 900, fcu 25, fy 400, span 2.0 m, 20 dead + 20 live kN/m, clear cover 80,
 * bearing plate 300 mm, stirrup 157 mm2 at 150 mm, no tie steel provided. d = 900 - 80 - 10 = 810 mm.
 *   self weight 300 x 900 x 25 / 1e6 = 6.75 kN/m
 *   wu = 1.4 (20 + 6.75) + 1.6 x 20 = 37.45 + 32 = 69.45 kN/m
 *   V  = wu L / 2 = 69.45 kN
 *   theta = atan(810 / 1000) = 39.01 deg, tan = 0.8100, so the tie force is V / tan = 85.74 kN
 *   tie width 2 (80 + 10) = 180 mm, strut width 180 cos + 300 sin = 328.7 mm, strut area 300 x 328.7 = 98,609 mm2
 *   Vc = 0.16 sqrt(25/1.5) x 300 x 810 = 158.73 kN   (was 0.24: 238.09 kN)
 *   Vs = 157 x (400/1.15) x 810 / 150 = 294.89 kN   (was with full fy: 339.12 kN)
 *   section shear = 453.62 kN against a strut capacity of 1386.2 kN, so the section governs: 453.6 kN (was 577.2 kN)
 *   tie steel = 85.74e3 / (1.0 x 400/1.15) = 246.5 mm2        (was 214.4 mm2)
 */
class DeepBeamEcpShearAndSteelFactorsTest {

    private val worked = DeepBeamInput(
        code = DeepBeamCode.ECP, span = 2.0, width = 300.0, depth = 900.0, fcu = 25.0, fy = 400.0,
        deadLoad = 20.0, liveLoad = 20.0, clearCover = 80.0, bearingPlateWidth = 300.0,
        providedTieArea = 0.0, providedStirrupArea = 157.0, stirrupSpacing = 150.0
    )

    @Test
    fun theWorkedEcpCaseFollowsTheCodesOwnArithmetic() {
        val r = DeepBeamDesign().design(worked)
        assertEquals("V = 1.4 (20 + 6.75) + 1.6 x 20, over half the span", 69.45, r.factoredShear, 1e-6)
        assertEquals("theta = atan(810 / 1000)", 39.01, r.strutAngleDeg, 0.01)
        assertEquals("tie force = V / tan theta", 85.74, r.tieForce, 0.01)
        // The two corrected numbers. A change that puts either factor back is a red here, not a quiet drift.
        assertEquals("tie steel at fy / 1.15", 246.5, r.tieAreaRequired, 0.1)
        assertEquals("section shear with 0.16 sqrt(fcu/1.5) and fy / 1.15 on the links", 453.6, r.shearCapacity, 0.1)
    }

    @Test
    fun theConcreteStressIsTheOneTheCodePrintsAndNotTheBentUpCap() {
        // The two constants, read off the worked case: Vc = 0.16 sqrt(25/1.5) x 300 x 810 = 158.73 kN against the
        // 238.09 the 0.24 form gives. The difference is what a reader would have been shown as concrete capacity.
        val vc = 0.16 * sqrt(25.0 / 1.5) * 300.0 * 810.0 / 1000.0
        assertEquals(158.73, vc, 0.01)
        val r = DeepBeamDesign().design(worked)
        // The section governs this case, so the capacity is Vc + Vs: 158.73 + 294.89.
        assertEquals(vc + 294.89, r.shearCapacity, 0.1)
    }

    @Test
    fun theAciLaneKeepsItsOwnFactors() {
        // ACI has no gamma_s on the steel side - its factor is the phi it already applies - so the correction must not
        // reach it. Same section on the ACI code: Vc = 0.17 sqrt(f'c) bw d with f'c = 0.8 fcu, the links take the full
        // fy, and the sum is multiplied by phi 0.75.
        val r = DeepBeamDesign().design(worked.copy(code = DeepBeamCode.ACI))
        val fcRef = 0.8 * 25.0
        val vc = 0.17 * sqrt(fcRef) * 300.0 * 810.0 / 1000.0
        val vs = 157.0 * 400.0 * 810.0 / 150.0 / 1000.0
        val phiVn = 0.75 * (vc + vs)
        assertTrue("the ACI capacity must be positive", r.shearCapacity > 0.0)
        assertEquals(phiVn, r.shearCapacity, 0.1)
    }
}
