package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page checks the live limit and must say why it does not apply a total one.
 *
 * Table 24.2.2's total limits apply to members supporting or attached to non-structural elements and depend on whether
 * those elements are likely to be damaged. The page collects neither condition, so the sustained total is printed for
 * information. Without that sentence the page silently checks less than its neighbour.
 */
class ACIFlatSlabDeflectionNoteTest {

    @Test
    fun `the deflection note says which limit is checked and why the total is not`() {
        val r = ACIFlatSlab().design(
            FlatSlabInput(lx = 6000.0, ly = 7500.0, slabThickness = 250.0, fcu = 30.0, fy = 420.0,
                liveLoad = 3.0, floorFinish = 2.0, columnWidth = 400.0, columnDepth = 400.0)
        )
        val note = r.codeNotes.firstOrNull { it.contains("Deflection ESTIMATE") } ?: ""
        assertTrue("the note has to be there: ${r.codeNotes.size}", note.isNotEmpty())
        assertTrue("it must say the total limits are conditional: $note",
            note.contains("non-structural elements") && note.contains("likely to be damaged"))
        assertTrue("and that this page collects neither: $note", note.contains("collects neither condition"))
    }
}
