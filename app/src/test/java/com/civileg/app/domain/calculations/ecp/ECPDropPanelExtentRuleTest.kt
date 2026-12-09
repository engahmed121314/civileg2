package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 6-2-5-2 item د as the print sets it: the drop is not thinner than t/4, its extent from the column axes is at
 * least a sixth of the larger bay in each direction, and no more than a quarter of the smaller bay.
 *
 * Every case asserts the design's behaviour rather than a sentence: a drop the rule accepts is counted in the
 * design, a drop it rejects is not, so the arithmetic moves or it does not. A test on the wording would pass on
 * wrong arithmetic, which is how the third-of-the-span rule survived next to a sentence that said a sixth.
 */
class ECPDropPanelExtentRuleTest {

    private val engine = ECPFlatSlab()
    private fun noDrop() = engine.design(FlatSlabInput(lx = 6000.0, ly = 7500.0, slabThickness = 250.0))
    private fun withDrop(x: Double, y: Double, thickness: Double = 80.0) = engine.design(
        FlatSlabInput(lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
            dropThickness = thickness, dropSizeX = x, dropSizeY = y)
    )

    @Test
    fun `a drop at a sixth of each bay is counted`() {
        assertTrue("a drop at the rule's floor must be counted",
            withDrop(1000.0, 1250.0).utilizationRatio < noDrop().utilizationRatio)
    }

    @Test
    fun `a drop short of a sixth in one direction is not counted`() {
        assertEquals(noDrop().utilizationRatio, withDrop(1000.0, 1240.0).utilizationRatio, 1e-9)
    }

    @Test
    fun `a drop wider than a quarter of the smaller bay is not counted`() {
        assertEquals(noDrop().utilizationRatio, withDrop(1510.0, 1510.0).utilizationRatio, 1e-9)
    }

    @Test
    fun `a drop thinner than a quarter of the slab is not counted`() {
        assertEquals(noDrop().utilizationRatio, withDrop(1300.0, 1300.0, thickness = 60.0).utilizationRatio, 1e-9)
    }
}
