package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ECPFlatSlabWaiverNoteTest {
    @Test
    fun `page row - the default flat slab states the waiver was not taken and keeps beta 1-15`() {
        // Defaults: interior, live 3 (within 4), adjacent spans not entered. Eq 6-25 interior beta = 1.15.
        val r = ECPFlatSlab().design(com.civileg.app.domain.FlatSlabInput()).designed
        val note = r.codeNotes.first { it.contains("6-2-5-7-2") }
        assertTrue(note.contains("waiver not taken") || note.contains("لا يُطبَّق الاستغناء"))
        assertTrue(note.contains("1.15"))
        assertEquals(1.15, ECPFlatSlab.betaEq625(PanelType.INTERIOR), 0.0)
    }
}
