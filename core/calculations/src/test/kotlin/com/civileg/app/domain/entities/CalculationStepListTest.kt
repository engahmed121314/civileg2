package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steps card and the PDF report are two surfaces of one calculation, and the screen used to drop any row whose
 * text contained a phrase. These tests pin the rule that replaced it: a row is shown because of what it is, not
 * because of what it says.
 */
class CalculationStepListTest {

    private fun step(
        number: Int,
        result: String,
        status: StepStatus = StepStatus.CALCULATION
    ) = CalculationStep(
        stepNumber = number,
        title = "Step $number",
        formula = "x = a / b",
        formulaWithValues = "x = 10 / 2",
        result = result,
        status = status
    )

    @Test
    fun `a row that merely mentions the phrase is still shown`() {
        // The sentence a report legitimately carries. The old filter matched the text and hid the row on the screen
        // while the PDF printed it.
        val row = step(1, "Bearing pressure 180 kPa; the tank case is not assessed on this page")
        val shown = CalculationStepList.shown(listOf(row))
        assertEquals(1, shown.size)
        assertEquals(row, shown.single())
        assertFalse(CalculationStepList.reportsNoAssessment(row))
    }

    @Test
    fun `a row that says a check did not run is shown with its own words`() {
        val sentence = "Punching at a cut edge: not computed, the corner case is not covered by this engine"
        val row = step(2, sentence, StepStatus.NOT_RUN)
        val shown = CalculationStepList.shown(listOf(row))
        assertEquals(1, shown.size)
        assertEquals(sentence, shown.single().result)
        assertTrue(CalculationStepList.reportsNoAssessment(row))
    }

    @Test
    fun `a warning about a computed number is not a row that did not run`() {
        val row = step(3, "Slender - second-order effects applied", StepStatus.WARNING)
        assertFalse(CalculationStepList.reportsNoAssessment(row))
    }

    @Test
    fun `every step is kept and ordered by number`() {
        val steps = listOf(step(3, "c"), step(1, "a"), step(2, "b", StepStatus.NOT_RUN))
        assertEquals(listOf(1, 2, 3), CalculationStepList.shown(steps).map { it.stepNumber })
    }
}
