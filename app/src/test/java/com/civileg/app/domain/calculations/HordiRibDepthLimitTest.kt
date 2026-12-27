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
 * Hand checks for 9.8.1.3, "Overall depth of ribs shall not exceed 3.5 times the minimum width",
 * read as the full rib depth h and not as the stem below the topping.
 *
 * Section: fcu 30 -> f'c 24, fy 420, bw 150 so 3.5 x bw = 525, rib spacing 400 (clear 250 <= 750),
 * topping 70, cover 25, link 8, main bar dia 25, span 5000, Mu 20 kN.m, Vu 15 kN.
 *   h 600 -> stem 530, which the stem reading passes, overall depth 600 > 525 -> outside 9.8.1.3
 *   h 525 -> overall depth 525 = 3.5 x 150, inside the limit; d = 525 - 25 - 8 - 12.5 = 479.5,
 *            As,min = 0.0033333 x 150 x 479.5 = 239.75 governs -> 2 phi 14 = 307.88,
 *            phi*Mn 54.9 >= 20, phi*Vc 49.4 >= 15, l/h 9.52 <= 16, so nothing fails
 *            (the page still reads INCOMPLETE on the unassessed deflection, HordiPolicyAssertions)
 * The rib is 150 mm because a 100 mm rib cannot hold two bars per row at 20 mm cover and an 8 mm link,
 * and BeamBarLayout refuses a single-bar row on every code (HordiRibBarLayoutRuleTest).
 */
class HordiRibDepthLimitTest {

    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun aci(h: Double) = ACIJoistSlab().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 400.0,
        totalThickness = h, toppingThickness = 70.0, span = 5000.0,
        designMoment = 20.0, designShear = 15.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    private fun sbc(h: Double) = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 400.0,
        totalThickness = h, toppingThickness = 70.0, span = 5000.0,
        designMoment = 20.0, designShear = 15.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    @Test
    fun `a 530 mm stem under a 70 mm topping still fails on the 600 mm overall depth`() {
        val deep = aci(600.0)
        assertFalse(deep.isSafe)
        assertTrue(deep.warnings.any { it.contains("9.8.1.3") })
        assertTrue(deep.warnings.any { it.contains("9.8.1.8") })
    }

    @Test
    fun `525 mm overall depth on a 150 mm rib sits exactly on the limit and fails nothing`() {
        val atLimit = aci(525.0)
        assertTrue("Unexpected warnings: ${atLimit.warnings}", atLimit.warnings.none { it.contains("9.8.1.3") })
        HordiPolicyAssertions.assertIncompleteNotCertified(atLimit, "525 mm is exactly 3.5 x 150")
    }

    @Test
    fun `the SBC path uses the same overall depth`() {
        assertTrue(sbc(600.0).warnings.any { it.contains("9.8.1.3") })
        assertTrue(sbc(525.0).warnings.none { it.contains("9.8.1.3") })
    }
}
