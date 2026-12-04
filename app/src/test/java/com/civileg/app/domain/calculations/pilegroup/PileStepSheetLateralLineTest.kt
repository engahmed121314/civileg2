package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-STEP-LAT-1: the pile step sheet printed the entered TOTAL lateral load next to the PER-PILE
 * allowable lateral capacity, in one comparison:
 *
 *   "Hu = 100.0 kN vs Hallow = 481.2 kN"
 *
 * which reads as a 4.8x margin on a case whose real margin is 481.230 / 25.0 = 19.2x. The pass flag was
 * already right (it uses res.lateralUtilizationRatio, which is per pile); only the printed line mixed the
 * two conventions. The line now prints the per-pile demand against the per-pile allowable and says "per
 * pile" on both sides, so nobody has to know the convention to read it.
 *
 * PILE-STEP-LAT-2: the applied demand is H, not Hu. Hu is the ultimate lateral capacity everywhere else on
 * this page (the card prints it, the dragload rows print it), so a line reading "Hu = 25.0 kN" called the
 * applied load a capacity. The row now reads "H = 25.0 kN per pile applied vs Hallow = 481.2 kN per pile".
 *
 * Arithmetic for the default input (axial 2000 kN, lateral 100 kN, 4 piles, 600 mm, 15 m, clay):
 *   per-pile lateral demand = 100 / 4 = 25.0 kN
 *   per-pile allowable      = the engine's own Ha (ECP: Hu 1443.689 / FS 3.0 = 481.230 kN)
 * so the printed line is "H = 25.0 kN per pile applied vs Hallow = 481.2 kN per pile". The test pins that
 * whole line: the demand is the total divided by the pile count, the allowable is the per-pile value with
 * the factor of safety applied, and both sides of the comparison say per pile.
 *
 * PILE-STEP-LAT-3: a rock socket has no lateral row at all (the engine returns computed = false and the
 * page shows no lateral card), but the step sheet still printed one: "Hallow = 0.0", result OK, status
 * CHECK_PASS. A pass on a check that was never made. The same held for a pile whose head moment alone needs
 * more than its length, which also returns a zero capacity. Both now say why in words, print NOT ASSESSED,
 * and carry no pass status: isPass false and status INFO, never CHECK_PASS.
 */
class PileStepSheetLateralLineTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun theStepSheetPrintsPerPileDemandAgainstPerPileAllowable() {
        val result = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        val step = result.calculationSteps.first { it.stepNumber == 5 }
        val line = step.formulaWithValues
        assertTrue("demand must be the total over the pile count: $line", line.contains("H = 25.0 kN per pile applied"))
        assertEquals("H = 25.0 kN per pile applied vs Hallow = 481.2 kN per pile", line)
        assertTrue("both sides must say per pile: $line", line.split("per pile").size - 1 == 2)
        assertTrue("the old total must not appear: $line", !line.contains("H = 100.0"))
        assertTrue("the applied demand must not be called Hu: $line", !line.contains("Hu = "))
        assertEquals(StepStatus.CHECK_PASS, step.status)
    }

    @Test
    fun theTitleSaysTheRowIsPerPile() {
        val result = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        val step = result.calculationSteps.first { it.stepNumber == 5 }
        assertTrue(step.title.contains("per pile"))
    }

    /**
     * Rock socket, 100 kN lateral over the default 4 piles. Hand-derived: the engine has no FHWA GEC-9 6.5
     * capacity for rock, so the lateral capacity is 0.0 kN and there is nothing to compare 100 / 4 = 25.0 kN
     * against. The row must therefore carry no verdict: NOT ASSESSED, isPass false, status INFO.
     */
    @Test
    fun rockSocketCarriesNoPassStatus() {
        val input = PileInput(soilType = SoilType.ROCK, cu = 500.0, lateralLoad = 100.0)
        val result = engine.designPileFoundation(input, DesignCode.ECP)
        assertEquals("the engine must compute no lateral capacity for rock", 0.0, result.lateralCapacity, 0.0)
        val step = result.calculationSteps.first { it.stepNumber == 5 }
        assertEquals("NOT ASSESSED", step.result)
        assertFalse("a check that was never made cannot pass", step.isPass)
        assertNotEquals("no pass status on a row that was not assessed", StepStatus.CHECK_PASS, step.status)
        assertEquals(StepStatus.INFO, step.status)
        assertTrue("the row must say why there is no number: ${step.formulaWithValues}",
            step.formulaWithValues.contains("rock socket"))
        assertTrue("the entered demand must still be visible: ${step.formulaWithValues}",
            step.formulaWithValues.contains("25.0 kN per pile"))
        assertTrue("no zero capacity may be printed as if it were an allowable: ${step.formulaWithValues}",
            !step.formulaWithValues.contains("Hallow = 0.0"))
    }
}
