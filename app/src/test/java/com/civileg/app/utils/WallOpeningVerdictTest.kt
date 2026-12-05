package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall opening page's verdict text. The page may not print a label where a reason belongs, and it may not send the
 * reader to another document: the reason is the engine's own sentence, printed as it stands.
 */
class WallOpeningVerdictTest {

    private val suspension =
        "Structural checks pass, but the safety verdict is suspended: confirm that the entered load is the factored (ultimate) linear load including self-weight."
    private val strutAndTie =
        "Le/d = 2.5 is between 1.25 and 4.0: outside the limits of application (clause 6-3-1-1). Beams in this range are designed by strut-and-tie (clauses 4-2-2-7-2 and 6-3-2-3), which is not implemented here. Increase the lintel depth or design by strut-and-tie."

    @Test
    fun theDrawingCarriesTheStatusAndFitsItsOneLine() {
        val lines = WallOpeningDesign.Status.values().map { WallOpeningVerdict.drawingVerdict(it) }
        assertEquals(listOf("Result: PASS", "Result: FAIL", "Result: NOT CONFIRMED"), lines)
        lines.forEach { assertTrue("$it is ${it.length} chars; the sheet draws one 16 pt line", it.length <= 24) }
    }

    @Test
    fun theStatusRowPrintsTheEngineSentenceVerbatim() {
        assertEquals(
            "NOT CONFIRMED - $suspension",
            WallOpeningVerdict.statusRow(WallOpeningDesign.Status.NOT_ASSESSED, listOf(suspension))
        )
        val strut = WallOpeningVerdict.statusRow(WallOpeningDesign.Status.NOT_ASSESSED, listOf(strutAndTie))
        assertEquals("NOT CONFIRMED - $strutAndTie", strut)
        assertTrue(strut, strut.contains("clause 6-3-1-1"))
        assertTrue(strut, strut.contains("not implemented here"))
    }

    @Test
    fun everyWarningThatWithheldTheVerdictIsPrintedInItsOwnWords() {
        val row = WallOpeningVerdict.statusRow(
            WallOpeningDesign.Status.NOT_ASSESSED, listOf("As,min governs.", suspension)
        )
        assertEquals("NOT CONFIRMED - As,min governs. $suspension", row)
    }

    @Test
    fun aPendingResultWithNoSentenceStillSaysItIsNotConfirmed() {
        assertEquals("NOT CONFIRMED", WallOpeningVerdict.statusRow(WallOpeningDesign.Status.NOT_ASSESSED, emptyList()))
        assertEquals("NOT CONFIRMED", WallOpeningVerdict.statusRow(WallOpeningDesign.Status.NOT_ASSESSED, listOf("  ")))
    }

    @Test
    fun theVerdictsThatStandAreUnchanged() {
        assertEquals("SAFE (PASS)", WallOpeningVerdict.statusRow(WallOpeningDesign.Status.PASS, emptyList()))
        assertEquals("UNSAFE (FAIL)", WallOpeningVerdict.statusRow(WallOpeningDesign.Status.FAIL, listOf(suspension)))
    }

    @Test
    fun noSurfacePrintsTheBannedLabelOrAPointer() {
        val all = WallOpeningDesign.Status.values().flatMap {
            listOf(
                WallOpeningVerdict.drawingVerdict(it),
                WallOpeningVerdict.statusRow(it, listOf(suspension))
            )
        }
        all.forEach {
            assertFalse(it, it.contains("NOT ASSESSED"))
            assertFalse(it, it.contains("see warnings"))
            assertFalse(it, it.contains("see the app"))
            assertFalse(it, it.contains("SEE PDF REPORT"))
        }
    }
}
