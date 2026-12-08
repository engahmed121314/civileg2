package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.beam.BeamBarLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rib check row is a verdict only when a check ran. A rib with no shear clause, or a rib the engine
 * refuses, computed nothing: its row says so and carries no ratio, instead of printing FAIL.
 */
class WaffleRibCheckComputedTest {

    private fun design(shear: WaffleRibCalc.Shear?, ribHeight: Double = 300.0, clearSpan: Double = 6000.0) =
        WaffleRibCalc.design(
            code = BeamBarLayout.Code.ECP,
            diameters = listOf(12, 16, 20),
            flex = WaffleRibCalc.ecpFlex(30.0, 420.0, 100.0),
            ribWidth = 100.0, ribHeight = ribHeight, ribSpacing = 500.0, clearSpan = clearSpan,
            wuKnM2 = 12.6, coverMm = 25.0, linkMm = 0.0,
            minAs = { _, asCalc -> asCalc },
            shear = shear,
            shearNotComputedNote = "shear capacity not formed",
            warnings = mutableListOf(), codeNotes = mutableListOf()
        )

    @Test
    fun `no shear clause means no computed check, and no invented ratio`() {
        val rib = design(shear = null)
        assertFalse(rib.checkComputed)
        assertTrue(rib.shearReinforcement.utilizationRatio.isNaN())
        assertTrue(rib.utilizationIsFailureMarker)
    }

    @Test
    fun `a computed shear check that fails is still a verdict`() {
        val rib = design(shear = WaffleRibCalc.Shear(capacityKn = { _, _, _, _ -> 0.001 }, phi = 0.75, source = "test"))
        assertTrue(rib.checkComputed)
        assertFalse(rib.isSafe)
    }

    @Test
    fun `a refused rib computed nothing, so its row is not a verdict`() {
        val rib = design(
            shear = WaffleRibCalc.Shear(capacityKn = { _, _, _, _ -> 50.0 }, phi = 0.75, source = "test"),
            ribHeight = 120.0, clearSpan = 12000.0
        )
        assertFalse(rib.checkComputed)
        assertEquals(0, rib.flexureReinforcement.bars)
        assertEquals(0.0, rib.ribEffectiveDepthMm, 0.0)
    }
}
