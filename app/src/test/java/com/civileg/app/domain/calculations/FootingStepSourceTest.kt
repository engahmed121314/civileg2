package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every step of the footing page carries both forms of its source: the sentence the card's source button opens, and
 * the clause numbers the report prints.
 *
 * Why this is a test and not a comment: the short form is the one that has to survive every future edit. A step that
 * gains a clause and no short form silently reverts the report to the long sentence on that page - the fallback in
 * [com.civileg.app.domain.entities.CalculationStep.reportReference] exists so an unmigrated page keeps its citation,
 * which means nothing would fail and nobody would see it.
 */
class FootingStepSourceTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun footing(code: DesignCode, ps: Double = 840.0) = engine.calculateFooting(
        CalculatorEngine.FootingType.ISOLATED, 1260.0, 37.0, 360.0, 150.0, 300.0, 600.0, code, ps = ps
    )

    @Test
    fun `every footing step names a short form for the report`() {
        DesignCode.entries.forEach { code ->
            val steps = footing(code).calculationSteps
            assertTrue("$code: the footing page produced no steps", steps.size >= 5)
            steps.forEach { step ->
                assertTrue(
                    "$code step ${step.stepNumber} (${step.title}) has no short form, so the report would print the " +
                        "whole sentence: ${step.codeReference}",
                    step.codeClause.isNotBlank()
                )
            }
        }
    }

    @Test
    fun `the short form is a citation and not a sentence`() {
        // A prose source runs to hundreds of characters; every clause, equation and table reference in this engine's
        // footing lane is well under sixty. The bound is what stops a later edit from pasting the sentence back in.
        DesignCode.entries.forEach { code ->
            footing(code).calculationSteps.forEach { step ->
                assertTrue(
                    "$code step ${step.stepNumber} short form reads as prose (${step.codeClause.length} chars): " +
                        step.codeClause,
                    step.codeClause.length <= 60
                )
            }
        }
    }

    @Test
    fun `the punching step prints its equations and not the sentence explaining them`() {
        val punching = footing(DesignCode.ECP).calculationSteps.first { it.title == "Punching Shear" }
        assertEquals("ECP 203-2025 Eq 4-46, Eq 4-44", punching.codeClause)
        // The sentence stays whole for the screen's panel: the button is what carries the explanation.
        assertEquals("ECP 203-2025 Eq 4-46 (punching; net force per Eq 4-44)", punching.codeReference)
    }

    @Test
    fun `a step the code does not fix says so in both forms`() {
        // The plan-size step is the app's own rule on every lane. Its short form may not invent a clause, and its full
        // form still explains why there is none.
        DesignCode.entries.forEach { code ->
            val plan = footing(code).calculationSteps.first { it.stepNumber == 1 }
            assertEquals("$code: the plan step named a clause it does not use", "App rule (no clause)", plan.codeClause)
            assertTrue("$code: the plan step lost its explanation", plan.codeReference.startsWith("App rule:"))
        }
    }
}
