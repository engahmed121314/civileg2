package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 6-2-5-5 item ج, with a drop that is not square.
 *
 * The existing test for this clause uses a 2500 x 2500 mm drop, so both directions widen by the same plan dimension.
 * A factor taken once and used for both axes would pass it. This one uses a 2.4 x 2.5 m drop, where the two axes
 * widen by different amounts, so the two factors must differ and each must be the one its own direction formed.
 *
 * Hand case, on the default 6.0 x 7.5 m interior bay with 400 mm columns and a 250 mm slab: Lmin/2 = 3000 mm.
 *  - without a drop the X middle strip is 7500 - 3000 = 4500 mm wide;
 *  - column strip X = dropSizeY = 2500 mm, so the X middle strip is 7500 - 2500 = 5000 mm, factor 5000/4500 = 10/9;
 *  - column strip Y = dropSizeX = 2400 mm, so the Y middle strip is 6000 - 2400 = 3600 mm, factor 3600/3000 = 6/5.
 * M0 does not depend on the drop, so the X middle-strip moments must rise by exactly 10/9, and the page must state
 * 1.111 in X beside 1.200 in Y - two numbers, not one repeated.
 */
class ECPFlatSlabAsymmetricDropStripFactorTest {

    private val engine = ECPFlatSlab()
    private val plain = FlatSlabInput()
    private val dropped = FlatSlabInput(dropThickness = 100.0, dropSizeX = 2400.0, dropSizeY = 2500.0)

    @Test
    fun `an asymmetric drop scales each direction by its own width factor`() {
        val before = engine.design(plain)
        val after = engine.design(dropped)

        // The strips each direction forms, from its own drop dimension.
        assertEquals("column strip X is the drop's Y extent", 2500.0, after.columnStripWidthX, 1e-9)
        assertEquals("column strip Y is the drop's X extent", 2400.0, after.columnStripWidthY, 1e-9)
        assertEquals("no drop: half the smaller bay each way", 3000.0, before.columnStripWidthX, 1e-9)

        // The same M0 in both runs, so the only thing that can move the middle-strip moments is the width factor.
        assertEquals(before.panelMomentX, after.panelMomentX, 1e-9)

        val factorX = 5000.0 / 4500.0
        assertEquals("X middle-strip positive moment: before ${before.middleStripMomentPos}, after ${after.middleStripMomentPos}",
            before.middleStripMomentPos * factorX, after.middleStripMomentPos,
            1e-9 * before.middleStripMomentPos + 1e-9)
        assertEquals("X middle-strip negative moment rises by the same factor",
            before.middleStripMomentNeg * factorX, after.middleStripMomentNeg,
            1e-9 * before.middleStripMomentNeg + 1e-9)

        // The column strip keeps its Table 6-4 share: the clause permits a reduction, it does not require one.
        assertEquals(before.columnStripMomentPos, after.columnStripMomentPos, 1e-9)
        assertEquals(before.columnStripMomentNeg, after.columnStripMomentNeg, 1e-9)

        // What the clause is for: widening the strip no longer relieves the moment per metre it is designed for.
        val widthXBefore = 7500.0 - before.columnStripWidthX
        val widthXAfter = 7500.0 - after.columnStripWidthX
        assertEquals(before.middleStripTopRebar.requiredArea / widthXBefore,
            after.middleStripTopRebar.requiredArea / widthXAfter,
            1e-6 * (before.middleStripTopRebar.requiredArea / widthXBefore))

        // Two different factors, each stated: 10/9 in X and 6/5 in Y. A single factor used twice cannot print both.
        val note = after.codeNotes.firstOrNull { it.contains("X = 1.111") }
        assertNotNull("the page must state the X factor: ${after.codeNotes}", note)
        assertTrue("and the Y factor beside it, which is not the same number: $note", note!!.contains("Y = 1.200"))
    }
}
