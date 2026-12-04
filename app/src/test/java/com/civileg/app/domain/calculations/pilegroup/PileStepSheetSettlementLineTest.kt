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
 * PILE-STEP-SET-1: a disclosure must not render as a red failure.
 *
 * The settlement step had no computed guard. The engine returns computed = false and isOk = false when
 * the soil modulus Es or the allowable settlement is missing (which is the default page: both fields are
 * blank), and for every rock socket. The step sheet then printed
 *
 *   "δ = 0.0 mm vs 0.0 mm", result "Exceeds allowable", status CHECK_FAIL
 *
 * which is a failed check the engine never made, on a page that is already saying in words that it needs
 * the inputs. The row now prints NOT ASSESSED, names what is missing, and carries no verdict: isPass false
 * and status INFO, never CHECK_FAIL.
 *
 * Hand-derivable from the default input without the app: PileInput() has soilModulusEsMpa 0.0 and
 * allowableSettlementMm 0.0, so there is no settlement to compare - not a settlement of 0.0 mm against an
 * allowable of 0.0 mm. Two missing inputs, and the row has to name both.
 */
class PileStepSheetSettlementLineTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun defaultInputHasNoSettlementRowAndSaysWhichInputsAreMissing() {
        val result = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        assertFalse("the engine must not compute settlement without Es and an allowable", result.settlementResult.computed)
        val step = result.calculationSteps.first { it.stepNumber == 3 }
        assertEquals("NOT ASSESSED", step.result)
        assertFalse("a check that was never made cannot pass", step.isPass)
        assertNotEquals("a missing input is not a failure", StepStatus.CHECK_FAIL, step.status)
        assertEquals(StepStatus.INFO, step.status)
        val line = step.formulaWithValues
        assertTrue("the row must name the soil modulus: $line", line.contains("soil modulus Es"))
        assertTrue("the row must name the allowable settlement: $line", line.contains("allowable settlement"))
        assertTrue("no zero comparison may be printed: $line", !line.contains("0.0 mm vs"))
        assertTrue("no verdict may be printed: $line", !line.contains("Exceeds allowable"))
    }

    @Test
    fun aComputedSettlementStillCarriesItsVerdict() {
        // Es 20 MPa and allowable 25 mm entered: the row is computed and keeps a real pass/fail.
        val result = engine.designPileFoundation(
            PileInput(soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0), DesignCode.ECP
        )
        assertTrue(result.settlementResult.computed)
        val step = result.calculationSteps.first { it.stepNumber == 3 }
        assertNotEquals("NOT ASSESSED", step.result)
        assertTrue("a computed row must print both numbers: ${step.formulaWithValues}",
            step.formulaWithValues.contains(" mm vs ") && step.formulaWithValues.contains(" mm"))
        assertEquals(
            if (result.settlementResult.isOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
            step.status
        )
    }

    @Test
    fun rockSocketHasNoSettlementRowAndSaysSo() {
        val result = engine.designPileFoundation(PileInput(soilType = SoilType.ROCK, cu = 500.0), DesignCode.ECP)
        assertFalse(result.settlementResult.computed)
        val step = result.calculationSteps.first { it.stepNumber == 3 }
        assertEquals("NOT ASSESSED", step.result)
        assertEquals(StepStatus.INFO, step.status)
        assertTrue("the row must say why: ${step.formulaWithValues}", step.formulaWithValues.contains("rock socket"))
    }
}
