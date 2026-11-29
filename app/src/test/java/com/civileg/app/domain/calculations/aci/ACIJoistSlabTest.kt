package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * C-33: ACI 318M-14 joist slab — As,min per 9.6.1.2 and real bar selection.
 * Values hand-computed: fc' = 0.8 fcu = 24, d = 300 - 25 - 16/2 = 267 mm,
 * b (flange) = 500 mm, bw = 120 mm.
 */
class ACIJoistSlabTest {

    private lateinit var engine: ACIJoistSlab

    @Before
    fun setup() {
        engine = ACIJoistSlab()
    }

    private fun run(moment: Double) = engine.designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 120.0, ribSpacing = 500.0,
        totalThickness = 300.0, toppingThickness = 50.0, span = 4000.0,
        designMoment = moment, designShear = 10.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 16.0,
        barBondClass = BarBondClass.DEFORMED,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
    )

    @Test
    fun `flexure governs and bars are really selected`() {
        // Mu = 24 kN.m: Rn = 0.7481, rho = 0.001815, As = rho·b·d = 242.4 mm2
        // As,min = max(0.25√24/420, 1.4/420)·bw·d = 106.8 -> flexure governs.
        // Bar pick: 2xphi12 = 226.2 insufficient; 2xphi14 = 307.9 fits (50+16+28+25 = 119 <= 120).
        val r = run(24.0)
        assertEquals(242.4, r.requiredReinforcement, 2.0)
        assertEquals(14.0, r.barDiameter, 1e-9)
        assertEquals(307.88, r.providedReinforcement, 0.5)
        assertTrue(r.isSafe)
    }

    @Test
    fun `minimum steel governs at low moment`() {
        // Mu = 2 kN.m: As,req = 19.9 mm2 -> As,min = 106.8 governs; 1xphi12 = 113.1.
        val r = run(2.0)
        assertEquals(106.80, r.requiredReinforcement, 0.3)
        assertEquals(12.0, r.barDiameter, 1e-9)
        assertEquals(113.10, r.providedReinforcement, 0.3)
    }
}
