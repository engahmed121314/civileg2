// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * 4-26 item ب on the ECP 203 print opens the punching case that is reinforced with stirrups only where the slab
 * thickness is at least 250 mm, and the quantity the item bounds is the slab thickness itself. No condition in
 * 4-26..4-31 is written on a drop depth or on a slab plus drop, and the one place the print gives a drop a role there
 * it is the opposite one: a drop lets the slab itself be thinner. So the gate has to read the slab thickness, and a
 * 200 mm slab with a 100 mm drop is a 200 mm slab against that condition.
 *
 * The two panels below are one design point in two forms: the same 6.0 x 7.5 m interior bay, the same 400 mm square
 * columns, the same 300 mm of concrete under the column and the same factored load, wu = 25.8 kN/m2. The only
 * difference is how that 300 mm is made up, and the drop panel is the thinner slab the print excludes.
 */
class ECPFlatSlabStudsSlabThicknessGateTest {
    private val engine = ECPFlatSlab()

    // 200 mm slab + 100 mm drop: wu = 1.4 (0.2 x 25 + 2) + 1.6 x 10 = 25.8 kN/m2. The drop satisfies 6-2-5-2-d
    // (2500 mm is a third of the 6000 mm span and half of Lmin, and 100 mm is over t/4), so it is taken.
    private fun slabWithDrop() = FlatSlabInput(
        panelType = PanelType.INTERIOR, lx = 6000.0, ly = 7500.0,
        slabThickness = 200.0, dropThickness = 100.0, dropSizeX = 2500.0, dropSizeY = 2500.0,
        columnWidth = 400.0, columnDepth = 400.0, fcu = 40.0, liveLoad = 10.0
    )

    // 300 mm plain slab: wu = 1.4 (0.3 x 25 + 2) + 1.6 x 7.8125 = 25.8 kN/m2, the same demand on the same 300 mm.
    private fun plainSlab() = FlatSlabInput(
        panelType = PanelType.INTERIOR, lx = 6000.0, ly = 7500.0,
        slabThickness = 300.0, dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
        columnWidth = 400.0, columnDepth = 400.0, fcu = 40.0, liveLoad = 7.8125
    )

    @Test
    fun `a 200 mm slab with a 100 mm drop does not open the stirrup case`() {
        val r = engine.design(slabWithDrop())
        // The drop was taken, so this panel really does carry 300 mm under the column: the refusal is the gate's,
        // not a dropped drop.
        assertEquals("the drop panel has to be a valid one for this test to mean anything", 2500.0, r.columnStripWidthX, 1e-9)
        assertNull(
            "4-26 item b bounds the slab thickness, so a 200 mm slab cannot be designed with punching stirrups on the strength of a 100 mm drop",
            r.punchingReinforcement
        )
    }

    @Test
    fun `the refusal names the quantity compared, its value and the clause, in both languages`() {
        val r = engine.design(slabWithDrop())
        val note = r.codeNotes.firstOrNull { it.contains("4-26") }
        assertNotNull("the page has to say why the stirrup case did not open: ${r.codeNotes}", note)
        assertTrue("the note has to carry the slab thickness it compared: $note", note!!.contains("200"))
        assertTrue("the note has to carry the 250 mm the item requires: $note", note.contains("250"))
        assertTrue("the note has to carry the drop thickness it did not add: $note", note.contains("100"))
        assertTrue("the note has to name the clause: $note", note.contains("4-26"))
    }

    @Test
    fun `the same 300 mm as a plain slab keeps its stirrups`() {
        val r = engine.design(plainSlab())
        assertNotNull(
            "a plain 300 mm slab is above the 250 mm the item bounds, so the stirrup case opens on the same demand",
            r.punchingReinforcement
        )
        assertTrue(
            "a slab that is above the bound has nothing to explain, so it must carry no gate note: ${r.codeNotes}",
            r.codeNotes.none { it.contains("4-26") }
        )
    }
}
