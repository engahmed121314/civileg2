// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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

    @Test fun allPassingAndComplete() {
        assertEquals(SafetyBannerState.SAFE, ProfessionalEnglishPdfReporter.safetyBannerState(listOf(check(true)), true, false))
    }
}
