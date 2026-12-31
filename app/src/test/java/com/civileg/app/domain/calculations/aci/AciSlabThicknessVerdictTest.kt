package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI slab verdict must come from a comparison that can fail.
 *
 * Two sites returned a verdict nothing stood behind: the one-way design compared the provided thickness to nothing,
 * and the ribbed topping echoed the provided thickness back as its own requirement and returned isSafe = true by
 * construction. Each case below is a slab that is adequate on flexure and shear and fails only the thickness rule, so
 * it goes red if either site goes back to returning true without comparing.
 *
 * Table 7.3.1.1, simply supported, fy 420 (modifier 0.4 + 420/700 = 1.0): 6000 / 20 = 300 mm.
 */
class AciSlabThicknessVerdictTest {

    private val aci = ACISlab()

    @Test
    fun `a one-way slab thinner than Table 7_3_1_1 requires is not safe`() {
        val r = aci.designOneWaySlab(
            fcu = 30.0, fy = 420.0, slabThickness = 200.0, clearSpan = 6000.0,
            designMoment = 20.0, designShear = 20.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals("the row must carry the requirement, not the provided thickness: ${r.minThickness}",
            300.0, r.minThickness, 0.01)
        assertFalse("200 mm against a 300 mm requirement must not read safe", r.isSafe)
        assertTrue("and the refusal must say which table it came from: ${r.warnings}",
            r.warnings.any { it.contains("7.3.1.1") && it.contains("300") && it.contains("200") })
    }

    @Test
    fun `the same slab at the table thickness is safe`() {
        val r = aci.designOneWaySlab(
            fcu = 30.0, fy = 420.0, slabThickness = 300.0, clearSpan = 6000.0,
            designMoment = 20.0, designShear = 20.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals("300 mm is exactly the requirement", 300.0, r.minThickness, 0.01)
        assertTrue("flexure, shear and thickness all pass at 300 mm: ${r.warnings}", r.isSafe)
    }

    @Test
    fun `the fy modifier moves the requirement with the steel`() {
        val r = aci.designOneWaySlab(
            fcu = 30.0, fy = 500.0, slabThickness = 250.0, clearSpan = 5000.0,
            designMoment = 15.0, designShear = 15.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        // 5000 / 20 = 250, times (0.4 + 500/700) = 0.4 + 0.7143 = 1.1143 -> 278.6 mm.
        assertEquals("the fy modifier is the printed one, not min(1, 420/fy): ${r.minThickness}",
            278.57, r.minThickness, 0.05)
        assertFalse("250 mm provided against 278.6 mm required must not read safe", r.isSafe)
    }

    @Test
    fun `a ribbed topping thinner than Table 7_3_1_1 requires is not safe`() {
        val r = ACIAdvancedSlab(com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER).designToppingSlab(
            toppingThickness = 15.0, fcPrime = 24.0, fy = 420.0, wu = 10.0, ribSpacing = 600.0
        )
        // 600 / 28 = 21.43 mm required over the ribs, continuous.
        assertEquals("the topping row must carry the requirement: ${r.minThickness}", 21.43, r.minThickness, 0.05)
        assertFalse("15 mm topping against 21.4 mm required must not read safe", r.isSafe)
        assertTrue("and the refusal names the table: ${r.warnings}",
            r.warnings.any { it.contains("7.3.1.1") })
    }

    @Test
    fun `a ribbed topping at the table thickness with a shear it can carry is safe`() {
        val r = ACIAdvancedSlab(com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER).designToppingSlab(
            toppingThickness = 60.0, fcPrime = 24.0, fy = 420.0, wu = 10.0, ribSpacing = 600.0
        )
        assertEquals("60 mm against a 21.4 mm requirement", 21.43, r.minThickness, 0.05)
        assertTrue("thickness and shear both pass at 60 mm: ${r.warnings}", r.isSafe)
    }

    @Test
    fun `a ribbed topping that cannot carry its shear into the rib is not safe`() {
        // 60 mm of topping carries 0.75 x 0.17 x sqrt(24) x 37 = 23.1 kN/m; 300 kN/m2 over a 0.6 m rib spacing puts
        // 90 kN/m into the rib at the support.
        val r = ACIAdvancedSlab(com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER).designToppingSlab(
            toppingThickness = 60.0, fcPrime = 24.0, fy = 420.0, wu = 300.0, ribSpacing = 600.0
        )
        assertFalse("Vu 90 kN/m against phiVc 23.1 kN/m must not read safe", r.isSafe)
        assertTrue("and the refusal names the shear clause: ${r.warnings}",
            r.warnings.any { it.contains("22.5.5.1") })
    }
}
