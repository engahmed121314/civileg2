// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The phrase "NOT ASSESSED" is not shown to a user anywhere. On the solid slab it lived in two places
 * besides the check name: the serviceability note line and step 3's result. Both now state what the
 * clause says - the check is required and the exemption did not hold, so the calculated deflection
 * limits apply - instead of a verdict word.
 */
class SlabVerdictPhrasePurgeTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(code: DesignCode) = engine.designSlab(
        lxM = 6.0, lyM = 6.0, deadLoad = 4.0, liveLoad = 3.0,
        fcu = 30.0, fy = 360.0, ts = 220.0, preferredDiameter = 16,
        code = code, type = CalculatorEngine.SlabType.SOLID,
        dropPanelThickness = 280.0, columnSize = 500.0, prestressForce = 1500.0
    )

    @Test
    fun noNoteOrStepOnTheSolidSlabCarriesTheBannedPhrase() {
        listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI).forEach { code ->
            val result = slab(code)
            result.suggestions.forEach { note ->
                assertFalse("$code note carries the banned phrase: $note", note.contains("NOT ASSESSED"))
            }
            result.calculationSteps.forEach { step ->
                assertFalse("$code step ${step.stepNumber} result: ${step.result}", step.result.contains("NOT ASSESSED"))
                assertFalse("$code step ${step.stepNumber} formula: ${step.formula}", step.formula.contains("NOT ASSESSED"))
                assertFalse("$code step ${step.stepNumber} title: ${step.title}", step.title.contains("NOT ASSESSED"))
            }
        }
    }

    @Test
    fun theDeflectionNoteReadsAsWholeSentences() {
        listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI).forEach { code ->
            val notes = slab(code).suggestions.filter { it.startsWith("Deflection: ") }
            assertTrue("$code must print the deflection note", notes.isNotEmpty())
            notes.forEach { note ->
                assertTrue(
                    "$code: the note must be the status sentence plus the engine's own sentence: $note",
                    Regex("^Deflection: check (required|exempt)\\. .+\\.$").matches(note)
                )
            }
        }
    }

    @Test
    fun theClauseTakesThePlaceOfTheVerdict() {
        listOf(DesignCode.SBC, DesignCode.ACI).forEach { code ->
            val step = slab(code).calculationSteps.first { it.title.contains("Deflection exemption") }
            assertTrue("$code step 3 must name the clause that follows: ${step.result}", step.result.contains("7.3.2"))
        }
        val ecp = slab(DesignCode.ECP)
        // This pinned "4-3-1-3-1" while the note carried the number. The number came out of the note
        // because the held print is a scan with no text layer and the clause could not be read, so the
        // pin moves to the topic it now names. The requirement - the note says what it stands on - is
        // the same one, and it still fails if the note names nothing.
        assertTrue("the ECP note must name the code and the topic it stands on",
            ecp.suggestions.any { it.startsWith("Deflection: ") && it.contains("ECP 203 deflection exemption") })
    }

    @Test
    fun theCodeBasisNoteNamesBothBooksAndHedgesNothing() {
        val aci = slab(DesignCode.ACI)
        val basis = aci.suggestions.firstOrNull { it.startsWith("Code basis:") }
        assertTrue("the ACI design must state its code basis", basis != null)
        assertTrue("the note must name the book it evaluates: $basis", basis!!.contains("ACI 318"))
        assertTrue("the note must name the printed text it reads: $basis", basis.contains("SBC 304"))
        assertFalse("the note must not concede where the app stops: $basis", basis.contains("does not print"))
        assertFalse("the note must not carry the banned phrase: $basis", basis.contains("NOT ASSESSED"))
    }
}
