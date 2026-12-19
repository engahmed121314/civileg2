package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one derivation every verdict surface is meant to read.
 *
 * The point of the shape is the middle state: a check that did not run is neither a pass nor a failure, and both of the
 * boolean readings the app has used turn it into one of those. A failure outranks an incomplete check, because the
 * failure is a fact about the design and the incompleteness is a fact about the assessment.
 */
class AssessmentStateTest {

    @Test
    fun `nothing failed and nothing missing is complete`() {
        assertEquals(Assessment.Complete, AssessmentState.of(emptyList(), emptyList()))
        assertTrue(Assessment.Complete.reasons.isEmpty())
    }

    @Test
    fun `a missing check is incomplete and carries its reason`() {
        val state = AssessmentState.of(emptyList(), listOf("Exposure class: not entered"))
        assertEquals(Assessment.Incomplete(listOf("Exposure class: not entered")), state)
        assertEquals(listOf("Exposure class: not entered"), state.reasons)
    }

    @Test
    fun `a failed check outranks an incomplete one and both reasons are kept by their own state`() {
        val state = AssessmentState.of(listOf("Flexure"), listOf("Exposure class: not entered"))
        assertEquals(Assessment.Failed(listOf("Flexure")), state)
    }

    @Test
    fun `the check list adapters separate a failure from a check that did not run`() {
        val checks = listOf(
            CalculatorEngine.DesignSafetyCheck("Flexure", 0.8, 1.0, "%", isSafe = false),
            CalculatorEngine.DesignSafetyCheck("Crack width", 0.0, 0.3, "mm", isSafe = false, notAssessed = true, reason = "Exposure class: not entered"),
            CalculatorEngine.DesignSafetyCheck("Shear", 0.4, 1.0, "%", isSafe = true)
        )
        val failed = checks.filter { !it.isSafe && !it.notAssessed }.map { it.name }
        val incomplete = checks.filter { it.notAssessed }.map { "${it.name}: ${it.reason}" }
        assertEquals(listOf("Flexure"), failed)
        assertEquals(listOf("Crack width: Exposure class: not entered"), incomplete)
        assertEquals(Assessment.Failed(listOf("Flexure")), AssessmentState.of(failed, incomplete))
    }
}
