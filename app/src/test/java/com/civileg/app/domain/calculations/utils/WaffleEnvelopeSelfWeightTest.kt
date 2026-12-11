package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class WaffleEnvelopeSelfWeightTest {

    @Test
    fun `the waffle envelope is the full solid depth at 25 kN per m3`() {
        // 250 mm topping + 50 mm rib: 0.30 m x 25 = 7.50 kN/m2, no credit for the voids.
        assertEquals(
            "the envelope at 250 + 50 mm must be 7.50 kN/m2, got ${waffleEnvelopeSelfWeightKnM2(250.0, 50.0)}",
            7.5, waffleEnvelopeSelfWeightKnM2(250.0, 50.0), 1e-9)
        assertEquals(
            "the envelope must equal the inline expression it replaced, 25 (t + h) / 1000 = 7.50, got ${waffleEnvelopeSelfWeightKnM2(250.0, 50.0)}",
            25.0 * (250.0 + 50.0) / 1000.0, waffleEnvelopeSelfWeightKnM2(250.0, 50.0), 1e-12)
    }

    @Test
    fun `the waffle engine reports the own weight it added and the total dead load`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 6000.0,
            ribSpacing = 600.0, ribWidth = 120.0, ribHeight = 400.0,
            toppingThickness = 75.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 25.0, fy = 360.0,
            liveLoad = 3.0, deadLoad = 4.0,
            clearCover = 25.0, designCode = DesignCode.ECP, supportCase = SupportCase.ON_BEAMS
        )
        val r = ECPWaffleSlabDesign().design(input)
        // 75 mm topping + 400 mm rib = 475 mm solid at 25 kN/m3 = 11.875 kN/m2; the entered 4.0 is superimposed.
        assertNotNull("the engine must report the own weight it added, got null", r.ownWeightKnM2)
        assertNotNull("the engine must report the total dead load, got null", r.totalDeadLoadKnM2)
        val own = r.ownWeightKnM2 ?: Double.NaN
        val total = r.totalDeadLoadKnM2 ?: Double.NaN
        assertEquals(
            "own weight for a 475 mm solid envelope must be 11.875 kN/m2, got ${r.ownWeightKnM2}",
            11.875, own, 1e-9)
        assertEquals(
            "total dead load must be the entered 4.0 plus 11.875 = 15.875 kN/m2, got ${r.totalDeadLoadKnM2}",
            15.875, total, 1e-9)
        assertEquals(
            "the total must be the entered load plus the reported own weight, got ${r.totalDeadLoadKnM2}",
            input.deadLoad + own, total, 1e-12)
    }
}
