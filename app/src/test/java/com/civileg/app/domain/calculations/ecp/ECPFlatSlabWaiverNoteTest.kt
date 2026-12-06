package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 6-2-5-7-2 waiver is stated as a result row, so these assertions name that row: a sentence about the
 * waiver found anywhere in the notes is not the same thing, and a note that happened to contain "1.15" would
 * have passed while the row said nothing.
 */
class ECPFlatSlabWaiverNoteTest {
    @Test
    fun `waiver row - the default flat slab states the waiver was not taken and keeps beta 1-15`() {
        // Defaults: interior, live 3 (within 4), adjacent spans not entered. Eq 6-25 interior beta = 1.15.
        val r = ECPFlatSlab().design(FlatSlabInput())
        val row = requireNotNull(r.momentTransferWaiver) { "the waiver row must be stated on an ECP flat slab" }
        assertTrue(row, row.contains("waiver not taken") || row.contains("لا يُؤخذ بالاستغناء"))
        assertTrue(row, row.contains("adjacent spans are not entered on this page") || row.contains("البحور المجاورة غير مُدخلة"))
        assertTrue(row, row.contains("1.15"))
        assertEquals(1.15, ECPFlatSlab.betaEq625(PanelType.INTERIOR), 0.0)
    }

    @Test
    fun `calculation note - keeps the beta fact and points at the row instead of repeating the waiver`() {
        val r = ECPFlatSlab().design(FlatSlabInput())
        val note = r.codeNotes.first { it.contains("6-2-5-7-2") }
        assertTrue(note, note.contains("1.15"))
        assertTrue(note, note.contains("the 6-2-5-7-2 waiver status is the results row") ||
            note.contains("حالة الاستغناء عن البند 6-2-5-7-2 في صف النتائج"))
    }

    @Test
    fun `waiver row - an edge panel names the two inputs the page does not collect`() {
        val r = ECPFlatSlab().design(FlatSlabInput(panelType = PanelType.EDGE))
        val row = requireNotNull(r.momentTransferWaiver) { "the waiver row must be stated on an ECP edge panel" }
        assertTrue(row, row.contains("no edge beam depth is entered on this page") || row.contains("عمق الكمرة الطرفية غير مُدخل"))
        assertTrue(row, row.contains("no cantilever slab beyond the column is entered on this page") || row.contains("بلاطة الكابولي خارج العمود غير مُدخلة"))
    }
}
