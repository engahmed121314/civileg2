package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deflection on the ACI/SBC flat slab path: the live estimate against l/360 of the governing span (Table 24.2.2).
 *
 * Nothing drove this before - the ACI clause test does not mention deflection - so the limit wiring was unproven on
 * the page that offers three codes. 6.0 x 7.5 m panel, 250 mm slab: the governing span is 7500 mm, so l/360 = 20.83 mm.
 */
class ACIFlatSlabDeflectionTest {

    private val engine = ACIFlatSlab()

    private fun design(live: Double, thickness: Double = 250.0) = engine.design(
        FlatSlabInput(
            lx = 6000.0, ly = 7500.0, slabThickness = thickness,
            fcu = 30.0, fy = 420.0, liveLoad = live, floorFinish = 2.0,
            columnWidth = 400.0, columnDepth = 400.0
        )
    )

    @Test
    fun `the live deflection is compared against l over 360 of the governing span`() {
        val r = design(live = 3.0)
        assertEquals("the limit is the governing span over 360", 7500.0 / 360.0, r.allowableDeflection, 1e-6)
        assertTrue("an estimate has to be a positive number: ${r.deflection}", r.deflection > 0.0)
        assertEquals("the verdict follows the comparison", r.deflection <= r.allowableDeflection, r.deflectionOk)
    }

    @Test
    fun `more live load deflects more, and a thicker slab deflects less`() {
        val light = design(live = 2.0)
        val heavy = design(live = 8.0)
        assertTrue("live load raises the live estimate: ${light.deflection} then ${heavy.deflection}",
            heavy.deflection > light.deflection)
        val thick = design(live = 3.0, thickness = 300.0)
        assertTrue("a 300 mm slab deflects less than a 250 mm one: ${thick.deflection} against ${design(3.0).deflection}",
            thick.deflection < design(live = 3.0).deflection)
    }
}
