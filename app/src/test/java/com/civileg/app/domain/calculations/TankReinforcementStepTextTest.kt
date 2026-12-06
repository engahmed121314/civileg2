package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Steps 4 and 5 of the tank page print the reinforcement method the selected engine runs.
 *
 * Hand read of the five paths, from the engines:
 *  - ECP rectangular wall and ECP rectangular base both design through ECPTank.designWaterFlexure:
 *    K = Mu/(fcu b d^2) with b = 1000 mm/m, z = d(0.5 + sqrt(0.25 - K/0.893)), As = Mu/(beta_cr fy/gamma_s z),
 *    floored at As,min. beta_cr is the crack-control factor (Tables 4-14/4-15).
 *  - ECP circular base (ECPTank.designBase): the same K method, As = Mu/((fy/gamma_s) z), no beta_cr.
 *  - ECP circular wall (ECPTank.designCircularWall): the reported area is hoop steel,
 *    As = T gamma_Q 1000/(fy/gamma_s) with T = gamma_w hW R, floored at rho_min b t. No moment, no lever arm.
 *  - ACI and SBC walls and base: Rn = Mu/(phi b d^2), rho = (0.85 f'c/fy)(1 - sqrt(1 - 2Rn/(0.85 f'c))) with
 *    f'c = 0.8 fcu, As = max(rho b d, As,min).
 *  - ACI and SBC circular wall: hoop steel, As = T/(phi fy), floored at the transverse minimum.
 *  - The one text every code and shape printed, "As = M / (0.87fy j d)", describes a method none of them run.
 *
 * No engine number changes in this commit: astRequired and astProvided are untouched and are pinned by
 * ECPTankTest / ACITankTest. This test pins the formula text and the code the engine itself reported.
 */
class TankReinforcementStepTextTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** Step 4 and step 5 formulas of one tank, plus the code the engine put on the result. */
    private fun steps(code: DesignCode, circular: Boolean): Pair<DesignCode, Pair<String, String>> {
        val type = if (circular) CalculatorEngine.TankType.CIRCULAR_GROUND
                   else CalculatorEngine.TankType.RECTANGULAR_GROUND
        val res = engine.designTank(
            type = type, capacity = 50.0, heightM = 3.0, fcu = 25.0, fy = 360.0, code = code
        )
        val wall = res.calculationSteps.firstOrNull { it.stepNumber == 4 }
            ?: error("$code circular=$circular: the page prints no step 4")
        val base = res.calculationSteps.firstOrNull { it.stepNumber == 5 }
            ?: error("$code circular=$circular: the page prints no step 5")
        assertEquals("$code: step 4 is the wall row", "Wall Reinforcement", wall.title)
        assertEquals("$code: step 5 is the base row", "Base Reinforcement", base.title)
        assertTrue("$code: the wall row chose no bars", res.wallReinforcement.numBars > 0 && res.wallReinforcement.diameter > 0)
        assertTrue("$code: the base row chose no bars", res.baseReinforcement.numBars > 0 && res.baseReinforcement.diameter > 0)
        return res.code to (wall.formula to base.formula)
    }

    @Test
    fun `ECP rectangular wall and base print the beta_cr K method`() {
        val (reported, f) = steps(DesignCode.ECP, circular = false)
        assertEquals("the ECP result must be the ECP engine's", DesignCode.ECP, reported)
        for (formula in listOf(f.first, f.second)) {
            assertTrue(formula, formula.contains("K = Mu/(fcu·b·d²)"))
            assertTrue("ECP passes the crack factor: $formula", formula.contains("βcr"))
            assertFalse("the K method has no Rn: $formula", formula.contains("Rn"))
            assertFalse("the K method has no rho: $formula", formula.contains("ρ"))
            assertFalse("no hoop on a rectangular wall: $formula", formula.contains("Hoop"))
        }
    }

    @Test
    fun `ECP circular wall prints hoop tension and its base the K method without beta_cr`() {
        val (reported, f) = steps(DesignCode.ECP, circular = true)
        assertEquals("the ECP result must be the ECP engine's", DesignCode.ECP, reported)
        val (wall, base) = f
        assertTrue(wall, wall.contains("Hoop tension"))
        assertTrue(wall, wall.contains("T = γw·hw·R"))
        assertTrue(wall, wall.contains("As = T·γQ/(fy/γs)"))
        assertFalse("hoop steel is not flexure: $wall", wall.contains("K = Mu"))
        assertTrue(base, base.contains("K = Mu/(fcu·b·d²)"))
        assertFalse("the circular base applies no beta_cr: $base", base.contains("βcr"))
    }

    @Test
    fun `ACI and SBC rectangular wall and base print Rn and rho with f'c from 0_8 fcu`() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val (reported, f) = steps(code, circular = false)
            assertEquals("the $code result must be the $code engine's", code, reported)
            for (formula in listOf(f.first, f.second)) {
                assertTrue(formula, formula.contains("Rn = Mu/(φ·b·d²)"))
                assertTrue(formula, formula.contains("f'c = 0.8fcu"))
                assertTrue(formula, formula.contains("As = max(ρ·b·d, As,min)"))
                assertFalse("the Rn-rho path has no K: $formula", formula.contains("K = Mu"))
                assertFalse("no beta_cr outside ECP: $formula", formula.contains("βcr"))
            }
        }
    }

    @Test
    fun `ACI and SBC circular wall prints hoop tension and its base the Rn-rho method`() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val (_, f) = steps(code, circular = true)
            val (wall, base) = f
            assertTrue(wall, wall.contains("Hoop tension"))
            assertTrue(wall, wall.contains("As = T/(φ·fy)"))
            assertFalse("hoop steel is not flexure: $wall", wall.contains("Rn"))
            assertTrue(base, base.contains("Rn = Mu/(φ·b·d²)"))
        }
    }

    @Test
    fun `no code and no tank shape still prints the formula none of the engines run`() {
        for (code in DesignCode.values()) {
            for (circular in listOf(false, true)) {
                val (_, f) = steps(code, circular)
                for (formula in listOf(f.first, f.second)) {
                    assertFalse("$code circular=$circular still prints the retired formula: $formula", formula.contains("0.87fy"))
                    assertFalse("$code circular=$circular still prints j·d: $formula", formula.contains("j·d"))
                }
            }
        }
    }
}
