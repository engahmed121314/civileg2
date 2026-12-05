package com.civileg.app.utils.exporters

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyBannerState
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun aRowWithNoCalculatedValueIsNeverSafe() {
        // The caller's flag is false, but the page lists a required check it did not compute: SAFE would be a verdict for
        // work that was not done.
        val checks = listOf(check(true), check(false, notAssessed = true))
        assertEquals(SafetyBannerState.PENDING, ProfessionalEnglishPdfReporter.safetyBannerState(checks, true, false))
        assertEquals("PENDING", ProfessionalEnglishPdfReporter.statusBannerKind(checks, true, false))
    }

    @Test fun pendingBannerSaysWhatThePageChecked() {
        val checks = listOf(check(true), check(false, notAssessed = true))
        val text = ProfessionalEnglishPdfReporter.statusBannerText(checks, true, false)
        assertTrue(text, text.contains("1 required check"))
        assertTrue(text, text.contains("calculated value against its limit"))
        assertFalse(text, text.contains("NOT FULLY CHECKED"))
    }

    @Test fun everyRowWithoutAValuePrintsNoStatusWord() {
        // No numbers, no checks: the banner states that nothing was computed and names the rows that produced nothing.
        val checks = listOf(check(false, notAssessed = true), check(false, notAssessed = true))
        assertEquals(SafetyBannerState.NO_RESULT, ProfessionalEnglishPdfReporter.safetyBannerState(checks, true, false))
        assertEquals("NO_RESULT", ProfessionalEnglishPdfReporter.statusBannerKind(checks, true, false))
        val text = ProfessionalEnglishPdfReporter.statusBannerText(checks, true, false)
        assertFalse(text, text.contains("STATUS"))
        assertFalse(text, text.contains("Complies"))
        assertTrue(text, text.contains("NO CHECK PRODUCED A VALUE"))
        assertTrue(text, text.contains("Checks that produced no value"))
    }

    @Test fun allPassingAndComplete() {
        assertEquals(SafetyBannerState.SAFE, ProfessionalEnglishPdfReporter.safetyBannerState(listOf(check(true)), true, false))
    }
}
