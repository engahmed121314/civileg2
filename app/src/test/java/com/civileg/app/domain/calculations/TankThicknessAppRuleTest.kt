package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC and ACI tank pages size the wall at max(H/12, 200 mm) and the base at max(B/10, 250 mm), which is an app rule
 * with no located clause in either code. Their Code Scope row used to list "H/12 sizing" among the rules it disclaimed
 * while the engine applied it, so the page disclaimed the very rule that set the thickness. These assert the strings
 * the page now prints: the rule, and the branch of it that governed this tank.
 */
class TankThicknessAppRuleTest {

    private fun sbc(heightMm: Double) =
        SBCTank().calculateTank(6000.0, 6000.0, heightMm, heightMm - 300.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)

    private fun aci(heightMm: Double) =
        ACITank().calculateTank(6000.0, 6000.0, heightMm, heightMm - 300.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)

    @Test fun sbcTheRatioRuleGovernsTheWall() {
        val r = sbc(3000.0)
        assertEquals(250.0, r.wallThickness, 0.0)
        assertEquals("t_w = max(H/12, 200 mm); t_f = max(B/10, 250 mm)", r.thicknessRule)
        assertTrue(r.thicknessBasis.startsWith("t_w = max(H/12 = 250, 200) = 250 mm (the H/12 rule governed)"))
    }

    @Test fun sbcTheMinimumGovernsAShortWall() {
        val r = sbc(1800.0)
        assertEquals(200.0, r.wallThickness, 0.0)
        assertTrue(r.thicknessBasis.startsWith("t_w = max(H/12 = 150, 200) = 200 mm (the 200 mm minimum governed)"))
    }

    @Test fun sbcTheRuleAndTheMinimumCanAgree() {
        val r = sbc(2400.0)
        assertEquals(200.0, r.wallThickness, 0.0)
        assertTrue(r.thicknessBasis.startsWith("t_w = max(H/12 = 200, 200) = 200 mm (the rule and the minimum give the same thickness)"))
    }

    @Test fun sbcTheRoundingToTheGridIsNamed() {
        val r = sbc(2600.0)
        // H/12 = 216.67 -> 225 mm on the 25 mm grid.
        assertEquals(225.0, r.wallThickness, 0.0)
        assertTrue(r.thicknessBasis.startsWith("t_w = max(H/12 = 217, 200) = 217 mm, rounded up to 225 mm (the H/12 rule governed)"))
    }

    @Test fun sbcTheBaseCarriesItsOwnBranch() {
        val r = sbc(3000.0)
        assertTrue(r.thicknessBasis.contains("t_f = max(B/10 = 600, 250) = 600 mm (the B/10 rule governed)"))
        assertEquals(600.0, r.baseThickness, 0.0)
    }

    @Test fun aciCarriesTheSameRuleAndItsBranch() {
        val r = aci(3000.0)
        assertEquals(250.0, r.wallThickness, 0.0)
        assertEquals("t_w = max(H/12, 200 mm); t_f = max(B/10, 250 mm)", r.thicknessRule)
        assertTrue(r.thicknessBasis.startsWith("t_w = max(H/12 = 250, 200) = 250 mm (the H/12 rule governed)"))
    }

    @Test fun theScopeRowNoLongerDisclaimsTheRuleThePageApplies() {
        val r = sbc(3000.0)
        val scope = r.safetyChecks.first { it.name == "Code Scope" }
        assertTrue(scope.description.contains("app rule this page applies"))
        assertTrue(scope.description.contains("max(H/12, 200 mm)"))
        assertTrue(!scope.description.contains("liquid-face cover, H/12 sizing"))
        val a = aci(3000.0).safetyChecks.first { it.name == "Code Scope" }
        assertTrue(a.description.contains("app rule this page applies"))
        assertTrue(a.description.contains("max(H/12, 200 mm)"))
        assertTrue(!a.description.contains("liquid-face cover, H/12 sizing"))
    }
}
