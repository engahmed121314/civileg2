package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank wall and base thicknesses are sized by an app rule with no located ECP 203-2025 clause. The page has to print
 * the rule it applied and which branch of it set the number, so these assert the strings the page shows rather than the
 * millimetres alone: the same 250 mm comes from the H/10 rule on one tank and from the minimum on another.
 */
class ECPTankThicknessRuleTest {

    private fun design(heightMm: Double, type: TankType = TankType.RECTANGULAR_GROUND) =
        ECPTank().calculateTank(6000.0, 6000.0, heightMm, heightMm - 300.0, 30.0, 420.0, type, false)

    @Test fun rectangularTankTheRatioRuleGovernsTheWall() {
        val r = design(3000.0)
        assertEquals(300.0, r.wallThickness, 0.0)
        assertTrue(r.thicknessRule.startsWith("t_w = max(H/10, 250 mm)"))
        assertTrue(r.thicknessBasis.startsWith("t_w = max(H/10 = 300, 250) = 300 mm (the H/10 rule governed)"))
    }

    @Test fun shortTankTheMinimumGovernsTheWall() {
        val r = design(2000.0)
        assertEquals(250.0, r.wallThickness, 0.0)
        assertTrue(r.thicknessBasis.startsWith("t_w = max(H/10 = 200, 250) = 250 mm (the 250 mm minimum governed)"))
    }

    @Test fun circularTankTheHover12RuleGovernsTheWall() {
        val r = design(3000.0, TankType.CIRCULAR_GROUND)
        assertEquals(250.0, r.wallThickness, 0.0)
        assertTrue(r.thicknessRule.startsWith("t_w = max(H/12, 200 mm)"))
        assertTrue(r.thicknessBasis.startsWith("t_w = max(H/12 = 250, 200) = 250 mm (the H/12 rule governed)"))
    }

    @Test fun theBaseThicknessCarriesItsOwnBranch() {
        val r = design(3000.0)
        // Ls = 6.0 m: t_f = max(Ls/16 = 375, 250) = 375 mm, already on the 25 mm grid.
        assertTrue(r.thicknessBasis.contains("t_f = max(Ls/16 = 375, 250) = 375 mm (the Ls/16 rule governed)"))
        assertEquals(375.0, r.baseThickness, 0.0)
    }
}
