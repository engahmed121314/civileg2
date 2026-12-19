package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rows a calculation step prints.
 *
 * Every case here is one of the defects on the staircase report page: a step that printed numbers with the symbols
 * overwritten, a step whose substitution was missing and printed nothing at all, three result rows that looked like three
 * different kinds of thing because one heuristic decided their units, and a check whose verdict was not on the row.
 */
class CalculationStepRowsTest {

    private fun step(
        formula: String = "Mu = wu*L^2/8",
        formulaWithValues: String = "Mu = 13.40*4.000^2/8 = 26.80 kN·m/m",
        result: String = "26.8",
        unit: String = "kN·m/m",
        status: StepStatus = StepStatus.CALCULATION
    ) = CalculationStep(
        stepNumber = 3, title = "Design Moment",
        formula = formula, formulaWithValues = formulaWithValues,
        result = result, unit = unit, status = status
    )

    @Test
    fun `the symbols and the substitution are both printed, one is not overwritten by the other`() {
        val rows = CalculationStepRows.rows(step())
        val equation = rows.first { it.label == CalculationStepRows.EQUATION }
        val substitution = rows.first { it.label == CalculationStepRows.SUBSTITUTION }

        assertEquals("Mu = wu*L^2/8", equation.text)
        assertEquals("Mu = 13.40*4.000^2/8 = 26.80 kN·m/m", substitution.text)
        assertTrue("the symbols must not be the substitution", equation.text != substitution.text)
    }

    @Test
    fun `a step with no substitution says so instead of printing a blank row`() {
        val rows = CalculationStepRows.rows(step(formulaWithValues = ""))
        val substitution = rows.first { it.label == CalculationStepRows.SUBSTITUTION }
        assertEquals(CalculationStepRows.NO_SUBSTITUTION, substitution.text)
    }

    @Test
    fun `the unit is printed once, by the engine's own record and not by inspecting the text`() {
        // A moment: the number with its unit.
        assertEquals("26.8 kN·m/m", CalculationStepRows.resultWithUnit("26.8", "kN·m/m"))
        // A bar callout: no unit on the record, so none is added, and none is taken away.
        assertEquals("8Ø12", CalculationStepRows.resultWithUnit("8Ø12", ""))
        // A count: the number alone, because that is what the engine recorded.
        assertEquals("408", CalculationStepRows.resultWithUnit("408", ""))
        // A unit already inside the result text is not appended twice: the engine recorded the unit once, in the text.
        assertEquals("26.8 kN·m/m", CalculationStepRows.resultWithUnit("26.8 kN·m/m", ""))
    }

    @Test
    fun `a check step prints the verdict it answers to, and a calculation step prints no check row`() {
        val pass = CalculationStepRows.rows(step(status = StepStatus.CHECK_PASS)).firstOrNull { it.label == CalculationStepRows.CHECK }
        assertEquals("PASS", pass?.text)

        val fail = CalculationStepRows.rows(step(status = StepStatus.CHECK_FAIL)).firstOrNull { it.label == CalculationStepRows.CHECK }
        assertEquals("FAIL", fail?.text)

        // The verdict is the whole row. Equality, not a prefix: a sentence appended to it is the defect this pins.
        val notRun = CalculationStepRows.rows(step(status = StepStatus.NOT_RUN)).firstOrNull { it.label == CalculationStepRows.CHECK }
        assertEquals("NOT RUN", notRun?.text)

        val notConfirmed = CalculationStepRows.rows(step(status = StepStatus.WARNING)).firstOrNull { it.label == CalculationStepRows.CHECK }
        assertEquals("NOT CONFIRMED", notConfirmed?.text)

        // No check row points at a note: a step carries no note, so the pointer would name something that is not there.
        listOf(pass, fail, notRun, notConfirmed).forEach { row ->
            assertFalse("a check row is a verdict, not a pointer: ${row?.text}", row?.text?.contains("note") == true)
        }

        val plain = CalculationStepRows.rows(step(status = StepStatus.CALCULATION))
        assertFalse("a calculation step answers to no check", plain.any { it.label == CalculationStepRows.CHECK })
    }
}
