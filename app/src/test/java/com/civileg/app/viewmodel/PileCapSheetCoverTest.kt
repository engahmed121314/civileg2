package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pile cap sheet is drawn at the cover the cap was designed on, and a record with no cover says so.
 *
 * The sheet was handed a literal 75 mm. The cap engines design on `input.capConcreteCover`, and the result carried no
 * cover at all, so the sheet could not have known it: a cap designed at 50 or 60 printed a bar layout 25 mm out, and
 * 75 happened to equal the page's default, which is why it read as harmless.
 */
class PileCapSheetCoverTest {

    @Test
    fun `a recorded cover is the one the sheet is drawn at, with no note`() {
        val c = pileCapSheetCover(50.0)
        assertEquals("the design's own cover", 50.0, c.coverMm, 0.0)
        assertNull("a recorded cover needs no sentence", c.note)
    }

    @Test
    fun `a record with no cover is drawn at the app value and says so`() {
        val c = pileCapSheetCover(0.0)
        assertEquals("the app's cast-against-ground value", 75.0, c.coverMm, 0.0)
        val note = c.note
        assertNotNull("a record that carries no cover must say so on the sheet", note)
        assertTrue("the note must say the value is the app's, not the design's: $note", note!!.contains("NOT RECORDED"))
        assertTrue("and it must name the value it was drawn at: $note", note.contains("75"))
    }
}
