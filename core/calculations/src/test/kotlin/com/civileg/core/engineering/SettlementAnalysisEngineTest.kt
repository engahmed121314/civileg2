package com.civileg.core.engineering

import com.civileg.core.engineering.SettlementAnalysisEngine.SoilLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three defects this engine carried, each pinned by the case that shows it.
 *
 * The worked case is a two-layer profile under a 2.0 m square footing at 150 kPa:
 *
 *   L1 clay: H 2.0 m, gamma 18, Es 8000 kPa, mu 0.35, Cc 0.25, Cr 0.05, e0 0.9, pc 110 kPa
 *   L2 clay: H 3.0 m, gamma 19, Es 12000 kPa, mu 0.30, Cc 0.30, e0 1.0, pc none
 *
 * Before, the engine gave total 400.4973 mm:
 *   si sat inside the layer loop with no layer thickness in it, so the whole elastic settlement was
 *   added once per layer:
 *     150*2*(1-0.35^2)/8000*1000  = 32.9063
 *     150*2*(1-0.30^2)/12000*1000 = 22.7500
 *     si = 55.6562 mm, twice the same estimate for one profile
 *   delta_sigma was taken at the layer top:
 *     L1 z=0: 600/(2*2) = 150 kPa on sigma0 18 -> 0.25/1.9*2*log10(168/18) = 255.2728 mm
 *     L2 z=2: 600/(4*4) = 37.5 kPa on sigma0 64.5 -> 0.30/2*3*log10(102/64.5) = 89.5682 mm
 *     sc = 344.8410 mm
 *
 * After:
 *   si once, with Es 10400 and mu 0.32 weighted over the 5 m profile:
 *     150*2*(1-0.32^2)/10400*1000 = 25.8923 mm
 *   sc per layer at mid-height, with pc read:
 *     L1 at z 1.0: delta_sigma 600/(3*3) = 66.667, sigma_f 84.667 <= pc 110, so Cr governs:
 *       0.05/1.9*2*log10(84.667/18) = 35.3916 mm
 *     L2 at z 3.5: delta_sigma 600/(5.5*5.5) = 19.8347, sigma_f 84.335, no pc, Cc:
 *       0.30/2.0*3*log10(84.335/64.5) = 52.4010 mm
 *     sc = 87.7926 mm
 *   total 113.6849 mm
 */
class SettlementAnalysisEngineTest {

    private val tolerance = 0.001

    private fun twoLayerProfile(): List<SoilLayer> = listOf(
        SoilLayer(
            name = "L1 clay", thickness = 2.0, unitWeight = 18.0, elasticModulus = 8000.0,
            poissonRatio = 0.35, cc = 0.25, cr = 0.05, e0 = 0.9, pc = 110.0
        ),
        SoilLayer(
            name = "L2 clay", thickness = 3.0, unitWeight = 19.0, elasticModulus = 12000.0,
            poissonRatio = 0.30, cc = 0.30, cr = null, e0 = 1.0, pc = null
        )
    )

    private fun run(layers: List<SoilLayer>) = SettlementAnalysisEngine.calculateSettlement(
        bearingPressure = 150.0, width = 2.0, length = 2.0, layers = layers, limit = 50.0
    )

    @Test
    fun `two-layer worked case matches the hand calculation`() {
        val r = run(twoLayerProfile())
        assertEquals("immediate settlement, one estimate for the profile", 25.8923, r.immediateSettlement, 25.8923 * tolerance)
        assertEquals("consolidation at mid-height with pc", 87.7926, r.consolidationSettlement, 87.7926 * tolerance)
        assertEquals("total", 113.6849, r.totalSettlement, 113.6849 * tolerance)
        assertTrue("400.5 mm before this change", r.totalSettlement < 200.0)
    }

    @Test
    fun `immediate settlement does not scale with the layer count`() {
        // Same modulus and Poisson ratio in both layers, so the weighted average is the same either way.
        // Two layers of 2.5 m must give the same immediate settlement as one layer of 5.0 m; before, the
        // two-layer form added the same number twice and came out at exactly twice the one-layer value.
        val one = run(listOf(SoilLayer("one", 5.0, 18.0, 10000.0, 0.30, cc = 0.25, e0 = 0.9)))
        val two = run(
            listOf(
                SoilLayer("a", 2.5, 18.0, 10000.0, 0.30, cc = 0.25, e0 = 0.9),
                SoilLayer("b", 2.5, 18.0, 10000.0, 0.30, cc = 0.25, e0 = 0.9)
            )
        )
        // 150*2*(1-0.30^2)/10000*1000 = 27.3 mm
        assertEquals("one layer of 5 m", 27.3, one.immediateSettlement, 0.01)
        assertEquals("two layers of 2.5 m", one.immediateSettlement, two.immediateSettlement, 1e-9)
    }

    @Test
    fun `pc decides the branch and the preconsolidation pressure is read`() {
        // The same profile with pc removed and Cr ignored is a normally consolidated soil: Cc governs
        // both layers and the consolidation term is 229.3589 mm, 141.6 mm more than the 87.7926 mm the
        // recompression branch gives. pc is the only input that separates the two.
        val normallyConsolidated = twoLayerProfile().map { it.copy(pc = null, cr = null) }
        val nc = run(normallyConsolidated)
        assertEquals("normally consolidated consolidation", 229.3589, nc.consolidationSettlement, 229.3589 * tolerance)
        val withPc = run(twoLayerProfile())
        assertTrue(
            "reading pc must change the answer: ${withPc.consolidationSettlement} against ${nc.consolidationSettlement}",
            withPc.consolidationSettlement < nc.consolidationSettlement
        )
    }
}
