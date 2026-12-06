package com.civileg.app.utils.exporters

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The report's safety table states three things per row: the check, its status and, when it did not run, why.
 * A check that did not run must never print as a pass or as a failure, and its reason must be the engine's own
 * sentence without the old verdict phrase in front of it.
 */
class PdfSafetyRowLabelsTest {
    private fun check(
        passed: Boolean,
        notAssessed: Boolean = false,
        informational: Boolean = false,
        reason: String? = null
    ) = SafetyCheck("c", 1.0, 2.0, "kN", passed, null, notAssessed, informational, reason)

    @Test fun didNotRunIsItsOwnStatusWord() {
        assertEquals("DID NOT RUN", ProfessionalEnglishPdfReporter.safetyStatusLabel(check(false, notAssessed = true)))
    }

    @Test fun didNotRunNeverReadsAsPassOrFail() {
        val label = ProfessionalEnglishPdfReporter.safetyStatusLabel(check(false, notAssessed = true))
        assertFalse(label == "PASS")
        assertFalse(label == "FAIL")
    }

    @Test fun assessedRowsKeepTheirVerdict() {
        assertEquals("PASS", ProfessionalEnglishPdfReporter.safetyStatusLabel(check(true)))
        assertEquals("FAIL", ProfessionalEnglishPdfReporter.safetyStatusLabel(check(false)))
        assertEquals("INFO", ProfessionalEnglishPdfReporter.safetyStatusLabel(check(false, informational = true)))
    }

    @Test fun reasonIsTheEngineSentenceWithoutTheVerdictPhrase() {
        assertEquals(
            "ECP 203 4-3-2-6 limits the crack width to 0.30 mm for this exposure",
            ProfessionalEnglishPdfReporter.safetyReasonLabel(
                check(false, notAssessed = true, reason = "NOT ASSESSED: ECP 203 4-3-2-6 limits the crack width to 0.30 mm for this exposure")
            )
        )
    }

    @Test fun reasonWithoutAVerdictPhraseIsPrintedAsWritten() {
        val reason = "SBC 304 1.4.8 excludes tanks and reservoirs from this table"
        assertEquals(reason, ProfessionalEnglishPdfReporter.safetyReasonLabel(check(false, notAssessed = true, reason = reason)))
    }

    @Test fun missingReasonSaysSoInsteadOfLeavingABlankCell() {
        assertEquals(
            ProfessionalEnglishPdfReporter.NO_REASON_RECORDED,
            ProfessionalEnglishPdfReporter.safetyReasonLabel(check(false, notAssessed = true))
        )
        assertEquals(
            ProfessionalEnglishPdfReporter.NO_REASON_RECORDED,
            ProfessionalEnglishPdfReporter.safetyReasonLabel(check(false, notAssessed = true, reason = "   "))
        )
    }

    @Test fun assessedRowClaimsNoReason() {
        assertEquals("---", ProfessionalEnglishPdfReporter.safetyReasonLabel(check(true)))
        assertEquals("---", ProfessionalEnglishPdfReporter.safetyReasonLabel(check(false)))
    }
}
