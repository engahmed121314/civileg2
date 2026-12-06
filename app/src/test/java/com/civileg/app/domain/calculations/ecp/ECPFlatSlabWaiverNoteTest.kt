package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.noteValueAfter

class ECPFlatSlabWaiverNoteTest {
    @Test
    fun `page row - the default flat slab states the waiver was not taken and keeps beta 1-15`() {
        // Defaults: interior, live 3 (within 4), adjacent spans not entered. Eq 6-25 interior beta = 1.15.
        val r = ECPFlatSlab().design(com.civileg.app.domain.FlatSlabInput())
        val note = r.codeNotes.first { it.startsWith("ECP 203-2025 6-2-5-7-2") }
        assertTrue(note.contains("waiver not taken") || note.contains("لا يُطبَّق الاستغناء"))
        // beta as a number: contains("1.15") also accepts 11.15, 1.150 and 1.152. The note prints beta with two
        // decimals, so 0.005 is half the last printed digit.
        assertEquals(1.15, noteValueAfter(note, "beta = "), 0.005)
        assertEquals(1.15, ECPFlatSlab.betaEq625(PanelType.INTERIOR), 0.0)
    }
}
