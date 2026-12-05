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
 * 9.8.1.2, 9.8.1.3 and 9.8.1.4 are joist-construction limits, so they gate the verdict and not only the
 * warning list: 9.8.1.8 sends a member outside them to slab-and-beam design, which this page cannot
 * report as SAFE. Each out-of-limit case below also asserts that no flexure, shear, layout or
 * deflection warning is present, so a FALSE verdict can only come from the geometry.
 *
 * Section held fixed unless a test overrides it: fcu 30, fy 420, span 4000, Mu 10 kN.m, Vu 5 kN,
 * topping 70, cover 25, link 8, main bar 25, deformed, simply supported, ordinary loading.
 */
class HordiRibGeometryVerdictTest {
    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun sbc(ribWidth: Double = 100.0, ribSpacing: Double = 400.0, h: Double = 350.0) =
        SBCHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = ribWidth, ribSpacing = ribSpacing,
            totalThickness = h, toppingThickness = 70.0, span = 4000.0,
            designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
            coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
            barBondClass = BarBondClass.DEFORMED,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = ordinary)

    private fun aci(ribWidth: Double = 100.0, ribSpacing: Double = 400.0, h: Double = 350.0) =
        ACIJoistSlab().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = ribWidth, ribSpacing = ribSpacing,
            totalThickness = h, toppingThickness = 70.0, span = 4000.0,
            designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
            coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 25.0,
            barBondClass = BarBondClass.DEFORMED,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = ordinary)

    /** No strength, layout or deflection warning: any failure left is the geometry. */
    private fun assertOnlyGeometryWarns(warnings: List<String>) {
        assertTrue("Unexpected strength warning: $warnings", warnings.none {
            it.startsWith("Flexure:") || it.startsWith("Shear:") || it.contains("do not fit") ||
                it.contains("Compression failure") || it.contains("Deflection") || it.contains("Adopted main bars")
        })
    }

    @Test
    fun `a rib inside all three limits is safe in both engines`() {
        val s = sbc()
        assertTrue("Unexpected warnings: ${s.warnings}", s.warnings.none { it.contains("9.8.1.") })
        assertTrue(s.isSafe)
        assertFalse(s.assessedFailure == true)
        val a = aci()
        assertTrue("Unexpected warnings: ${a.warnings}", a.warnings.none { it.contains("9.8.1.") })
        assertTrue(a.isSafe)
    }

    @Test
    fun `overall depth above 3_5 times the rib width fails the verdict, not only the warning`() {
        val r = sbc(h = 400.0) // 3.5 x 100 = 350, so 400 is outside 9.8.1.3
        assertTrue(r.warnings.any { it.contains("9.8.1.3") })
        assertOnlyGeometryWarns(r.warnings)
        assertFalse("depth outside 9.8.1.3 must not report SAFE", r.isSafe)
        assertTrue(r.assessedFailure == true)
        assertFalse(aci(h = 400.0).isSafe) // the ACI rib already gates on the same limit
    }

    @Test
    fun `rib width below 100 mm fails the verdict`() {
        val r = sbc(ribWidth = 90.0, h = 300.0) // 3.5 x 90 = 315, so the depth stays inside 9.8.1.3
        assertTrue(r.warnings.any { it.contains("9.8.1.2") })
        assertTrue(r.warnings.none { it.contains("9.8.1.3") })
        assertOnlyGeometryWarns(r.warnings)
        assertFalse("rib width below 9.8.1.2 must not report SAFE", r.isSafe)
        assertTrue(r.assessedFailure == true)
        assertFalse(aci(ribWidth = 90.0, h = 300.0).isSafe)
    }

    @Test
    fun `clear spacing above 750 mm fails the verdict`() {
        val r = sbc(ribSpacing = 900.0) // clear spacing 900 - 100 = 800 > 750
        assertTrue(r.warnings.any { it.contains("9.8.1.4") })
        assertOnlyGeometryWarns(r.warnings)
        assertFalse("clear spacing above 9.8.1.4 must not report SAFE", r.isSafe)
        assertTrue(r.assessedFailure == true)
        assertFalse(aci(ribSpacing = 900.0).isSafe)
    }
}
