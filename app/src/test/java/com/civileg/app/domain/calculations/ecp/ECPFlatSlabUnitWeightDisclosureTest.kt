package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The self weight is the app's 25 kN/m3, and the page has to say so.
 *
 * The ACI and SBC pages state it in words; the ECP page printed the arithmetic with the 25 in it and nothing saying
 * where the 25 came from, so on the same screen one code disclosed the assumption and the other let it pass as the
 * code's own value.
 */
class ECPFlatSlabUnitWeightDisclosureTest {

    @Test
    fun `the self-weight note says the unit weight is the app's and cites nothing`() {
        val r = ECPFlatSlab().design(
            FlatSlabInput(lx = 6000.0, ly = 7500.0, slabThickness = 250.0, fcu = 30.0, fy = 400.0,
                liveLoad = 3.0, floorFinish = 2.0, columnWidth = 400.0, columnDepth = 400.0)
        )
        val note = r.codeNotes.firstOrNull { it.contains("unit weight of 25") } ?: ""
        assertTrue("the disclosure has to be there: ${r.codeNotes.take(4)}", note.isNotEmpty())
        assertTrue("it has to say the value is the app's: $note", note.contains("is the app's value"))
        assertTrue("and that it is not attributed to the code: $note", note.contains("not attributed to the code"))
    }
}
