package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The flat slab's PDF drawing gets the drop the design decided, not the drop the user typed.
 *
 * The report used to be handed `maxOf(dropSizeX, dropSizeY)` whatever the design had done, so a drop that failed
 * 6-2-5-2-d - excluded from the flexure and from the punching depth - was drawn in the one surface that leaves the
 * office, while the page's own sheet suppressed it. These assert the argument assembly rather than the Bitmap, because
 * the Bitmap cannot be read back.
 */
class FlatSlabPdfDropTest {

    @Test
    fun `a drop the design refused is not drawn at all`() {
        val d = flatSlabPdfDrop(
            dropSizeX = 1800.0, dropSizeY = 1800.0,
            enteredThicknessMm = 100.0, designThicknessMm = 100.0,
            dropTaken = false
        )
        assertEquals("a refused drop has no plan size on the sheet", 0.0, d.sizeMm, 0.0)
        assertEquals("and no depth", 0.0, d.thicknessMm, 0.0)
    }

    @Test
    fun `a drop the design took is drawn at the design's own depth`() {
        val d = flatSlabPdfDrop(
            dropSizeX = 1800.0, dropSizeY = 2000.0,
            enteredThicknessMm = 100.0, designThicknessMm = 150.0,
            dropTaken = true
        )
        assertEquals("the larger entered plan size is the square drawn", 2000.0, d.sizeMm, 0.0)
        assertEquals("the depth the design used, not the depth typed", 150.0, d.thicknessMm, 0.0)
    }

    @Test
    fun `a record that carries no design depth falls back to the entered one`() {
        val d = flatSlabPdfDrop(
            dropSizeX = 1500.0, dropSizeY = 1500.0,
            enteredThicknessMm = 120.0, designThicknessMm = 0.0,
            dropTaken = true
        )
        assertEquals(120.0, d.thicknessMm, 0.0)
    }
}
