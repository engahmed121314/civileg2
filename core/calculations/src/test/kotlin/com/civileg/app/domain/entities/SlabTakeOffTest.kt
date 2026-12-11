package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Drop-panel take-off geometry. Hand values: a 2.0 m square drop, 100 mm thick, on a 6.0 x 6.0 m panel adds
 * 2.0 x 2.0 x 0.100 = 0.4 m3 over 36.0 m2, which is an equivalent thickness of 0.4 / 36.0 = 0.01111 m = 11.111 mm.
 */
class SlabTakeOffTest {

    private fun flatSlab(
        thickness: Double = 250.0,
        dropPanelThickness: Double = 100.0,
        dropPanelSize: Double = 2.0,
        panelLength: Double = 6.0,
        panelWidth: Double = 6.0
    ) = SlabType.FlatSlab(
        thickness = thickness,
        dropPanelThickness = dropPanelThickness,
        dropPanelSize = dropPanelSize,
        panelLength = panelLength,
        panelWidth = panelWidth,
        columnSize = 500.0
    )

    @Test
    fun `the drop adds its own volume, spread over the panel`() {
        val share = SlabTakeOff.dropShareThicknessMm(flatSlab())
        assertEquals("drop share over a 6.0 x 6.0 m panel: actual $share against expected 11.1111 mm",
            11.1111, share, 1e-4)
    }

    @Test
    fun `a bigger drop adds more than a smaller one`() {
        val small = SlabTakeOff.dropShareThicknessMm(flatSlab(dropPanelSize = 1.5))
        val large = SlabTakeOff.dropShareThicknessMm(flatSlab(dropPanelSize = 3.0))
        assertEquals("a 1.5 m drop: actual $small against expected 6.25 mm", 6.25, small, 1e-9)
        assertEquals("a 3.0 m drop: actual $large against expected 25.0 mm", 25.0, large, 1e-9)
    }

    @Test
    fun `a panel with no plan area has no drop share`() {
        val share = SlabTakeOff.dropShareThicknessMm(flatSlab(panelLength = 0.0))
        assertEquals("no panel area: actual $share against expected 0.0", 0.0, share, 0.0)
    }

    @Test
    fun `the old factors are gone, not tuned`() {
        // The ECP factor was 0.2 and the ACI 0.15 of the drop thickness: 20 mm and 15 mm on a 100 mm drop,
        // neither of which reads the drop's plan size. The geometry gives 11.111 mm for this slab.
        val share = SlabTakeOff.dropShareThicknessMm(flatSlab())
        assertEquals("the share must be the geometry, not a factor: actual $share", 11.1111, share, 1e-4)
    }
}
