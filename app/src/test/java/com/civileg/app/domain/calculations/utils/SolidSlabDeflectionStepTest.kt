package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The solid slab's deflection row. On SBC and ACI the min-thickness comparison never runs (thicknessSafe = sbcAci ||
 * ...), yet the step printed "ts = X mm vs hmin = Y mm" with a pass flag that was true by construction, and Y was
 * mainRes.minThickness, not the rule the formula names. The step now prints the comparison the code's own exemption
 * routine evaluated, and a required check reads as a plain prompt instead of a label.
 */
class SolidSlabDeflectionStepTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(code: DesignCode, t: Double = 150.0, confirmed: Boolean = true) = engine.designSlab(
        lx = 4.0, ly = 5.0, deadLoad = 2.5, liveLoad = 3.0, fcu = 25.0, fy = 400.0, ts = t,
        preferredDiameter = 12, code = code, exposureClass = 1, deflectionConditionsConfirmed = confirmed
    )

    private fun deflectionStep(code: DesignCode, confirmed: Boolean = true) =
        slab(code, confirmed = confirmed).calculationSteps.first { it.title.startsWith("Deflection exemption") }

    @Test
    fun theSbcDeflectionStepPrintsTheComparisonItsOwnRoutineRan() {
        val step = deflectionStep(DesignCode.SBC)
        assertFalse(
            "prints a limit the code path never applies: ${step.formulaWithValues}",
            step.formulaWithValues.contains("hmin =")
        )
        assertTrue("the exemption routine states its own comparison", step.formulaWithValues.isNotBlank())
        assertEquals(
            "a pass may only be printed when the exemption routine returned exempt",
            step.result == "exempt",
            step.isPass
        )
    }

    @Test
    fun aRequiredDeflectionCheckReadsAsAPlainPrompt() {
        val step = deflectionStep(DesignCode.SBC, confirmed = false)
        assertFalse("the label is still printed: ${step.result}", step.result.contains("NOT ASSESSED"))
        assertTrue(
            "the row says what is missing: ${step.result}",
            step.result.contains("does not run the deflection calculation")
        )
        assertFalse("a check that was not run cannot read as a pass", step.isPass)
    }

    @Test
    fun nothingOnTheSolidSlabStepsOrNotesPrintsTheForbiddenLabel() {
        for (code in listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI)) {
            val r = slab(code, confirmed = false)
            for (s in r.calculationSteps) {
                val t = listOf(s.title, s.formula, s.formulaWithValues, s.result).joinToString(" | ")
                assertFalse("$code step prints the label: $t", t.contains("NOT ASSESSED"))
            }
            assertFalse("$code notes print the label", r.codeNotes.any { it.contains("NOT ASSESSED") })
        }
    }
}
