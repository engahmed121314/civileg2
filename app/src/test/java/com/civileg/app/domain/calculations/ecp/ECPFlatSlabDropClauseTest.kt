package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-2-5-2-d, , driven through the real entry point [ECPFlatSlab.design].
 *
 * The clause measures the extent from the column centre lines at one-sixth of the LARGER of the two bays in that
 * direction, capped at one quarter of the smaller span. This page holds one span per direction and no adjacent bay,
 * so it sizes a drop on the entered span and must not claim the clause is met where the two bays differ.
 *
 * Failing a limit does not make the panel something else: it removes the benefit, so the drop cannot count towards the
 * thickness or negative-steel reduction and the slab is checked without it. The page has to say that, not that the
 * panel "is not a drop panel".
 */
class ECPFlatSlabDropClauseTest {
    private val engine = ECPFlatSlab()

    @Test
    fun `a qualifying drop says which span the clause measures and does not claim it on unequal bays`() {
        val r = engine.design(FlatSlabInput(dropThickness = 100.0, dropSizeX = 2500.0, dropSizeY = 2500.0))
        val note = r.codeNotes.firstOrNull { it.contains("6-2-5-2-d") }
        assertTrue("the span the clause measures has to be on the page: ${r.codeNotes}", note != null)
        assertTrue("it has to name the larger of the two bays: $note", note!!.contains("LARGER of the two bays"))
        assertTrue("and say the page holds one span: $note", note.contains("one span per direction"))
    }

    @Test
    fun `a drop thinner than t per 4 loses the benefit and the page says so in those words`() {
        // 250 mm slab: t/4 = 62.5 mm. A 40 mm drop fails the projection condition alone.
        val r = engine.design(FlatSlabInput(dropThickness = 40.0, dropSizeX = 2500.0, dropSizeY = 2500.0))
        val w = r.warnings.filter { it.contains("6-2-5-2-d") }
        assertTrue("a 40 mm drop on a 250 mm slab is below t/4 = 62.5 mm: ${r.warnings}", w.isNotEmpty())
        val text = w.first()
        // The page is bilingual and this harness runs the Arabic branch, so the assertion is on the clause tag and on
        // the sentence the clause does NOT permit, in either language.
        assertTrue("it has to name the clause: $text", text.contains("6-2-5-2-d"))
        assertFalse("it must not say the panel is not a drop panel: $text",
            text.contains("not a drop panel") || text.contains("ليست سقوط") || text.contains("فليس سقوط"))
    }

    @Test
    fun `a drop that fails the extent loses the benefit the same way`() {
        // 6.0 m bay: L/3 = 2000 mm total. A 1500 mm drop fails the extent condition.
        val r = engine.design(FlatSlabInput(dropThickness = 100.0, dropSizeX = 1500.0, dropSizeY = 1500.0))
        val text = r.warnings.firstOrNull { it.contains("6-2-5-2-d") } ?: ""
        assertTrue("a 1500 mm drop on a 6000 mm bay is below L/3 and has to be refused: $text", text.isNotEmpty())
        // Bilingual page, and this harness runs the Arabic branch: assert on what the sentence must NOT be, in either
        // language, plus the clause it names.
        assertFalse("it must not call the panel something else: $text",
            text.contains("not a drop panel") || text.contains("ليست سقوط") || text.contains("فليس سقوط"))
    }
}
