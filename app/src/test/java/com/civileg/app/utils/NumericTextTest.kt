// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The matrix the row decided, asserted on the value each input produces rather than on the text.
 *
 * Every row below is a case where the app's six private converters disagreed with each other, or a case one of the
 * four decided rules names. The comment on a row records what the converters did with it before this object existed,
 * so a reader can see that the expectation is the decided answer and not a snapshot of the old code. The five that
 * read input were NumericInput.normalizeNumericInput, FormValidator.parseNumber, ProjectSiteScreen.parseSiteNumber,
 * AdvancedDesignScreen's converter and ProfessionalEnglishPdfReporter's; BoqRateSheet carries a sixth of the same
 * shape.
 */
class NumericTextTest {

    private fun value(input: String): Double = when (val r = NumericText.read(input)) {
        is NumericText.Read.Ok -> r.value
        is NumericText.Read.Unreadable -> throw AssertionError("expected a number from \"$input\", got ${r.problem}")
    }

    private fun problem(input: String): NumericText.Problem = when (val r = NumericText.read(input)) {
        is NumericText.Read.Ok -> throw AssertionError("expected \"$input\" to be rejected, read as ${r.value}")
        is NumericText.Read.Unreadable -> r.problem
    }

    // ── rule 1: a separator is never a decimal point ─────────────────────────────────────────────

    @Test
    fun `a thousands separator never becomes a decimal point`() {
        // 1,250 was read as 1.25 by NumericInput, ProjectSite and FormValidator: a thousand-fold error, silently.
        assertEquals(1250.0, value("1,250"), 0.0)
        // The Arabic thousands separator, U+066C. AdvancedDesign read 1250, the PDF reporter left the comma in place,
        // ProjectSite gave 1.25, NumericInput failed to read it and FormValidator rejected it.
        assertEquals(1250.0, value("١٬٢٥٠"), 0.0)
        assertEquals(1250.0, value("1٬250"), 0.0)
        assertEquals(1250000.0, value("1,250,000"), 0.0)
        assertEquals(1250.0, value("١,٢٥٠"), 0.0)
        // U+060C, the Arabic comma. ProjectSite mapped it to a decimal point, so this read as 1.25 there.
        assertEquals(1250.0, value("1،250"), 0.0)
        assertEquals(1250.5, value("1٬250٫5"), 0.0)
    }

    @Test
    fun `a decimal mark is the only thing that moves the decimal point`() {
        assertEquals(3.5, value("3.5"), 0.0)
        assertEquals(3.5, value("٣.٥"), 0.0)
        // U+066B, the Arabic decimal separator.
        assertEquals(1.5, value("١٫٥"), 0.0)
        assertEquals(0.5, value("٠٫٥"), 0.0)
        assertEquals(1250.0, value("١٢٥٠"), 0.0)
        assertEquals(1250.0, value("1250"), 0.0)
    }

    // ── rule 2: well-formed grouping is stripped, malformed grouping is rejected ─────────────────

    @Test
    fun `a malformed grouping is rejected instead of guessed at`() {
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, problem("1,25"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, problem("12,34"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, problem(",250"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, problem("1,2500"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, problem("1,250.5,3"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, problem("1.250,5"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, problem("،250"))
    }

    @Test
    fun `a well formed grouping is stripped and read as one number`() {
        assertEquals(1250000.0, value("1,250,000"), 0.0)
        assertEquals(999.0, value("999"), 0.0)
        assertEquals(1000.0, value("1,000"), 0.0)
        assertEquals(1250.0, value(" 1,250 "), 0.0)
        // A spreadsheet leaves invisible bidi marks around a number in an Arabic cell. They carry no value, so they are
        // removed; BoqRateSheet used to delete them together with every separator, which is how a malformed grouping
        // became a silent wrong number there.
        assertEquals(1250.0, value("\u200F1,250\u200E"), 0.0)
    }

    // ── rule 3: U+2212 is a minus, not a failure ────────────────────────────────────────────────

    @Test
    fun `the minus sign a keyboard produces is a minus`() {
        assertEquals(-5.0, value("\u22125"), 0.0)
        assertEquals(-1250.0, value("\u22121٬250"), 0.0)
        assertEquals(-5.0, value("-5"), 0.0)
        assertEquals(5.0, value("+5"), 0.0)
        assertEquals(NumericText.Problem.LONE_SIGN, problem("-"))
        assertEquals(NumericText.Problem.LONE_SIGN, problem("\u2212"))
    }

    // ── rule 4: a leading zero is dropped, both decimal forms are accepted ──────────────────────

    @Test
    fun `a leading zero is dropped and a lone zero before the point stays`() {
        assertEquals(7.0, value("007"), 0.0)
        assertEquals(7.0, value("٠٠٧"), 0.0)
        assertEquals(0.5, value("0.5"), 0.0)
        assertEquals(0.5, value("00.5"), 0.0)
        assertEquals(0.5, value(".5"), 0.0)
        assertEquals(0.0, value("0"), 0.0)
        assertEquals(0.0, value("000"), 0.0)
        assertEquals(-0.5, value("-0.5"), 0.0)
        assertEquals("0.5", (NumericText.latin("00.5") as NumericText.Latin.Ok).text)
        assertEquals("7", (NumericText.latin("٠٠٧") as NumericText.Latin.Ok).text)
    }

    // ── what is not a number ───────────────────────────────────────────────────────────────────

    @Test
    fun `a blank field is empty and is not called malformed`() {
        assertEquals(NumericText.Problem.BLANK, problem(""))
        assertEquals(NumericText.Problem.BLANK, problem("   "))
    }

    @Test
    fun `text that is not a number says so`() {
        assertEquals(NumericText.Problem.NOT_A_NUMBER, problem("abc"))
        assertEquals(NumericText.Problem.NOT_A_NUMBER, problem("12abc"))
        // A person typing this is ambiguous, so it is refused rather than guessed; a file may group with it, and
        // aSpaceGroupsOnlyWhereAFileGroups holds that reading.
        assertEquals(NumericText.Problem.NOT_A_NUMBER, problem("1 250"))
        assertEquals(NumericText.Problem.NOT_A_NUMBER, problem("--5"))
        assertEquals(NumericText.Problem.MANY_DECIMAL_POINTS, problem("1.2.3"))
    }

    @Test
    fun `aSpaceGroupsOnlyWhereAFileGroups`() {
        fun fileValue(input: String): Double = when (val r = NumericText.read(input, spaceGrouping = true)) {
            is NumericText.Read.Ok -> r.value
            is NumericText.Read.Unreadable -> throw AssertionError("expected a number from \"$input\", got ${r.problem}")
        }

        fun fileProblem(input: String): NumericText.Problem =
            when (val r = NumericText.read(input, spaceGrouping = true)) {
                is NumericText.Read.Ok -> throw AssertionError("expected \"$input\" to be refused, read as ${r.value}")
                is NumericText.Read.Unreadable -> r.problem
            }

        // A spreadsheet groups in threes with a regular space or a no-break space, and that is a machine's number.
        assertEquals(1250.0, fileValue("1 250"), 0.0)
        assertEquals(1250000.0, fileValue("1 250 000"), 0.0)
        assertEquals(1250.0, fileValue("1\u00A0250"), 0.0)
        assertEquals(1250.5, fileValue("1 250.5"), 0.0)

        // A space is held to the same grouping as a comma: three digits per group, never a decimal mark, and never
        // inside the fraction. A refusal here cannot produce a wrong magnitude, which is the trade the row decided.
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, fileProblem("1 25"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, fileProblem("1  250"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, fileProblem("1.250 5"))
        assertEquals(NumericText.Problem.MALFORMED_GROUPING, fileProblem("1 250 00"))

        // And the typed reading is untouched by the option: the same text is still not a number.
        assertEquals(NumericText.Problem.NOT_A_NUMBER, problem("1 250"))
        assertEquals(NumericText.Problem.NOT_A_NUMBER, problem("1\u00A0250"))
    }

    @Test
    fun `an exponent is kept because one converter accepted one`() {
        assertEquals(1000.0, value("1e3"), 0.0)
        assertEquals(1000.0, value("1E3"), 0.0)
        assertEquals(0.001, value("1e-3"), 0.0)
        assertEquals(NumericText.Problem.NOT_A_NUMBER, problem("1e"))
        assertEquals(NumericText.Problem.NOT_FINITE, problem("1e999"))
    }

    // ── the printing direction ─────────────────────────────────────────────────────────────────

    @Test
    fun `printing turns Latin digits into Arabic-Indic ones and leaves the rest alone`() {
        assertEquals("\u0661\u0662\u0665\u0660\u066B\u0665", NumericText.toArabicIndic("1250.5"))
        assertEquals("\u0661\u066C\u0662\u0665\u0660", NumericText.toArabicIndic("1,250"))
        assertEquals("As \u0661\u0662\u0665\u0660 mm", NumericText.toArabicIndic("As 1250 mm"))
    }

    @Test
    fun `what is printed reads back as the same number`() {
        assertEquals(1250.5, value(NumericText.toArabicIndic("1250.5")), 0.0)
        assertEquals(1250.0, value(NumericText.toArabicIndic("1,250")), 0.0)
        assertEquals(-5.0, value(NumericText.toArabicIndic("-5")), 0.0)
    }

    // ── the table, one row per input, asserted on the value ────────────────────────────────────

    @Test
    fun `the whole table`() {
        val numbers = listOf(
            "1,250" to 1250.0,
            "١٬٢٥٠" to 1250.0,
            "1٬250" to 1250.0,
            "١,٢٥٠" to 1250.0,
            "1،250" to 1250.0,
            "1,250,000" to 1250000.0,
            "١٢٥٠" to 1250.0,
            "1250" to 1250.0,
            "٣.٥" to 3.5,
            "3.5" to 3.5,
            "١٫٥" to 1.5,
            "٠٫٥" to 0.5,
            "0.5" to 0.5,
            "1٬250٫5" to 1250.5,
            "\u22125" to -5.0,
            "007" to 7.0,
            "1e3" to 1000.0
        )
        numbers.forEach { (input, expected) ->
            assertEquals("input \"$input\"", expected, value(input), 0.0)
        }

        val rejected = listOf(
            "" to NumericText.Problem.BLANK,
            "abc" to NumericText.Problem.NOT_A_NUMBER,
            "1 250" to NumericText.Problem.NOT_A_NUMBER,
            "1,25" to NumericText.Problem.MALFORMED_GROUPING,
            ",250" to NumericText.Problem.MALFORMED_GROUPING,
            "1.2.3" to NumericText.Problem.MANY_DECIMAL_POINTS,
            "-" to NumericText.Problem.LONE_SIGN,
            "1e999" to NumericText.Problem.NOT_FINITE
        )
        rejected.forEach { (input, expected) ->
            assertEquals("input \"$input\"", expected, problem(input))
        }
        assertTrue("the table must carry both directions", numbers.isNotEmpty() && rejected.isNotEmpty())
    }
}
