// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculationValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The English side the PDF prints, from the same list the page's card draws.
 *
 * The report used to print `warningsEn`, which is the warnings alone: a result that contradicted itself never
 * reached the filed PDF, and no line carried the basis the card shows. [ValidationNotes.english] is the list
 * the report now prints, so its order and its labelling are what this test pins down.
 */
class ValidationNotesEnglishTest {

    private val label = "app assumption, not a code requirement"

    @Test
    fun contradictionsLeadAndEveryAppCheckLineCarriesItsBasis() {
        val report = CalculationValidator.ValidationReport(
            isConsistent = false,
            errors = listOf(Warn("تعارض في العزم", "Inconsistency: applied moment exceeds the moment capacity")),
            warnings = listOf(Warn("نسبة تسليح عالية", "Steel ratio is high"))
        )

        val english = ValidationNotes.of(report).english()

        assertEquals("one line per finding, errors first", 2, english.size)
        assertTrue(
            "the contradiction is the first line: $english",
            english[0].startsWith("Inconsistency: applied moment exceeds the moment capacity")
        )
        assertTrue(
            "the contradiction says it is the app's own check: ${english[0]}",
            english[0].endsWith(label)
        )
        assertTrue(
            "the warning follows the contradiction: $english",
            english[1].startsWith("Steel ratio is high") && english[1].endsWith(label)
        )
        assertTrue("a contradicting result is flagged as inconsistent", ValidationNotes.of(report).inconsistent)
    }

    @Test
    fun aFindingThatNamesItsClauseIsNotLabelledAsAnAppCheck() {
        val report = CalculationValidator.ValidationReport(
            isConsistent = true,
            errors = emptyList(),
            warnings = listOf(
                Warn(
                    display = "نسبة التسليح أقل من الحد الأدنى",
                    en = "Reinforcement ratio is below the 1% minimum in SBC 304-CR-2018 10.6.1.1",
                    basis = "SBC 304-CR-2018 10.6.1.1"
                )
            )
        )

        assertEquals(
            "an item that names its clause is left exactly as written",
            listOf("Reinforcement ratio is below the 1% minimum in SBC 304-CR-2018 10.6.1.1"),
            ValidationNotes.of(report).english()
        )
    }

    @Test
    fun anUnvalidatedResultIsItsOwnStateAndNotAWarning() {
        val sentence = Warn(
            "لم يُجرَ فحص اتساق داخلي لعضو الصلب: فحوص المحرك هي الوحيدة التي جرت.",
            "No internal consistency check ran for this steel member: the engine's own checks are the only ones that ran."
        )
        val report = CalculationValidator.ValidationReport(
            isConsistent = false,
            errors = emptyList(),
            warnings = listOf(sentence),
            validated = false
        )

        val notes = ValidationNotes.of(report)

        assertEquals("the state of the result, not a finding about it", listOf(sentence), notes.unvalidated)
        assertTrue("a warning says something about a result that was checked: ${notes.warnings}", notes.warnings.isEmpty())
        assertFalse("the card draws it as a contradiction otherwise", notes.inconsistent)
        assertEquals(
            "the report prints the sentence, exactly once and unlabelled",
            listOf(sentence.en),
            notes.english()
        )
        assertFalse("an unvalidated result still has something to say on the page", notes.isEmpty)
    }

    @Test
    fun aReportThatNeverRanIsNotDrawnAsAContradiction() {
        val unvalidated = CalculationValidator.ValidationReport(
            isConsistent = false,
            errors = emptyList(),
            warnings = emptyList(),
            validated = false
        )
        val notes = ValidationNotes.of(unvalidated)

        assertFalse("no check existing is not the result contradicting itself", notes.inconsistent)
        assertTrue("nothing to print", notes.english().isEmpty())
        assertTrue("no report at all prints nothing", ValidationNotes.of(null).english().isEmpty())
    }
}
