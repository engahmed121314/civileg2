package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.NoteGap
import com.civileg.app.domain.calculations.base.NoteState
import com.civileg.app.domain.calculations.base.ServiceabilityNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A recommendation must not name a number the note beside it has withdrawn.
 *
 * When the span/depth table does not apply, the family's note says so - and the row used to print "Increase the
 * thickness to at least N mm" beside it, N being the table's own minimum. The reader was told to thicken to a number
 * produced by the rule the note had just ruled out. One helper now carries the sentence for every slab kind.
 */
class SbcSlabDeflectionRecommendationTest {

    private fun openNote() = ServiceabilityNote(
        text = "span/depth table not applicable",
        state = NoteState.NOT_CALCULATED,
        clauses = listOf("24.2"),
        gap = NoteGap.MISSING_INPUT
    )

    private fun assessedNote() = ServiceabilityNote(
        text = "h = 200 mm against the table's 180 mm",
        state = NoteState.CALCULATED,
        clauses = listOf("Table 9.3.1.1")
    )

    @Test
    fun `an unassessed note does not put the table's minimum thickness in the recommendation`() {
        val rec = SBCSlabCommon.deflectionRecommendation(openNote())
        assertFalse("no millimetre figure may be named: $rec", rec.contains(" mm"))
        assertFalse("nor 'at least': $rec", rec.contains("at least"))
        assertTrue("it names the route that remains: $rec", rec.contains("Calculate the deflection"))
        assertTrue("and says the table does not apply: $rec", rec.contains("does not apply"))
    }

    @Test
    fun `an unassessed note does not read as a pass`() {
        val row = SBCSlabCommon.deflectionResult(openNote(), h = 200.0, hMin = 180.0)
        assertFalse("a check that did not run cannot be safe", row.isSafe)
        assertEquals("the ratio the row carries is still the one it compared", 200.0 / 180.0, row.ratio, 1e-9)
    }

    @Test
    fun `an assessed note that passed reads as a pass`() {
        val row = SBCSlabCommon.deflectionResult(assessedNote(), h = 200.0, hMin = 180.0)
        assertTrue("assessed and satisfied is a pass", row.isSafe)
    }

    @Test
    fun `an assessed note leaves the recommendation to the message`() {
        assertEquals("the row's own message carries the verdict", "", SBCSlabCommon.deflectionRecommendation(assessedNote()))
    }
}
