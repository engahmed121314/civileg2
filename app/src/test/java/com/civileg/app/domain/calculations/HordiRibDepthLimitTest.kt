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
 * Section: fcu 30 -> f'c 24, fy 420, bw 100 so 3.5 x bw = 350, rib spacing 400 (clear 300 <= 750),
 * topping 70, cover 25, link 8, main bar dia 25, span 5000, Mu 20 kN.m, Vu 15 kN.
 *   h 400 -> stem 330, which the stem reading passes, overall depth 400 > 350 -> outside 9.8.1.3
 *   h 350 -> overall depth 350 = 3.5 x 100, inside the limit; d 312.5, As 171.74 -> 1 phi 16 = 201.06,
 *            phi*Mn 23.36 >= 20, phi*Vc 21.471 >= 15, l/h 14.29 <= 16, so the rib is safe
 */
class HordiRibDepthLimitTest {

    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun aci(h: Double) = ACIJoistSlab().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 100.0, ribSpacing = 400.0,
        totalThickness = h, toppingThickness = 70.0, span = 5000.0,
        designMoment = 20.0, designShear = 15.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    private fun sbc(h: Double) = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 100.0, ribSpacing = 400.0,
        totalThickness = h, toppingThickness = 70.0, span = 5000.0,
        designMoment = 20.0, designShear = 15.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    @Test
    fun `a 330 mm stem under a 70 mm topping still fails on the 400 mm overall depth`() {
        val deep = aci(400.0)
        assertFalse(deep.isSafe)
        assertTrue(deep.warnings.any { it.contains("9.8.1.3") })
        assertTrue(deep.warnings.any { it.contains("9.8.1.8") })
    }

    @Test
    fun `350 mm overall depth on a 100 mm rib sits exactly on the limit and passes`() {
        val atLimit = aci(350.0)
        assertTrue("Unexpected warnings: ${atLimit.warnings}", atLimit.warnings.none { it.contains("9.8.1.3") })
        assertTrue(atLimit.isSafe)
    }

    @Test
    fun `the SBC path uses the same overall depth`() {
        assertTrue(sbc(400.0).warnings.any { it.contains("9.8.1.3") })
        assertTrue(sbc(350.0).warnings.none { it.contains("9.8.1.3") })
    }
}
