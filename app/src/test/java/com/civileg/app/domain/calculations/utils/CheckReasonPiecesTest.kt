package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine.DesignSafetyCheck
import com.civileg.app.ui.compose.components.cardRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The parts a check's reason is worded from, the sentence the card prints when there are none, and the one rule the
 * card relies on: only a check that did not run carries a reason to word.
 */
class CheckReasonPiecesTest {

    @Test
    fun eachKind_namesTheSubjectItWasGiven() {
        for (kind in CheckReasonKind.entries) {
            val text = CheckReasonArabic.word(CheckReasonPieces(kind, subject = "السمك الفعّال"))
            assertTrue("non-empty ${kind.name}", text.length > 20)
            assertTrue("names the subject: $text", text.contains("السمك الفعّال"))
        }
    }

    @Test
    fun theValuesAreNamed_whenTheProducerSuppliesThem() {
        val withValues = CheckReasonArabic.withValues(
            CheckReasonPieces(CheckReasonKind.MISSING_INPUT, subject = "الحمل الحي", values = listOf(5.0, 2.5))
        )
        assertTrue("both numbers, at two decimals: $withValues", withValues.contains("5.00") && withValues.contains("2.50"))
        val without = CheckReasonArabic.withValues(
            CheckReasonPieces(CheckReasonKind.MISSING_INPUT, subject = "الحمل الحي")
        )
        assertFalse("no empty bracket on a reason with no numbers: $without", without.contains("("))
    }

    @Test
    fun theNotWordedSentence_saysWhatItIs() {
        assertTrue(CheckReasonArabic.NOT_WORDED_YET.length > 10)
        assertTrue(
            "it says the reason is not worded yet, in Arabic",
            CheckReasonArabic.NOT_WORDED_YET.contains("بالعربية")
        )
    }

    @Test
    fun aCheckThatDidNotRun_carriesItsPiecesToTheCard() {
        val check = DesignSafetyCheck(
            name = "Effective depth", value = 0.0, limit = 0.0, unit = "mm", isSafe = false,
            notAssessed = true,
            reason = "NOT ASSESSED: the effective depth is not entered",
            reasonPieces = CheckReasonPieces(CheckReasonKind.MISSING_INPUT, subject = "العمق الفعّال")
        )
        val row = check.cardRow()
        assertEquals(CheckReasonKind.MISSING_INPUT, row.reasonPieces!!.kind)
        assertEquals("العمق الفعّال", row.reasonPieces!!.subject)
        assertEquals("the English prose is unchanged on the row", "the effective depth is not entered", row.detail)
    }

    @Test
    fun aCheckThatRan_carriesNoReasonEvenIfPiecesWereSet() {
        val check = DesignSafetyCheck(
            name = "Shear", value = 1.0, limit = 2.0, unit = "kN", isSafe = true,
            reason = null,
            reasonPieces = CheckReasonPieces(CheckReasonKind.MISSING_INPUT, subject = "x")
        )
        assertNull("a row that ran has no reason to word", check.cardRow().reasonPieces)
    }

    @Test
    fun aProducerWithoutPieces_stillReachesTheCardAsProse() {
        val check = DesignSafetyCheck(
            name = "Bearing", value = 0.0, limit = 0.0, unit = "kPa", isSafe = false,
            notAssessed = true,
            reason = "NOT ISSUED: allowable soil bearing (kN/m2) is required"
        )
        val row = check.cardRow()
        assertNull("not filled in yet", row.reasonPieces)
        assertEquals("NOT ISSUED: allowable soil bearing (kN/m2) is required", row.detail)
    }
}
