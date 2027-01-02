package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.aci.ACIFlatSlab
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One gate, one sentence, whichever edition a page is set to.
 *
 * The flat slab page reaches the geometry gate through ECPFlatSlab on the ECP edition and through FlatSlab318Core
 * (wrapped by ACIFlatSlab) on the ACI edition. The two printed the same Arabic and two different English sentences -
 * a colon in one and an em dash in the other - so a page that swapped editions reworded a check that had not
 * changed, and the utilisation card, which composes "n/a (a check failed)" then a colon then this sentence, printed
 * a line with two colons in it.
 *
 * The input is the page's own gate through the page's own fields: Lx 3.0 m against a 4000 mm column, which is the
 * one place on the page where a result exists and nothing was compared to a limit.
 */
class SlabGateWordingTest {

    private fun gateInput() = FlatSlabInput(lx = 3000.0, columnWidth = 4000.0)

    @Test
    fun theTwoEditionsNameTheGeometryGateWithOneSentence() {
        val ecp = ECPFlatSlab().design(gateInput()).utilizationMarkerCheck
        val aci = ACIFlatSlab().design(gateInput()).utilizationMarkerCheck
        assertEquals("both editions must name the geometry gate with the same sentence", ecp, aci)
    }

    @Test
    fun theGateSentenceCarriesNoColonOfItsOwn() {
        val ecp = ECPFlatSlab().design(gateInput()).utilizationMarkerCheck
        assertEquals(
            "the card prints n/a, then a colon, then this sentence, so a colon inside it would read as two",
            "Invalid spans \u2014 column wider than span",
            ecp
        )
    }
}
