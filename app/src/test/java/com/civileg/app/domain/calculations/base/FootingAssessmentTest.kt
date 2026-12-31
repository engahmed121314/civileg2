package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether a footing's assessment is open, which the report's status band and the drawing's verdict both read.
 *
 * The case that matters is the first one: a footing whose every check ran and passed has nothing open, and it used to
 * read NOT FULLY CHECKED on the report because the overall isSafe flag was a term in the rule. A warning that fires on
 * every passing design carries no information, so the reader learns to skip it and misses the case where it is true.
 */
class FootingAssessmentTest {

    private fun footing(
        isSafe: Boolean,
        notes: List<String> = emptyList(),
        checks: List<CalculatorEngine.DesignSafetyCheck> = emptyList()
    ) = CalculatorEngine.FootingResult(
        type = CalculatorEngine.FootingType.ISOLATED,
        width = 2000.0, length = 2000.0, thickness = 500.0,
        soilPressure = 150.0, allowablePressure = 200.0,
        reinforcementBottom = CalculatorEngine.ReinforcementBar(),
        isSafe = isSafe,
        code = com.civileg.app.domain.entities.DesignCode.ECP,
        concreteVolume = 2.0, steelWeight = 120.0, cost = 0.0,
        assessmentIncomplete = notes,
        safetyChecks = checks
    )

    private fun check(name: String, safe: Boolean, notAssessed: Boolean = false) =
        CalculatorEngine.DesignSafetyCheck(
            name = name, value = 1.0, limit = 1.0, unit = "-", isSafe = safe, notAssessed = notAssessed
        )

    @Test
    fun `a passing footing with no note has nothing open`() {
        assertFalse(footingAssessmentIncomplete(footing(isSafe = true, checks = listOf(check("Punching", true)))))
    }

    @Test
    fun `a scope note beside checks that all ran is not an open assessment`() {
        // The isolated footing's interior-column note states the scope of a check that ran. It is not a skipped check,
        // and counting it would turn a passing footing into a pending one - the same defect in a different dress.
        val result = footing(
            isSafe = true,
            notes = listOf("Interior column: the punching check covers the interior column only"),
            checks = listOf(check("Punching", true))
        )
        assertFalse(footingAssessmentIncomplete(result))
    }

    @Test
    fun `a declined check leaves the assessment open`() {
        val result = footing(
            isSafe = true,
            notes = listOf("Punching demand model not verified"),
            checks = listOf(check("Punching", safe = false, notAssessed = true))
        )
        assertTrue(footingAssessmentIncomplete(result))
    }

    @Test
    fun `a failing check is a failure, not a pending assessment`() {
        val result = footing(
            isSafe = false,
            notes = listOf("Punching demand model not verified"),
            checks = listOf(check("Punching", safe = false))
        )
        assertFalse(footingAssessmentIncomplete(result))
        assertTrue(footingListedChecksFailed(result))
    }

    @Test
    fun `a passing footing with no note is not a listed failure either`() {
        val result = footing(isSafe = true, checks = listOf(check("Punching", true)))
        assertFalse(footingListedChecksFailed(result))
    }
}
