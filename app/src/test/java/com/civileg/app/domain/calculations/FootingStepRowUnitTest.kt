package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A step row prints its result and then its unit, so a unit is only ever read as the unit of a number that is
 * already there. The footing's flexural step printed "18Ø18 @ 111 mm mm²": the result is a bar arrangement whose own
 * last number is a spacing in mm, and the unit said mm², so the sheet carried a bare area unit with no area in front
 * of it. A reader takes that as a filled-in area, which is worse than a gap.
 *
 * The rule here is general: no step may print a unit immediately after another unit. It is checked over every code
 * lane, because the steps are built per lane and one of them is the sheet the artifact run read.
 */
class FootingStepRowUnitTest {

    /** The page's entry point, with the constructor argument none of these steps reads. */
    private fun footing(code: DesignCode = DesignCode.ECP) =
        CalculatorEngine(io.mockk.mockk(relaxed = true)).calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, fcu = 25.0, fy = 360.0, soil = 150.0,
            colB = 400.0, colT = 400.0, code = code, ps = 900.0
        )

    /** Two units in a row: the first one has no number of its own in front of it. */
    private val unitAfterUnit =
        Regex("""\b(mm²|mm2|mm|kN·m|kN|kPa|MPa|N|m)\s+(mm²|mm2|mm|kN·m|kN|kPa|MPa|N|m)\b""")

    private fun row(step: com.civileg.app.domain.entities.CalculationStep) =
        (step.result + " " + step.unit).trim().replace(Regex("\\s+"), " ")

    @Test
    fun `no footing step prints a unit after a number that already carries one`() {
        for (code in DesignCode.entries) {
            val steps = footing(code).calculationSteps
            assertTrue("the ${code.name} footing produced no steps, so this test proves nothing", steps.isNotEmpty())
            for (step in steps) {
                val r = row(step)
                assertFalse(
                    "step ${step.stepNumber} '${step.title}' prints a unit after a unit: '$r'",
                    unitAfterUnit.containsMatchIn(r)
                )
            }
        }
    }

    @Test
    fun `the flexural steel row is the arrangement with the unit the arrangement has`() {
        val step = footing().calculationSteps.first { it.title == "Flexural Steel" }
        val r = row(step)
        assertTrue("the flexural row lost its bar arrangement: '$r'", r.contains("Ø"))
        assertTrue("the row does not end in a spacing in mm: '$r'", Regex("""@ \d+ mm$""").containsMatchIn(r))
        assertFalse("the row still prints a bare area unit: '$r'", r.contains("mm²"))
        // The area the row no longer claims is stated in the substitution line, where a number precedes it.
        assertTrue(
            "the provided area is not stated anywhere in the step: '${step.formulaWithValues}'",
            step.formulaWithValues.contains("As,prov") && step.formulaWithValues.contains("mm²")
        )
    }
}
