package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A step whose check did not run is a state, not a result. It stays in the list, it is neutral, and it never wears
 * WARNING, which means a result that needs attention. The steps card prints that state as the sentence
 * R.string.stp_not_run; this pins the model side that decides it, so the row cannot go back to being dropped.
 */
class CalculationStepNotRunTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun step(status: StepStatus, notAssessed: Boolean) = CalculationStep(
        stepNumber = 1,
        title = "t",
        formula = "",
        formulaWithValues = "",
        result = "r",
        status = status,
        notAssessed = notAssessed
    )

    @Test
    fun `a did-not-run step is a state, not a result`() {
        assertTrue(step(StepStatus.CALCULATION, notAssessed = true).isNotRun)
        assertTrue("an informational row is not a result either", step(StepStatus.INFO, notAssessed = true).isNotRun)
        assertFalse("a pass is a result", step(StepStatus.CHECK_PASS, notAssessed = false).isNotRun)
        assertFalse("a step that says nothing carries no state", step(StepStatus.CALCULATION, notAssessed = false).isNotRun)
    }

    @Test
    fun `a failure outranks the did-not-run state`() {
        assertFalse(
            "a step with a failed check is a failing step, and the checks it could not assess are counted in its values line",
            step(StepStatus.CHECK_FAIL, notAssessed = true).isNotRun
        )
    }

    @Test
    fun `tank safety-checks step carries the did-not-run state instead of WARNING`() {
        val r = engine.designTank(
            type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
            capacity = 100.0, heightM = 3.0, fcu = 30.0, fy = 420.0,
            preferredDiameter = 12, code = DesignCode.ECP
        )
        val verdict = r.calculationSteps.first { it.title == "Safety Checks" }
        assertTrue(
            "the verdict step must say it did not reach a verdict: ${verdict.result}",
            verdict.result.contains("NOT ASSESSED")
        )
        assertTrue("and it must carry the state that keeps it on the screen", verdict.notAssessed)
        assertTrue(verdict.isNotRun)
        assertNotEquals(
            "WARNING is a result that needs attention, not a check that did not run",
            StepStatus.WARNING, verdict.status
        )
        assertTrue(
            "the values line still counts the rows that did not run: ${verdict.formulaWithValues}",
            verdict.formulaWithValues.contains("not assessed")
        )
    }

    @Test
    fun `no other tank step is marked did-not-run`() {
        val r = engine.designTank(
            type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
            capacity = 100.0, heightM = 3.0, fcu = 30.0, fy = 420.0,
            preferredDiameter = 12, code = DesignCode.ECP
        )
        val marked = r.calculationSteps.filter { it.notAssessed }.map { it.title }
        assertTrue("only the verdict step reports a state: $marked", marked.all { it == "Safety Checks" })
    }
}
