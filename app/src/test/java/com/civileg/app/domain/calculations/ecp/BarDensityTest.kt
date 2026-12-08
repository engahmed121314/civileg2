package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The per-metre bar figure is the density the layout delivers, and the label says when the spacing is a maximum. */
class BarDensityTest {

    @Test fun densityIsTheLayoutNotARoundedCount() {
        assertEquals(6.25, BarDensity.perMetre(160.0), 1e-9)
        assertEquals(6, BarDensity.barsThatFit(160.0))
        assertEquals(0.0, BarDensity.perMetre(0.0), 0.0)
        assertEquals(0, BarDensity.barsThatFit(0.0))
    }

    @Test fun labelStatesTheDensityAndSaysWhenTheSpacingIsTheMaximum() {
        assertEquals("Ø16 @ 160 mm = ${"%.1f".format(6.25)}/m", BarDensity.label(160.0, 16.0))
        assertTrue(BarDensity.label(300.0, 12.0, atMaximum = true).endsWith("(at the maximum spacing)"))
        assertEquals("Ø12 @ spacing not set", BarDensity.label(0.0, 12.0))
    }
}
