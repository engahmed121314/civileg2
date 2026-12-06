package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.StairSafetyCheck
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.stairChecksStepOutcome
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stair page's step 6 counts the checks the page ran. It used to read "Implemented Checks (not code
 * acceptance)", put a list of check kinds where the formula goes, and returned CHECK_PASS with the sentence
 * "Checks pass; acceptance incomplete" - a green tick beside a design that is not fully checked. It was also
 * filtered off the card by the "not assessed" rule, so nobody has ever seen it; this pins the copy and the
 * status a user will now read.
 */
class StairChecksStepTest {
    private fun check(name: String, safe: Boolean, notAssessed: Boolean = false) =
        StairSafetyCheck(name = name, value = 1.0, limit = 1.0, unit = "", isSafe = safe, notAssessed = notAssessed)

    @Test fun `a clean list passes`() {
        val (text, status) = stairChecksStepOutcome(listOf(check("Flexure", true), check("Shear", true)), true)
        assertEquals("Checks pass", text)
        assertEquals(StepStatus.CHECK_PASS, status)
    }

    @Test fun `one unchecked item warns, counts itself and never reads as a pass`() {
        val (text, status) = stairChecksStepOutcome(listOf(check("Flexure", true), check("Deflection", false, true)), true)
        assertEquals(StepStatus.WARNING, status)
        assertTrue(text, text.contains("1 was not assessed"))
        assertTrue(text, text.contains("not fully checked"))
        assertFalse(text, text.startsWith("Checks pass"))
    }

    @Test fun `several unchecked items are counted`() {
        val (text, status) = stairChecksStepOutcome(
            listOf(check("Flexure", true), check("Deflection", false, true), check("Cracking", false, true)), true)
        assertEquals(StepStatus.WARNING, status)
        assertTrue(text, text.contains("2 were not assessed"))
    }

    @Test fun `a computed failure outranks an unchecked item`() {
        val (text, status) = stairChecksStepOutcome(
            listOf(check("Flexure", false), check("Deflection", false, true)), false)
        assertEquals("Checks fail", text)
        assertEquals(StepStatus.CHECK_FAIL, status)
    }

    @Test fun `the stair page builds its row from that outcome`() {
        val engine = CalculatorEngine(mockk(relaxed = true))
        val res = engine.designStaircase(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 3.0, riser = 0.17, tread = 0.30,
            deadLoad = 2.0, liveLoad = 3.0, fcu = 30.0, fy = 400.0, preferredDiameter = 12, code = DesignCode.ECP
        )
        val step = res.calculationSteps.first { it.stepNumber == 6 }
        assertEquals("Checks Run On This Page", step.title)
        assertEquals("", step.formula)
        val (text, status) = stairChecksStepOutcome(res.safetyChecks, res.isSafe)
        assertEquals(text, step.result)
        assertEquals(status, step.status)
    }
}
