// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One canned reference sat under all five column steps, and it was the beam flexure and shear section. On the slenderness
 * step it contradicted the sentence printed two lines above it on the same card, which names 6-4-4, Eq 6-33 / 6-34 and
 * 6-4-5-1: the page proved itself wrong. Each step now states what governs it, from the clauses this engine already cites
 * where that step's number is computed.
 *
 * ACI and SBC keep one reference for the block: their column clauses have not been read, and five invented numbers would
 * be worse than the one that stood.
 *
 * No reference repeats the code or its edition qualifier any more. "ECP 203 (edition not verified)" on all forty rows
 * was one fact told forty times, and a reader skips a suffix they have read twice; the fact is now printed once above
 * the step table (StepsBasisNotice), where the reader starts on the numbers.
 */
class ColumnStepRefTest {

    private val engine = testCalculatorEngine()

    private fun design(code: DesignCode = DesignCode.ECP) = engine.designColumn(
        width = 400.0, depth = 400.0, pu = 1500.0, fcu = 30.0, fy = 420.0, code = code,
        isCircular = true, clearHeight = 10000.0,
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
    )

    @Test
    fun everyEcpColumnStepStatesWhatGovernsIt() {
        val steps = design().calculationSteps
        assertEquals("the column page prints five steps", 5, steps.size)
        assertEquals("Eq 3-1", steps[0].codeReference)
        assertTrue("eccentricity: ${steps[1].codeReference}", steps[1].codeReference.startsWith("4-2-1-3"))
        assertTrue("reinforcement: ${steps[2].codeReference}", steps[2].codeReference.startsWith("6-4-7"))
        assertEquals("4-2-1-3, Eq 4-12-a", steps[3].codeReference)
        assertTrue("slenderness: ${steps[4].codeReference}", steps[4].codeReference.startsWith("6-4-4 and 6-4-5"))
        // The edition qualifier is printed once above the table now, so no row may carry it back.
        steps.forEach { step ->
            assertFalse(
                "step ${step.stepNumber} repeats the code or its qualifier: ${step.codeReference}",
                step.codeReference.contains("edition not verified") || step.codeReference.contains(DesignCode.ECP.version)
            )
            assertTrue("step ${step.stepNumber} still names its clause: ${step.codeReference}", step.codeReference.isNotBlank())
            assertFalse(
                "step ${step.stepNumber} names an edition: ${step.codeReference}",
                Regex("20\\d\\d").containsMatchIn(step.codeReference)
            )
        }
    }

    @Test
    fun theSlendernessReferenceAgreesWithItsOwnSentence() {
        val step = design().calculationSteps.first { it.stepNumber == 5 }
        // The card proves itself wrong if the sentence and the reference under it name different clauses.
        assertTrue("the sentence names 6-4-4: ${step.formula}", step.formula.contains("6-4-4"))
        assertTrue("the reference names 6-4-5: ${step.codeReference}", step.codeReference.contains("6-4-5"))
        assertFalse(
            "and the beam section is not under it: ${step.codeReference}",
            step.codeReference.contains("§4-2")
        )
    }

    @Test
    fun noStepCarriesTheBeamSection() {
        design().calculationSteps.forEach { step ->
            assertFalse(
                "step ${step.stepNumber} cites the beam flexure and shear section: ${step.codeReference}",
                step.codeReference.contains("§4-2")
            )
            assertTrue("step ${step.stepNumber} carries a reference", step.codeReference.isNotBlank())
        }
    }

    @Test
    fun aciAndSbcKeepTheirOwnSingleReference() {
        val own = mapOf(DesignCode.ACI to "§22.4", DesignCode.SBC to "§6.6.4")
        own.forEach { (code, section) ->
            design(code).calculationSteps.forEach { step ->
                assertEquals(
                    "$code step ${step.stepNumber} carries the block's own section and nothing else",
                    section,
                    step.codeReference
                )
                assertFalse(
                    "$code step ${step.stepNumber} must not borrow an ECP clause: ${step.codeReference}",
                    step.codeReference.contains("6-4-")
                )
            }
        }
    }
}
