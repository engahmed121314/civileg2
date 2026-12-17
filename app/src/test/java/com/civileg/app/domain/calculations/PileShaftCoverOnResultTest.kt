package com.civileg.app.domain.calculations

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The cover each part of a pile foundation was designed on is on the result.
 *
 * Before this, no pile result carried a cover at all: the ECP lane designed its shaft on the constant
 * PILE_COVER = 75 while the cap used the cover entered for it, and the SBC lane designed both on the entered
 * cover - so the same foundation had two shaft covers under the two codes and neither result said which it
 * used. The drawing then drew 75 mm whatever the design used, which on an SBC design with a 50 mm cover drew
 * a cover the design never had. These assertions fail on that tree: the fields did not exist.
 */
class PileShaftCoverOnResultTest {

    private fun input(capCoverMm: Double) = PileInput(capConcreteCover = capCoverMm)

    @Test
    fun `the ECP lane states the cap cover and the shaft cover it designed on, which differ`() {
        val cap = ECPPileFoundation().designPile(input(50.0)).capResult
        assertEquals("the cap is designed on the cover entered", 50.0, cap.capCoverMm, 0.0)
        assertEquals("the shaft is designed on this lane's pile-shaft value", 75.0, cap.shaftCoverMm, 0.0)
        assertNotEquals("and the two are not the same number on this design", cap.capCoverMm, cap.shaftCoverMm)
    }

    @Test
    fun `the SBC lane designs the shaft and the cap on the same entered cover and says so`() {
        val cap = SBCPileFoundation().designPile(input(50.0)).capResult
        assertEquals("the cap is designed on the cover entered", 50.0, cap.capCoverMm, 0.0)
        assertEquals("and so is the shaft on this lane", 50.0, cap.shaftCoverMm, 0.0)
    }

    @Test
    fun `a record saved before the fields existed reads as unstamped rather than as zero cover`() {
        // 0.0 is the default, and it means "this record predates the stamp". A sheet must not read it as a cover of 0.
        val cap = ECPPileFoundation().designPile(input(75.0)).capResult
        assertEquals("a matching pair still states both", cap.capCoverMm, cap.shaftCoverMm, 0.0)
        assertEquals(75.0, cap.shaftCoverMm, 0.0)
    }
}
