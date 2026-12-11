package com.civileg.app.utils.exporters

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyBannerState
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfSafetyBannerStateTest {
    private fun check(passed: Boolean, notAssessed: Boolean = false, informational: Boolean = false) =
        SafetyCheck("c", 1.0, 1.0, "", passed, null, notAssessed, informational)

    @Test fun knownFailureOutranksPendingAndSafeFlag() {
        val checks = listOf(check(true), check(false))
        assertEquals(SafetyBannerState.UNSAFE, ProfessionalEnglishPdfReporter.safetyBannerState(checks, true, true))
        assertEquals(SafetyBannerState.UNSAFE, ProfessionalEnglishPdfReporter.safetyBannerState(checks, false, false))
    }

    @Test fun notAssessedRowIsNotAFailure() {
        val checks = listOf(check(true), check(false, notAssessed = true))
        assertEquals(SafetyBannerState.PENDING, ProfessionalEnglishPdfReporter.safetyBannerState(checks, false, true))
    }

    @Test fun passingIncompleteIsPendingNeverSafe() {
        val checks = listOf(check(true))
        assertEquals(SafetyBannerState.PENDING, ProfessionalEnglishPdfReporter.safetyBannerState(checks, true, true))
    }

    @Test fun informationalRowIsNotAFailure() {
        // an informational comparison row (passed=false, informational=true) must not trip UNSAFE/FAIL
        val checks = listOf(check(true), check(false, informational = true))
        assertEquals(SafetyBannerState.PENDING, ProfessionalEnglishPdfReporter.safetyBannerState(checks, false, true))
        assertEquals(SafetyBannerState.SAFE, ProfessionalEnglishPdfReporter.safetyBannerState(checks, true, false))
        assertEquals("SAFE", ProfessionalEnglishPdfReporter.statusBannerKind(checks, true, false))
    }

    @Test fun failureStillOutranksInformationalRows() {
        val checks = listOf(check(false), check(false, informational = true))
        assertEquals(SafetyBannerState.UNSAFE, ProfessionalEnglishPdfReporter.safetyBannerState(checks, true, true))
        assertEquals("FAIL", ProfessionalEnglishPdfReporter.statusBannerKind(checks, true, true))
    }

    @Test fun aRefusedDesignHasNoVerdictAndCarriesTheEngineSentence() {
        val checks = listOf(check(true))
        val sentence = "Invalid spans: column wider than span"
        assertEquals(
            "a refused design must be NOT_PRODUCED whatever the checks say, got ${ProfessionalEnglishPdfReporter.safetyBannerState(checks, true, false, sentence)}",
            SafetyBannerState.NOT_PRODUCED, ProfessionalEnglishPdfReporter.safetyBannerState(checks, true, false, sentence)
        )
        assertEquals(
            "the banner kind must be NOT_PRODUCED, got ${ProfessionalEnglishPdfReporter.statusBannerKind(checks, true, false, sentence)}",
            "NOT_PRODUCED", ProfessionalEnglishPdfReporter.statusBannerKind(checks, true, false, sentence)
        )
        assertEquals(
            "the band must print the engine's sentence verbatim, got ${ProfessionalEnglishPdfReporter.statusBannerText(checks, true, false, sentence)}",
            sentence, ProfessionalEnglishPdfReporter.statusBannerText(checks, true, false, sentence)
        )
    }

    @Test fun theNotProducedStateIsNeverInferred() {
        // No reason given: the three graded states behave exactly as they did, including on an empty check list.
        assertEquals(
            "an empty check list with no refusal reason stays UNSAFE, got ${ProfessionalEnglishPdfReporter.safetyBannerState(emptyList(), false, false)}",
            SafetyBannerState.UNSAFE, ProfessionalEnglishPdfReporter.safetyBannerState(emptyList(), false, false)
        )
        assertEquals(
            "a blank reason must not produce NOT_PRODUCED, got ${ProfessionalEnglishPdfReporter.safetyBannerState(listOf(check(true)), true, false, "  ")}",
            SafetyBannerState.SAFE, ProfessionalEnglishPdfReporter.safetyBannerState(listOf(check(true)), true, false, "  ")
        )
        assertEquals(
            "a null reason keeps SAFE, got ${ProfessionalEnglishPdfReporter.safetyBannerState(listOf(check(true)), true, false, null)}",
            SafetyBannerState.SAFE, ProfessionalEnglishPdfReporter.safetyBannerState(listOf(check(true)), true, false, null)
        )
    }

    @Test fun allPassingAndComplete() {
        assertEquals(SafetyBannerState.SAFE, ProfessionalEnglishPdfReporter.safetyBannerState(listOf(check(true)), true, false))
    }
}
