// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.sbc.SBCHordiSlabDesign
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 9.8.3.1: the slab over the ribs is at least the greater of 1/12 the clear distance between ribs and
 * 50 mm. It is a code minimum, so it gates the verdict. With rib width 150 and rib spacing 400 the
 * clear distance is 250, 1/12 of it 20.8, so 50 mm governs and 45 mm fails. The rib is 150 mm so the
 * section can hold two bars per row at 25 mm cover; a 100 mm rib cannot (HordiRibBarLayoutRuleTest).
 *
 * The rest of the section is unchanged between the two cases: fcu 30, fy 420, h 350, span 4000,
 * Mu 10 kN.m, Vu 5 kN, cover 25, link 8, main bar 25, deformed, simply supported, ordinary loading.
 */
class HordiRibToppingVerdictTest {
    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun sbc(topping: Double) = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 400.0,
        totalThickness = 350.0, toppingThickness = topping, span = 4000.0,
        designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    @Test
    fun `a topping at the 9_8_3_1 minimum is not a failure`() {
        val r = sbc(50.0)
        assertTrue("Unexpected warnings: ${r.warnings}", r.warnings.none { it.contains("9.8.3.1") })
        HordiPolicyAssertions.assertIncompleteNotCertified(r, "50 mm is the 9.8.3.1 minimum here")
    }

    @Test
    fun `a topping below the minimum fails the verdict, not only the warning`() {
        val r = sbc(45.0)
        assertTrue(r.warnings.any { it.contains("9.8.3.1") })
        // Nothing but the topping warning: the failure can only be the topping.
        assertTrue("Unexpected strength warning: ${r.warnings}", r.warnings.none {
            it.startsWith("Flexure:") || it.startsWith("Shear:") || it.contains("do not fit") ||
                it.contains("Compression failure") || it.contains("Deflection") || it.contains("Adopted main bars") ||
                it.contains("9.8.1.") || it.contains("Table 20.6.1.3.1")
        })
        assertFalse("a topping below 9.8.3.1 must not report SAFE", r.isSafe)
        assertTrue(r.assessedFailure == true)
    }
}
