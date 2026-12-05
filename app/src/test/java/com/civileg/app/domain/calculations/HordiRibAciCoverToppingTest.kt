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
    fun `cover and topping at the minima are safe`() {
        val r = aci(cover = 20.0, topping = 50.0)
        assertTrue("Unexpected warnings: ${r.warnings}", r.warnings.none {
            it.contains("Table 20.6.1.3.1") || it.contains("9.8.3.1")
        })
        assertTrue("cover 20 mm and topping 50 mm are both at their minima and every other check passes, " +
            "so the verdict must be safe; warnings: ${r.warnings}", r.isSafe)
        assertFalse("no check failed, so assessedFailure must not be true", r.assessedFailure == true)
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
        assertTrue("50 mm is the 9.8.3.1 minimum here, so the SBC rib must be safe; warnings: " +
            "${sbc(50.0).warnings}", sbc(50.0).isSafe)
        assertTrue("the same member must read safe on the ACI rib; warnings: ${aci(topping = 50.0).warnings}",
            aci(topping = 50.0).isSafe)
        assertFalse(sbc(45.0).isSafe)
        assertFalse(aci(topping = 45.0).isSafe)
    }
}
