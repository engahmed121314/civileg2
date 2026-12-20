package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * ECP 203 6-2-5-5 item ج, driven through the real entry point [ECPFlatSlab.design].
 *
 * Taking the column strip as the drop width widens the middle strip, and the clause requires the moments Table 6-4
 * gives the middle strip to be increased in proportion to the increase in its width. Without that, the same share of
 * M0 is spread over a wider band exactly when a drop panel is present, so the moment per metre the middle strip is
 * designed for falls below the Table 6-4 value and the strip is under-designed. The clause also permits the column
 * strip's moments to be reduced, but does not require it; the engine leaves them at Table 6-4, which the page states
 * and this test asserts.
 */
class ECPFlatSlabDropMiddleStripMomentTest {
    private val engine = ECPFlatSlab()

    // 6.0 x 7.5 m interior bay, 400 mm square columns, 250 mm slab: Lmin/2 = 3000 mm, so the middle strip of the
    // X direction (measured along Y) is 4500 mm wide without a drop. A 2500 x 2500 mm drop 100 mm thick satisfies
    // 6-2-5-2-d, so the column strip becomes 2500 mm and the middle strip 5000 mm (X) and 3500 mm (Y).
    private val plain = FlatSlabInput()
    private val dropped = FlatSlabInput(dropThickness = 100.0, dropSizeX = 2500.0, dropSizeY = 2500.0)

    @Test
    fun `a panel with no drop keeps the Table 6-4 middle-strip moments and carries no width factor`() {
        val r = engine.design(plain)
        assertEquals(3000.0, r.columnStripWidthX, 1e-9)
        assertEquals(3000.0, r.columnStripWidthY, 1e-9)
        assertEquals(0.15 * r.panelMomentX, r.middleStripMomentPos, 1e-9)
        assertEquals(0.15 * r.panelMomentX, r.middleStripMomentNeg, 1e-9)
        assertEquals(0.25 * r.panelMomentX, r.columnStripMomentPos, 1e-9)
        assertEquals(0.45 * r.panelMomentX, r.columnStripMomentNeg, 1e-9)
        assertTrue(
            "with no drop there is no widened middle strip, so the page must not claim one was made up for: ${r.codeNotes}",
            r.codeNotes.none { it.contains("6-2-5-5-c") || it.contains("6-2-5-5-ج") }
        )
    }

    @Test
    fun `a valid drop panel scales the middle-strip moments by the increase in its width`() {
        val before = engine.design(plain)
        val after = engine.design(dropped)
        // The drop is taken: the column strip is the drop width, so the strips widen.
        assertEquals(2500.0, after.columnStripWidthX, 1e-9)
        assertEquals(2500.0, after.columnStripWidthY, 1e-9)

        // M0 does not depend on the drop (a drop adds no load in this engine), so the two runs share it and the only
        // thing that can move the middle-strip moments is the width factor.
        assertEquals(before.panelMomentX, after.panelMomentX, 1e-9)

        val factorX = 5000.0 / 4500.0 // middle strip 7500 - 2500 over the 7500 - 3000 it would have had
        assertEquals(before.middleStripMomentPos * factorX, after.middleStripMomentPos, 1e-9 * before.middleStripMomentPos + 1e-9)
        assertEquals(before.middleStripMomentNeg * factorX, after.middleStripMomentNeg, 1e-9 * before.middleStripMomentNeg + 1e-9)

        // The column strip keeps its Table 6-4 share: the clause permits a reduction, it does not require one.
        assertEquals(before.columnStripMomentPos, after.columnStripMomentPos, 1e-9)
        assertEquals(before.columnStripMomentNeg, after.columnStripMomentNeg, 1e-9)

        // What the change is for: the moment per metre the middle strip is designed for is unchanged, so widening the
        // strip no longer relieves it. Required steel over the strip width must hold across the two runs.
        val widthXBefore = 7500.0 - before.columnStripWidthX
        val widthXAfter = 7500.0 - after.columnStripWidthX
        val perMetreBefore = before.middleStripTopRebar.requiredArea / widthXBefore
        val perMetreAfter = after.middleStripTopRebar.requiredArea / widthXAfter
        assertEquals(perMetreBefore, perMetreAfter, 1e-6 * perMetreBefore)

        // The page states the factor it applied, for both directions: 5000/4500 = 1.111 in X, 3500/3000 = 1.167 in Y.
        val note = after.codeNotes.firstOrNull { it.contains("6-2-5-5") && it.contains("X = 1.111") }
        assertNotNull("the page has to state the width factor it applied: ${after.codeNotes}", note)
        assertTrue("both directions' factors belong on the page: $note", note!!.contains("Y = 1.167"))
        assertTrue(
            "the note has to say the column strip's moments were not reduced: $note",
            note.contains("not reduced")
        )
    }

    @Test
    fun `a drop that fails 6-2-5-2-d leaves the middle-strip moments where Table 6-4 puts them`() {
        // 1500 mm is less than a third of the 6000 mm span, so the drop is not a valid drop panel and is ignored.
        val invalid = FlatSlabInput(dropThickness = 100.0, dropSizeX = 1500.0, dropSizeY = 1500.0)
        val before = engine.design(plain)
        val after = engine.design(invalid)
        assertEquals(3000.0, after.columnStripWidthX, 1e-9)
        assertEquals(before.middleStripMomentPos, after.middleStripMomentPos, 1e-9)
        assertEquals(before.middleStripMomentNeg, after.middleStripMomentNeg, 1e-9)
        assertTrue(
            "an ignored drop widens nothing, so no width factor may be claimed: ${after.codeNotes}",
            after.codeNotes.none { it.contains("6-2-5-5-c") || it.contains("6-2-5-5-ج") }
        )
    }

    @Test
    fun `a drop with no extent entered prints no 6-2-5-2-d warning at all`() {
        // The warning used to end "or extent not given", which made the row a prompt to fill a field. A thickness on
        // its own is an unfinished input, not a failed clause, so the row waits for the extent.
        val thicknessOnly = engine.design(FlatSlabInput(dropThickness = 100.0))
        assertTrue(
            "no extent entered, so no drop warning belongs on the page: ${thicknessOnly.warningsEn}",
            thicknessOnly.warningsEn.orEmpty().none { it.contains("6-2-5-2-d") }
        )
        // The same thickness with an extent that fails the clause does print it, and the sentence no longer offers
        // the missing-extent reading.
        val failed = engine.design(FlatSlabInput(dropThickness = 100.0, dropSizeX = 1500.0, dropSizeY = 1500.0))
        val row = failed.warningsEn.orEmpty().firstOrNull { it.contains("6-2-5-2-d") }
        assertNotNull("a drop that fails the clause must still be reported: ${failed.warningsEn}", row)
        assertFalse("the row must not offer a missing extent as the reason: $row", row!!.contains("extent not given"))
    }

    @Test
    fun `the 6-2-5-7-2 row is not written until its condition is answered`() {
        // Interior panel, adjacent span difference left blank: the waiver has nothing to test, so the page says
        // nothing about it rather than refusing a waiver the engineer never asked for.
        val unanswered = engine.design(FlatSlabInput(adjacentSpanDifferencePercent = null))
        assertTrue(
            "an unanswered waiver condition must print no row: ${unanswered.codeNotes}",
            unanswered.codeNotes.none { it.contains("6-2-5-7-2") }
        )
        val answered = engine.design(FlatSlabInput(adjacentSpanDifferencePercent = 10.0))
        assertTrue(
            "an answered condition prints the row: ${answered.codeNotes}",
            answered.codeNotes.any { it.contains("6-2-5-7-2") }
        )
    }
}
