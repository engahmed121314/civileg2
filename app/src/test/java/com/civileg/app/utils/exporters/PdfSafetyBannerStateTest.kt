package com.civileg.app.utils.exporters

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyBannerState
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfSafetyBannerStateTest {
    private fun check(passed: Boolean, notAssessed: Boolean = false) =
        SafetyCheck("c", 1.0, 1.0, "", passed, null, notAssessed)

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

    @Test fun allPassingAndComplete() {
        assertEquals(SafetyBannerState.SAFE, ProfessionalEnglishPdfReporter.safetyBannerState(listOf(check(true)), true, false))
    }
}
