package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The report's source line is the short form, and an unmigrated step keeps the long one.
 *
 * The fallback is the part worth a test: if [CalculationStep.reportReference] returned the short form only, every
 * page that has not been migrated would print no reference at all, and a report that cites nothing reads exactly
 * like a design that needs no clause.
 */
class CalculationStepReportReferenceTest {

    private fun step(full: String, clause: String = "") = CalculationStep(
        stepNumber = 1,
        title = "Punching Shear",
        formula = "Vp <= Vc",
        formulaWithValues = "Vp = 1.10 MPa vs Vc = 1.35 MPa",
        result = "OK",
        codeReference = full,
        codeClause = clause
    )

    @Test
    fun `a step with a short form reports the short form`() {
        val s = step(
            full = "ECP 203-2025 Eq 4-46 (punching; net force per Eq 4-44)",
            clause = "ECP 203-2025 Eq 4-46, Eq 4-44"
        )
        assertEquals("ECP 203-2025 Eq 4-46, Eq 4-44", s.reportReference)
    }

    @Test
    fun `a step without one keeps the full reference, so an unmigrated page still cites`() {
        val full = "ECP 203: Section 4-2-1 (clause not verified)"
        assertEquals(full, step(full = full).reportReference)
    }

    @Test
    fun `a step that names no source at all reports nothing rather than a blank line`() {
        assertEquals("", step(full = "").reportReference)
    }

    @Test
    fun `the short form never falls back to prose when it is set to whitespace`() {
        // An engine that writes " " for a short form is a mistake, not a decision to print the sentence: blank means
        // blank, and the fallback is for a step that has no short form at all.
        val full = "App rule: plan area and proportions are the app's own; no clause fixes them"
        assertEquals(full, step(full = full, clause = "  ").reportReference)
    }
}
