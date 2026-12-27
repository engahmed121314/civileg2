// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three states of the minimum shear reinforcement rule, and the shallow depth exemption inside the middle one.
 *
 * SBC 304-CR-18 9.6.3.1: a minimum area of shear reinforcement is required in all regions where Vu > 0.5 phi Vc, except
 * for the cases in its table; for those cases at least the minimum is required where Vu > phi Vc. So:
 *   below 0.5 phi Vc  - no minimum at all;
 *   in the band       - the minimum, unless a row of the table applies;
 *   above phi Vc      - the minimum whatever the table says.
 * Row 1 of the table is a shallow depth, h not more than 250 mm. Rows 2 to 4 need inputs this app does not hold - the
 * thickness of the slab a beam is integral with, a steel fibre concrete declaration, and a one-way joist system - so they
 * are not assessed and the minimum is given for them.
 *
 * The case is one section and one shear capacity, and only Vu and h move, so the three states are the same arithmetic:
 *   fcu 30 -> f'c = 0.8 x 30 = 24 MPa, sqrt = 4.899
 *   b 300, d 194
 *   Vc    = 0.17 x 4.899 x 300 x 194 = 48,470 N = 48.47 kN
 *   phiVc = 0.75 x 48.47 = 36.35 kN, half of it 18.18 kN
 *   Av,min/s = greater of 0.062 x 4.899 x 300 / 420 = 0.2170 and 0.35 x 300 / 420 = 0.2500, x 1000 = 250 mm2/m
 * Above phi Vc at Vu 45: Vs = (45 - 36.35) / 0.75 = 11.53 kN, its own steel 11,533 / (420 x 194) x 1000 = 141.5 mm2/m,
 * which the 250 mm2/m minimum exceeds, so the row is 250 and still not zero - that is the point of the third state.
 */
class AciShearMinimumExemptionTest {
    private val beam = ACIBeam()
    private val fcu = 30.0
    private val fy = 420.0
    private val b = 300.0
    private val d = 194.0

    private fun shear(vuKn: Double, hMm: Double) = beam.calculateShearReinforcement(
        fcu = fcu, fy = fy, width = b, effectiveDepth = d, designShear = vuKn, axialLoad = 0.0,
        loadCombination = LoadCombination.DEAD_LIVE, totalDepthMm = hMm
    )

    private val minAvS = 250.0

    @Test
    fun belowHalfOfPhiVcNoMinimumIsRequired() {
        // Vu 15 kN against 0.5 phi Vc = 18.18 kN: no minimum, and the shallow depth row is not what decided it.
        val r = shear(15.0, 250.0)
        assertEquals(0.0, r.requiredShearReinforcement, 1e-9)
        assertTrue(r.codeNotes.none { it.contains("9.6.3.1") })
    }

    @Test
    fun insideTheBandAShallowSectionIsExempt() {
        // Vu 25 kN sits between 18.18 and 36.35 kN, where the table applies. h = 250 is row 1.
        val r = shear(25.0, 250.0)
        assertEquals(0.0, r.requiredShearReinforcement, 1e-9)
        assertTrue(r.codeNotes.toString(), r.codeNotes.any { it.contains("9.6.3.1") && it.contains("250") })
    }

    @Test
    fun insideTheBandTheSameSectionTenMillimetresDeeperGetsTheMinimum() {
        // The control for the case above: same b, d, fcu, fy and Vu, only h moves to 260, and the minimum comes back.
        val r = shear(25.0, 260.0)
        assertEquals(minAvS, r.requiredShearReinforcement, 1e-6)
        assertTrue(r.warnings.toString(), r.warnings.any { it.contains("9.6.3.1") })
    }

    @Test
    fun abovePhiVcTheMinimumIsRequiredWhateverTheDepth() {
        // Vu 45 kN is over phi Vc = 36.35 kN, so the table does not reach it and a 250 mm section is not exempt.
        val r = shear(45.0, 250.0)
        assertTrue("required ${r.requiredShearReinforcement}", r.requiredShearReinforcement > 0.0)
        assertEquals(minAvS, r.requiredShearReinforcement, 1e-6)
    }

    @Test
    fun anUnknownDepthIsNotTreatedAsExempt() {
        // A caller that does not pass h gets the minimum: a row that cannot be shown to hold is not applied.
        val r = beam.calculateShearReinforcement(
            fcu = fcu, fy = fy, width = b, effectiveDepth = d, designShear = 25.0, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(minAvS, r.requiredShearReinforcement, 1e-6)
        // And it says so as an absence: no depth was entered, so no depth is measured, and a note reading "0 mm" would
        // be reporting a section nobody supplied.
        assertTrue(r.warnings.toString(), r.warnings.any { it.contains("not supplied") })
        assertTrue(r.warnings.toString(), r.warnings.none { it.contains("0 mm") })
    }
}
