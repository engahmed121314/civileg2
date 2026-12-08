package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The isolated footing sheet used to print one reference string on every step. A step that used no clause
 * carried the shear equation, and the bearing step carried the K limit. Each step now carries its own, and no
 * step is left blank: a blank reference is indistinguishable from a step that used a clause and lost it.
 */
class FootingStepReferenceTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun ecpSteps() = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0,
        soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
    ).calculationSteps.associateBy { it.stepNumber }

    @Test
    fun `every ECP footing step carries the reference that governs it, and none is blank`() {
        val steps = ecpSteps()
        (1..5).forEach { n -> assertTrue("step $n carries no reference", steps.getValue(n).codeReference.isNotBlank()) }
        assertTrue(steps.getValue(1).codeReference, steps.getValue(1).codeReference.contains("6-7-1 item 1"))
        assertTrue(steps.getValue(2).codeReference, steps.getValue(2).codeReference.contains("app default"))
        assertTrue(steps.getValue(5).codeReference, steps.getValue(5).codeReference.contains("6-7-2"))
    }

    @Test
    fun `the punching step names its equations and the bearing step claims no clause`() {
        val steps = ecpSteps()
        assertTrue(steps.getValue(4).codeReference, steps.getValue(4).codeReference.contains("Eq 4-44"))
        val bearing = steps.getValue(3).codeReference
        assertTrue(bearing, bearing.contains("allowable bearing pressure"))
        assertFalse(bearing, bearing.contains("Eq"))
        assertFalse(bearing, bearing.contains("Table"))
    }

    @Test
    fun `no two ECP footing steps share a non-empty reference and none carries the old canned string`() {
        val refs = ecpSteps().values.map { it.codeReference }.filter { it.isNotBlank() }
        assertEquals(refs.size, refs.toSet().size)
        refs.forEach {
            assertFalse(it, it.contains("not compared"))
            assertFalse(it, it.contains("K limit"))
            assertFalse(it, it.contains("2025"))
        }
    }
}
