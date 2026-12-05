package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rib-shear and utilization cells of the waffle rib card. ECP 203-2025 4-2-2-1-6(د)(2) permits
 * concrete-only shear design only up to max(250 mm, 2.5 ts, bw/2), which is 250 mm for a 150 mm rib under a
 * 50 mm topping. Above it the engine computes no capacity, and the shear cell carries the engine's own sentence:
 * the clause, the limit in mm, this rib's depth and the rib-link instruction. Below it the cell is the computed
 * capacity and nothing else.
 */
class RibShearDisplayTest {

    private fun ecpRib(ribHeightMm: Double) = ECPWaffleSlabDesign()
        .designRib(30.0, 400.0, 150.0, ribHeightMm, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)

    private fun sbcRib() = SBCWaffleSlabDesign()
        .designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)

    @Test
    fun `outside the depth limit the shear cell is the engine's own sentence, with the clause and the link instruction`() {
        val rib = ecpRib(300.0)
        assertTrue("the rib is outside the limit, so no capacity is computed", rib.shearReinforcement.concreteShearCapacity.isNaN())
        val cell = RibShearDisplay.cell(rib)
        assertNotNull(cell)
        assertEquals("the cell is the engine's reason, verbatim", rib.shearReinforcement.warnings.first(), cell)
        assertTrue(cell!!.contains("4-2-2-1-6"))
        assertTrue(cell.contains("250"))
        assertTrue(cell.contains("links"))
    }

    @Test
    fun `inside the depth limit the shear cell is the computed capacity and nothing else`() {
        val rib = ecpRib(250.0)
        assertTrue(rib.shearReinforcement.concreteShearCapacity > 0.0)
        val cell = RibShearDisplay.cell(rib)
        assertNotNull(cell)
        assertEquals(String.format("Vc = %.1f kN", rib.shearReinforcement.concreteShearCapacity), cell)
        assertTrue(cell!!.startsWith("Vc = "))
        assertFalse(cell.contains("4-2-2-1-6"))
    }

    @Test
    fun `a rib with no computed capacity and no reason gets no shear cell`() {
        // The SBC rib path builds the shear result without computing anything: the capacity stays at the 0.0
        // default, which is not a capacity, and it gives no reason sentence. No row, and no zero printed.
        val rib = sbcRib()
        assertEquals(0.0, rib.shearReinforcement.concreteShearCapacity, 0.0)
        assertTrue(rib.shearReinforcement.warnings.isEmpty())
        assertNull(RibShearDisplay.cell(rib))
    }

    @Test
    fun `the utilization figure is printed with its scope, and only where a section was designed`() {
        // Outside the limit the engine still reports the real flexure ratio; the shear capacity is not in it.
        val outside = ecpRib(300.0)
        val u = RibShearDisplay.utilization(outside)
        assertNotNull(u)
        assertEquals(String.format("%.1f%%", outside.utilizationRatio * 100), u!!.percent)
        assertFalse("no shear capacity is in this ratio", u.shearCapacityIncluded)

        // Inside the limit the ratio is the demand over the computed capacity and shear is part of it.
        assertTrue(RibShearDisplay.utilization(ecpRib(250.0))!!.shearCapacityIncluded)
    }

    @Test
    fun `a rib with no designed section prints no utilization figure`() {
        // The SBC path returns a zeroed flexure result with no effective depth: 0.0 ratio and 0.0 capacity are
        // defaults, so a percentage there would be a number that looks computed and is not.
        val rib = sbcRib()
        assertEquals(0.0, rib.ribEffectiveDepthMm, 0.0)
        assertEquals(0.0, rib.utilizationRatio, 0.0)
        assertNull(RibShearDisplay.utilization(rib))
    }
}
