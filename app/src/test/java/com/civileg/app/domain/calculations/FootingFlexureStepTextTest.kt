package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECP2025Flexure
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 5 of the single footing prints the flexure method the selected engine runs.
 *
 * Hand check of the three paths, read from the engines:
 *  - ECP: ECPFooting.designIsolatedFooting -> calculateFootingReinforcement. K = Mu/(fcu b d^2) with
 *    b = 1000 mm/m, z = ECP2025Flexure.leverArm(K, d) = min(0.95 d, d(0.5 + sqrt(0.25 - K/0.893))),
 *    As = max(Mu/(fy/gamma_s z), As,min). No Rn, no rho and no j on that path.
 *  - ACI: ACIFooting.flexurePerMeter -> flexurePerMeterFc(0.8 fcu, ...).
 *  - SBC: SBCFooting.calculateFootingReinforcement -> flexureAtFc(0.8 fcu, ...).
 *    Both compute Rn = Mu/(phi b d^2) and rho = (0.85 f'c/fy)(1 - sqrt(1 - 2Rn/(0.85 f'c))) with
 *    f'c = 0.8 fcu, then As = max(rho b d, As,min). No lever arm and no j on that path.
 *  - The one text every code used to print, "As = M / (0.87fy j d)", described a method none of the three ran.
 *
 * No engine number changes in this commit: As,req and As,prov are untouched and are pinned by the footing
 * hand-check tests. This test pins the formula text, and the code the engine itself reported, so a step whose
 * text belongs to another engine fails.
 */
class FootingFlexureStepTextTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** Step 5 of the isolated footing, plus the code the engine itself reported for the result. */
    private fun flexureStep(code: DesignCode): Pair<DesignCode, String> {
        val res = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = 500.0, code = code
        )
        val step = res.calculationSteps.firstOrNull { it.stepNumber == 5 }
            ?: error("$code: the footing page prints no step 5")
        assertEquals("$code: step 5 is the flexure step", "Flexural Steel", step.title)
        // The required area is a field on the result, not only text. calculateFooting builds
        // DesignSafetyCheck("Flexure Steel", astProvided, astRequired, "mm2", ...) for every code, so on this row
        // value is the provided area and limit is the required one. A strap's inner FootingResult carries rows
        // named "Flexure Steel - Footing 1/2" instead, so this name is unique on the isolated path and the count
        // assertion below pins that rather than taking the first match.
        val flexureRows = res.safetyChecks.filter { it.name == "Flexure Steel" }
        assertEquals("$code: the result carries one flexure-steel row", 1, flexureRows.size)
        val flexure = flexureRows.single()
        assertTrue("$code: the flexure row records no provided steel", flexure.value > 0.0)
        assertTrue("$code: the flexure row records no required steel", flexure.limit > 0.0)
        return res.code to step.formula
    }

    @Test
    fun `ECP prints the K method and the lever arm cap, never Rn`() {
        val (reported, formula) = flexureStep(DesignCode.ECP)
        assertEquals("the ECP result must be the ECP engine's", DesignCode.ECP, reported)
        assertTrue(formula, formula.contains("K = Mu/(fcu·b·d²)"))
        assertTrue(formula, formula.contains("z ≤ ${"%.2f".format(ECP2025Flexure.LEVER_ARM_CAP)}d"))
        assertTrue(formula, formula.contains("As = max(Mu/(fy/γs·z), As,min)"))
        assertFalse("the K-method path has no Rn: $formula", formula.contains("Rn"))
        assertFalse("the K-method path has no rho: $formula", formula.contains("ρ"))
        assertFalse("the K-method path has no j: $formula", formula.contains("j·d"))
    }

    @Test
    fun `SBC prints Rn and rho with f'c from 0_8 fcu, never the lever arm`() {
        val (reported, formula) = flexureStep(DesignCode.SBC)
        assertEquals("the SBC result must be the SBC engine's", DesignCode.SBC, reported)
        assertTrue(formula, formula.contains("Rn = Mu/(φ·b·d²)"))
        assertTrue(formula, formula.contains("f'c = 0.8fcu"))
        assertTrue(formula, formula.contains("As = max(ρ·b·d, As,min)"))
        assertFalse("the Rn-rho path has no K: $formula", formula.contains("K = Mu"))
        assertFalse("the Rn-rho path has no j: $formula", formula.contains("j·d"))
    }

    @Test
    fun `ACI prints the same Rn and rho method its own engine runs`() {
        val (reported, formula) = flexureStep(DesignCode.ACI)
        assertEquals("the ACI result must be the ACI engine's", DesignCode.ACI, reported)
        assertTrue(formula, formula.contains("Rn = Mu/(φ·b·d²)"))
        assertTrue(formula, formula.contains("f'c = 0.8fcu"))
        assertFalse("the Rn-rho path has no K: $formula", formula.contains("K = Mu"))
    }

    @Test
    fun `no code still prints the formula none of the engines runs`() {
        for (code in DesignCode.values()) {
            val (_, formula) = flexureStep(code)
            assertFalse("$code still prints the retired formula: $formula", formula.contains("0.87fy"))
        }
    }
}
