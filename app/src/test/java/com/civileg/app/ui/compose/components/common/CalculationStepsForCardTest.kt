package com.civileg.app.ui.compose.components.common

import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shared steps card shows every step the engine produced. It used to drop any step whose text contained
 * "not assessed", which is exactly the row that tells a user a check behind the page was never made, and it
 * was hiding four rows on four pages. The rule is a plain function, so it is provable without a screen.
 */
class CalculationStepsForCardTest {
    private fun step(n: Int, title: String, result: String, status: StepStatus) = CalculationStep(
        stepNumber = n, title = title, formula = "", formulaWithValues = "", result = result, status = status)

    @Test fun `the stair check-count row is shown with its warning`() {
        // Unconditional: this row's counts line always contains "not assessed", so the old filter dropped it
        // from every stair design ever shown.
        val steps = listOf(step(1, "Checks Run On This Page",
            "All checks run pass, but 1 was not assessed, so this design is not fully checked.", StepStatus.WARNING))
        val shown = calculationStepsForCard(steps)
        assertEquals(1, shown.size)
        assertEquals(StepStatus.WARNING, shown[0].status)
    }

    @Test fun `the slab deflection row is shown when the exemption does not apply`() {
        val steps = listOf(step(3, "Deflection exemption (Table 7.3.1.1)",
            "NOT ASSESSED (deflection calculation required)", StepStatus.WARNING))
        assertEquals(1, calculationStepsForCard(steps).size)
    }

    @Test fun `every step is kept, in step order`() {
        val steps = listOf(
            step(3, "c", "z", StepStatus.CALCULATION),
            step(1, "a", "x", StepStatus.CHECK_PASS),
            step(2, "b", "y", StepStatus.WARNING)
        )
        assertEquals(listOf(1, 2, 3), calculationStepsForCard(steps).map { it.stepNumber })
    }

    @Test fun `an empty list stays empty`() {
        assertTrue(calculationStepsForCard(emptyList()).isEmpty())
    }
}
