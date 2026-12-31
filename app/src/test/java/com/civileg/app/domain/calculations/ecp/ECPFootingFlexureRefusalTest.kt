package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A pad whose bending is past what a singly reinforced section can carry is refused, not drawn.
 *
 * ECP 203-2025 Eq 4-4 / Table 4-1 caps K = Mu / (fcu b d^2). Past that cap the steel the engine computes is the
 * arithmetic of a section that does not exist, and the engine used to warn and carry on: a 7350 mm pad came out as
 * 951 dia 16 at a 7.7 mm spacing - 17 tonnes of steel in one footing - and the page, the PDF, the BOQ and the saved
 * record all printed it as a quantity.
 *
 * This drives the real input through the engine. A 300 mm pad carrying 6000 kN on 200 kPa soil is far past the limit;
 * the same load on a 1500 mm pad is not, which is what makes the refusal a statement about the section rather than a
 * blanket refusal.
 */
class ECPFootingFlexureRefusalTest {

    private val footing = ECPFooting()

    private fun design(depthMm: Double, axialKn: Double = 6000.0) = footing.designIsolatedFooting(
        fcu = 25.0, fy = 400.0, columnWidth = 400.0, columnDepth = 400.0,
        axialLoad = axialKn, momentX = 0.0, momentY = 0.0,
        soilBearingCapacity = 200.0, footingDepth = depthMm,
        loadCombination = LoadCombination.DEAD_LIVE,
        serviceAxialLoad = axialKn / LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.ECP)
    )

    @Test
    fun `a pad past the singly reinforced limit is refused, not drawn`() {
        val r = design(300.0)
        val en = r.refusalEn
        assertNotNull("the engine has to refuse a section it cannot singly reinforce", en)
        assertNotNull("and refuse it in Arabic too", r.refusalAr)
        assertFalse("a refused design is not a safe design", r.isSafe)
        assertTrue(
            "the refusal names the clause it refused on: $en",
            en!!.contains("4-4") && en.contains("Table 4-1")
        )
        assertTrue(
            "and says what the reader can do next: $en",
            en.contains("Increase the footing thickness") && en.contains("design again")
        )
        assertTrue(
            "and states the number it could not carry: $en",
            en.contains("As = ")
        )
    }

    @Test
    fun `the same load on a pad that can carry it is not refused`() {
        val r = design(1500.0)
        assertNull("a section that can be singly reinforced is not refused: ${r.refusalEn}", r.refusalEn)
    }
}
