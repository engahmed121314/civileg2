// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIJoistSlab
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.sbc.SBCHordiSlabDesign
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI rib carries the same two code minima the SBC rib now carries, so the same member does not
 * pass on one page and fail on the other:
 *   - Table 20.6.1.3.1, cover 20 mm for a slab or joist not exposed to weather, Dia 36 bar and smaller;
 *   - 9.8.3.1, slab over the ribs at least the greater of 1/12 the clear distance between ribs and
 *     50 mm. This page designs the 9.8.3 case: no filler-shell credit and no filler-type input, so the
 *     40 mm allowance of 9.8.2.1.1 with permanent structural fillers is not assumed.
 *
 * Section: fcu 30, fy 420, rib width 150, rib spacing 400 (clear 250, 1/12 = 20.8, so 50 mm governs),
 * h 350, span 4000, Mu 10 kN.m, Vu 5 kN, link 8, main bar 25, deformed, simply supported. The rib is
 * 150 mm because a 100 mm rib cannot hold two bars per row at 20 mm cover and an 8 mm link, and
 * BeamBarLayout refuses a single-bar row on every code (HordiRibBarLayoutRuleTest).
 */
class HordiRibAciCoverToppingTest {
    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun aci(cover: Double = 25.0, topping: Double = 70.0) = ACIJoistSlab().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 400.0,
        totalThickness = 350.0, toppingThickness = topping, span = 4000.0,
        designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = cover, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    private fun sbc(topping: Double) = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 400.0,
        totalThickness = 350.0, toppingThickness = topping, span = 4000.0,
        designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    private fun assertNothingElseWarns(warnings: List<String>) {
        assertTrue("Unexpected warning: $warnings", warnings.none {
            it.startsWith("Flexure:") || it.startsWith("Shear:") || it.contains("do not fit") ||
                it.contains("Compression failure") || it.contains("Deflection") || it.contains("9.8.1.")
        })
    }

    @Test
    fun `cover and topping at the minima are not failures`() {
        val r = aci(cover = 20.0, topping = 50.0)
        assertTrue("Unexpected warnings: ${r.warnings}", r.warnings.none {
            it.contains("Table 20.6.1.3.1") || it.contains("9.8.3.1")
        })
        HordiPolicyAssertions.assertIncompleteNotCertified(r,
            "cover 20 mm and topping 50 mm are both at their minima on the ACI rib")
    }

    @Test
    fun `cover below Table 20_6_1_3_1 fails the ACI verdict`() {
        val r = aci(cover = 15.0)
        assertTrue(r.warnings.any { it.contains("Table 20.6.1.3.1") })
        assertNothingElseWarns(r.warnings.filterNot { it.contains("Table 20.6.1.3.1") })
        assertFalse("cover below Table 20.6.1.3.1 must not report SAFE", r.isSafe)
        assertTrue(r.assessedFailure == true)
    }

    @Test
    fun `a topping below 9_8_3_1 fails the ACI verdict`() {
        val r = aci(topping = 45.0)
        assertTrue(r.warnings.any { it.contains("9.8.3.1") })
        assertNothingElseWarns(r.warnings.filterNot { it.contains("9.8.3.1") })
        assertFalse("a topping below 9.8.3.1 must not report SAFE", r.isSafe)
        assertTrue(r.assessedFailure == true)
    }

    @Test
    fun `the same topping decides both engines the same way`() {
        val sbcAt = sbc(50.0)
        val aciAt = aci(topping = 50.0)
        assertTrue("Unexpected warnings: ${sbcAt.warnings}", sbcAt.warnings.none { it.contains("9.8.3.1") })
        assertTrue("Unexpected warnings: ${aciAt.warnings}", aciAt.warnings.none { it.contains("9.8.3.1") })
        HordiPolicyAssertions.assertIncompleteNotCertified(sbcAt, "50 mm topping on the SBC rib")
        HordiPolicyAssertions.assertIncompleteNotCertified(aciAt, "50 mm topping on the ACI rib")
        // Below the minimum both codes fail the section, so neither is merely incomplete.
        assertFalse(sbc(45.0).isSafe)
        assertFalse(aci(topping = 45.0).isSafe)
        assertTrue("a topping below 9.8.3.1 is a failed check on the SBC rib", sbc(45.0).assessedFailure == true)
        assertTrue("a topping below 9.8.3.1 is a failed check on the ACI rib", aci(topping = 45.0).assessedFailure == true)
    }
}
