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
 * Table 20.6.1.3.1 sets the cover to the links for a joist not exposed to weather. It is a code
 * minimum, so a member below it does not comply and the page cannot report it SAFE with the shortfall
 * in the warning list. Cover 15 mm also raises d, so no strength check is weakened by the case below:
 * any failure it reports is the cover.
 *
 * Section: fcu 30, fy 420, rib width 150, rib spacing 400 (clear 250, so 1/12 = 20.8 and the 50 mm topping
 * governs), h 350, topping 70, span 4000, Mu 10 kN.m, Vu 5 kN, link 8, main bar 25, deformed, simply
 * supported, ordinary loading. The rib is 150 mm because a 100 mm rib with 20 mm cover and an 8 mm link
 * leaves 44 mm, which holds one bar per row, and BeamBarLayout refuses a single-bar row on every code
 * (see HordiRibBarLayoutRuleTest). At 150 mm the usable width is 94 mm and three bars fit a row.
 */
class HordiRibCoverVerdictTest {
    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun sbc(cover: Double) = SBCHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 400.0,
        totalThickness = 350.0, toppingThickness = 70.0, span = 4000.0,
        designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = cover, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = ordinary)

    @Test
    fun `cover at the Table 20_6_1_3_1 minimum is safe`() {
        val r = sbc(20.0)
        assertTrue("Unexpected warnings: ${r.warnings}", r.warnings.none { it.contains("Table 20.6.1.3.1") })
        assertTrue("cover 20 mm is the Table 20.6.1.3.1 minimum and the rib holds two bars per row, so the " +
            "verdict must be safe; warnings: ${r.warnings}", r.isSafe)
        assertFalse("no check failed, so assessedFailure must not be true", r.assessedFailure == true)
    }

    @Test
    fun `cover below the minimum fails the verdict, not only the warning`() {
        val r = sbc(15.0)
        assertTrue(r.warnings.any { it.contains("Table 20.6.1.3.1") })
        // No strength, layout or deflection warning, so the failure can only be the cover.
        assertTrue("Unexpected strength warning: ${r.warnings}", r.warnings.none {
            it.startsWith("Flexure:") || it.startsWith("Shear:") || it.contains("do not fit") ||
                it.contains("Compression failure") || it.contains("Deflection") || it.contains("Adopted main bars") ||
                it.contains("9.8.1.")
        })
        assertFalse("cover 15 mm is below the Table 20.6.1.3.1 minimum of 20 mm and must not report SAFE", r.isSafe)
        assertTrue(r.assessedFailure == true)
    }
}
