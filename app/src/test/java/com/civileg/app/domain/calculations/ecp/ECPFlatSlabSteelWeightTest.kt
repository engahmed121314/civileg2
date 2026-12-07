package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The panel steel weight is an area per metre of width times the length the bars run times the width
 * they are distributed across, in each direction. Pinned by hand so the units cannot drift back.
 */
class ECPFlatSlabSteelWeightTest {

    private val engine = ECPFlatSlab()

    @Test
    fun `six by six panel at 1000 mm2 per metre each way`() {
        // X: 1000 mm2/m x 6 m of width = 6000 mm2, run 6 m = 36.0e6 mm3. Same in Y. 72.0e6 mm3
        // = 0.072 m3 x 7850 kg/m3 = 565.2 kg.
        assertEquals(565.2, engine.steelWeightPerPanelKg(1000.0, 1000.0, 6.0, 6.0), 0.1)
    }

    @Test
    fun `eight by six panel with different steel each way`() {
        // (800 + 600) mm2/m x 8 m x 6 m x 1000 = 67.2e6 mm3 = 0.0672 m3 x 7850 = 527.5 kg.
        assertEquals(527.5, engine.steelWeightPerPanelKg(800.0, 600.0, 8.0, 6.0), 0.1)
    }

    @Test
    fun `the old expression is not what this computes`() {
        // The old line was (asX * lx_mm + asY * ly_mm) / 1e9 * 7850, which gave 94.2 kg here.
        val old = (1000.0 * 6000.0 + 1000.0 * 6000.0) / 1e9 * 7850.0
        assertEquals(94.2, old, 0.1)
        assertEquals(565.2, engine.steelWeightPerPanelKg(1000.0, 1000.0, 6.0, 6.0), 0.1)
    }

    @Test
    fun `a degenerate panel returns zero rather than a division artefact`() {
        assertEquals(0.0, engine.steelWeightPerPanelKg(1000.0, 1000.0, 0.0, 6.0), 0.0)
    }
}
