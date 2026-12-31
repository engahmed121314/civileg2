package com.civileg.app.utils.exporters

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun aReportWithNoChecksCarriesNoSafetySection() {
        // No heading, no banner, no line about what was not assessed: the section exists only when it has checks.
        assertFalse(ProfessionalEnglishPdfReporter.printsSafetySection(emptyList()))
        assertEquals(true, ProfessionalEnglishPdfReporter.printsSafetySection(listOf(check(true))))
        assertEquals(true, ProfessionalEnglishPdfReporter.printsSafetySection(listOf(check(false, notAssessed = true))))
    }

    @Test fun aReportWithNoChecksNumbersItsSectionsConsecutively() {
        // The safety section is skipped, so the sections after it move up instead of leaving a gap at 4.
        val sections = ProfessionalEnglishPdfReporter.SectionCounter()
        val printed = mutableListOf<String>()
        printed += sections.label("Design Parameters")
        printed += sections.label("Calculation Methodology & Verification")
        printed += sections.label("Design Results")
        if (ProfessionalEnglishPdfReporter.printsSafetySection(emptyList())) printed += sections.label("Safety Verification")
        printed += sections.label("Engineering Drawing")
        printed += sections.label("Bar Bending Schedule")
        assertEquals(
            listOf(
                "1. Design Parameters",
                "2. Calculation Methodology & Verification",
                "3. Design Results",
                "4. Engineering Drawing",
                "5. Bar Bending Schedule"
            ),
            printed
        )
    }

    @Test fun aReportWithChecksKeepsTheSafetySectionNumber() {
        val sections = ProfessionalEnglishPdfReporter.SectionCounter()
        repeat(3) { sections.take() }
        assertEquals("4. Safety Verification", sections.label("Safety Verification"))
        assertEquals("5. Engineering Drawing", sections.label("Engineering Drawing"))
    }

    @Test fun anIncompleteReviewNumbersItsStatusAndDrawingSections() {
        // Parameters, calculation scope, results, then the two NOT ISSUED sections; the failed-check list is 4.1.
        val sections = ProfessionalEnglishPdfReporter.SectionCounter()
        repeat(3) { sections.take() }
        val statusNumber = sections.take()
        assertEquals("4.1 Failed Safety Checks", "$statusNumber.1 Failed Safety Checks")
        assertEquals("5. Construction Drawing: NOT ISSUED", "${sections.take()}. Construction Drawing: NOT ISSUED")
    }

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

    @Test fun titleCaseVerdictPhraseIsAlsoStripped() {
        // The flat-slab engine opens its sentence "Not assessed: ..." while the tank and stair engines use capitals.
        assertEquals(
            "punching section d/2 beyond the studs, ECP 203-2025 4-2-2-3 item 3-b",
            ProfessionalEnglishPdfReporter.safetyReasonLabel(
                check(false, notAssessed = true, reason = "Not assessed: punching section d/2 beyond the studs, ECP 203-2025 4-2-2-3 item 3-b")
            )
        )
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
        // An assessed row with nothing to say prints an empty cell, not a dash: a dash reads as a value.
        assertEquals("", ProfessionalEnglishPdfReporter.safetyReasonLabel(check(true)))
        assertEquals("", ProfessionalEnglishPdfReporter.safetyReasonLabel(check(false)))
    }

    @Test fun aFailedRowThatCarriesItsReasonPrintsIt() {
        // A failed row's reason is the engine's own sentence for the failure (a bar placement refusal, for one).
        // It is not a "did not run" explanation, but the reader needs it in the same cell.
        val why = "cannot be placed in a 400 mm section: 9 dia20 leave 6.8 mm clear against the 30.0 mm minimum"
        assertEquals(why, ProfessionalEnglishPdfReporter.safetyReasonLabel(check(false, reason = why)))
    }

    @Test fun theFailedVerdictNamesTheRowAndItsReason() {
        val why = "cannot be placed in a 400 mm section: 9 dia20 leave 6.8 mm clear against the 30.0 mm minimum"
        val checks = listOf(
            check(true),
            SafetyCheck("Strap Beam Top Bar Placement", 6.8, 30.0, "mm", false, reason = why, direction = com.civileg.app.domain.entities.CheckDirection.MINIMUM)
        )
        val text = ProfessionalEnglishPdfReporter.statusBannerText(checks, isSafe = false, assessmentPending = false)
        assertTrue(text, text.startsWith("STATUS: UNSAFE"))
        assertTrue(text, text.contains("1 check failed"))
        assertTrue(text, text.contains("Strap Beam Top Bar Placement"))
        assertTrue(text, text.contains(why))
        assertFalse("a report with a failed row must not claim compliance: " + text, text.contains("Complies"))
    }

    @Test fun aReportWithNoFailedRowStatesWhatWasVerified() {
        // The verdict a report with no failed row prints, and it is the guarantee this test has always pinned: a
        // report whose checks all passed prints a SAFE band rather than a failure or preliminary one. The sentence
        // itself changed by decision. "Design Complies with Code" claimed the whole design, and a report can carry
        // rows under this band that say its cutting lengths have no verified code basis and that no internal
        // consistency check ran, so the band now says what was verified and the notes carry the scope. The page's
        // band says the same thing (footing_safe_review, "Listed checks passed").
        assertEquals(
            "STATUS: SAFE - the listed checks passed",
            ProfessionalEnglishPdfReporter.statusBannerText(listOf(check(true)), isSafe = true, assessmentPending = false)
        )
    }
}
