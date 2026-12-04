package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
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
 * Arithmetic for the default input (axial 2000 kN, lateral 100 kN, 4 piles, 600 mm, 15 m, clay):
 *   per-pile lateral demand = 100 / 4 = 25.0 kN
 *   per-pile allowable      = the engine's own Ha (ECP: Hu 1443.689 / FS 3.0 = 481.230 kN)
 * so the printed line is "Hu = 25.0 kN per pile vs Hallow = 481.2 kN per pile". The allowable half of
 * that string is the engine's number and is deliberately not pinned here - the engine tests own it. What
 * this test pins is the convention: the demand printed is the total divided by the pile count, and both
 * sides of the comparison say per pile.
 *
 * Harness-verified: step 5 of CalculatorEngine.designPileFoundation on the default input prints
 * "25.0 kN per pile" and carries "per pile" twice.
 */
class PileStepSheetLateralLineTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun theStepSheetPrintsPerPileDemandAgainstPerPileAllowable() {
        val result = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        val step = result.calculationSteps.first { it.stepNumber == 5 }
        val line = step.formulaWithValues
        assertTrue("demand must be the total over the pile count: $line", line.contains("Hu = 25.0 kN per pile"))
        assertEquals("Hu = 25.0 kN per pile vs Hallow = 481.2 kN per pile", line)
        assertTrue("both sides must say per pile: $line", line.split("per pile").size - 1 == 2)
        assertTrue("the old total must not appear: $line", !line.contains("Hu = 100.0"))
    }

    @Test
    fun theTitleSaysTheRowIsPerPile() {
        val result = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        val step = result.calculationSteps.first { it.stepNumber == 5 }
        assertTrue(step.title.contains("per pile"))
    }
}
