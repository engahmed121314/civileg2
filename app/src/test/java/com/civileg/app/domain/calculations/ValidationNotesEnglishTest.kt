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
