package com.civileg.app.ui.compose.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The note translator's miss rule. A note with no entry is a gap, and a gap on an Arabic screen is a neutral frame
 * plus the clause it names - never the engine's English sentence, which is the defect the whole row model exists to
 * remove. The frame itself is a string resource; what is tested here is the part that decides what it says.
 */
class EngineNoteFallbackTest {

    @Test
    fun theClauseANoteNamesIsKept() {
        assertEquals("Eq 6-65", clauseInNote("Wall shear (ECP 203-2025 Eq 6-65), critical zone: qu = 1.25 Q/(bw d)"))
        assertEquals("Table 6-13", clauseInNote("Wall slenderness He/t (Table 6-13): support conditions not established"))
        assertEquals("6-8-3-4", clauseInNote("Minimum flexural strength (6-8-3-4 c): the required strength is not computed"))
        assertEquals("11.5.4", clauseInNote("Wall shear (SBC 304 11.5.4): Vu exceeds the 0.83 sqrt(f'c) h d limit"))
        assertEquals("4-2-2-3", clauseInNote("the punching section d/2 beyond the reinforced zone (4-2-2-3 item 3-b)"))
    }

    @Test
    fun aNoteThatNamesNoClauseKeepsThePlainFrame() {
        assertNull(clauseInNote("Slenderness: no SBC 304 slenderness limit is applied on this page"))
        assertNull(clauseInNote("Indicative bar layout, not designed bars"))
        assertNull(clauseInNote(""))
    }

    @Test
    fun aMissIsRecordedAndCounted() {
        val before = EngineNoteMisses.count()
        val note = "a note no rule knows: %d of them".format(7)
        EngineNoteMisses.record(note)
        EngineNoteMisses.record(note)
        assertEquals("the same note recorded twice is one gap", before + 1, EngineNoteMisses.count())
        assertTrue(EngineNoteMisses.snapshot().contains(note))
    }
}
