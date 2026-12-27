// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The column moments of ECP 203-2025 6-2-5-5 item هـ, driven through the real entry point [ECPFlatSlab.design].
 *
 * The clause designs the interior column for 90 per cent and the exterior column for 50 per cent of the column-strip
 * negative moment from Table 6-5, and divides that moment between the upper and lower columns "in proportion to their
 * stiffness" without stating a rule for the division. So the result carries the total each column takes and forms no
 * split, and the note has to say so rather than leave a reader to assume one was made.
 */
class ECPFlatSlabColumnMomentTest {
    private val engine = ECPFlatSlab()

    @Test
    fun `the interior column takes 90 per cent and the exterior 50 per cent of the strip negative moment`() {
        // An interior panel: Table 6-5 gives the column strip the same fraction at both supports, so the governing
        // negative moment the result carries is the one each percentage applies to.
        val r = engine.design(FlatSlabInput(panelType = PanelType.INTERIOR))
        val interior = r.columnMomentInterior
        val exterior = r.columnMomentExterior
        assertNotNull("the flat slab must carry the interior column moment", interior)
        assertNotNull("the flat slab must carry the exterior column moment", exterior)
        assertEquals(0.90 * r.columnStripMomentNeg, interior!!, 1e-9)
        assertEquals(0.50 * r.columnStripMomentNeg, exterior!!, 1e-9)
    }

    @Test
    fun `the note states both percentages and says the upper and lower split is not computed`() {
        val r = engine.design(FlatSlabInput(panelType = PanelType.INTERIOR))
        val note = r.codeNotes.firstOrNull { it.contains("6-2-5-5") && it.contains("Table 6-5") }
        assertNotNull("the column moments have to be stated on the result, not left to be inferred", note)
        assertTrue(note!!, note.contains("90"))
        assertTrue(note, note.contains("50"))
        assertTrue(
            "the clause gives no rule for the division, so the note has to say the split is not made here: $note",
            note.contains("not computed here")
        )
    }

    @Test
    fun `a page with no column strip moment forms no column moments`() {
        // An invalid span returns early with no design: the column moments must be absent, not zero.
        val r = engine.design(FlatSlabInput(lx = 1000.0, ly = 1000.0, columnWidth = 1200.0, columnDepth = 1200.0))
        assertNull("a refused page must not carry a column moment of zero", r.columnMomentInterior)
        assertNull(r.columnMomentExterior)
    }
}
