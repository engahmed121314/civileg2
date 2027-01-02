package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page's withheld-output note names what it withholds, and it does not withhold a sheet the page exports.
 *
 * The note said "BBS, steel BOQ and DXF are withheld" on a page whose drawing card carries a DXF export button and whose
 * drawing is on the screen: WaffleSlabViewModel.exportToDxf builds the drawing with buildDxfDrawing() and hands it to
 * DxfQuickExport, and InteractiveDrawingScreen puts that button on the drawing card for every design the page produces.
 * A reader told a sheet is withheld while it is on the screen learns to ignore the note, which costs more than the
 * sentence saves.
 *
 * What the page really does not produce is the fabrication side: support-strip reinforcement, anchorage and fabrication
 * lengths, and the BBS and steel BOQ that would be computed from them.
 */
class WaffleWithheldNoteTest {

    private val engine = ECPWaffleSlabDesign()

    /** The note as the page prints it, from the result the page draws. */
    private fun note(): String =
        engine.design(WaffleSlabInput(supportCase = SupportCase.ON_BEAMS))
            .warnings.first { it.contains("withheld") }

    @Test
    fun theNoteWithholdsTheBbsAndTheSteelBoqByName() {
        val n = note()
        assertTrue("the note has to name the BBS it withholds: $n", n.contains("BBS"))
        assertTrue("the note has to name the steel BOQ it withholds: $n", n.contains("steel BOQ"))
    }

    @Test
    fun theNoteDoesNotWithholdTheDrawingTheSameCardExports() {
        val n = note()
        assertFalse(
            "the drawing card exports a DXF for this page (WaffleSlabViewModel.exportToDxf -> DxfQuickExport on " +
                "buildDxfDrawing), so the note must not say the DXF is withheld: $n",
            n.contains("DXF are withheld")
        )
        assertTrue(
            "the note has to say the drawing is still exported, because the control is on the same card: $n",
            n.contains("drawing is still exported as a DXF")
        )
    }
}
