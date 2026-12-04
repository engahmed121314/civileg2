package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dragload reaches the shaft steel, not only the axial utilisation.
 *
 * The engine's steel call takes the governing pile load plus that pile's negative skin friction.
 * Nothing pinned that: the bar string can be identical with and without the dragload, so a pin on
 * the bars would prove nothing. The pin is on the required area, which moves.
 *
 * Case, all engines: 4 piles, D 600, spacing 3.0 m, P 16,000 kN service, M 800 kN.m, cu 50,
 * embedment 15 m, no lateral load.
 *   governing pile 4222.22 kN from the elastic distribution, M/4 = 200 kN.m head moment per pile.
 *   SBC and ACI: dragload 40.52 kN on that pile.
 *     SBC required area with the dragload 17,959.80 mm2, without it 17,606.04 mm2 (+353.76, +2.01%).
 *     ACI required area with the dragload 5,263.94 mm2, without it 5,030.87 mm2 (+233.07, +4.63%).
 *   The difference is the point: the axial enters the demand, so 40.52 kN on 4222.22 kN is worth
 *   2.01% of the SBC steel and 4.63% of the ACI steel at constant moment.
 *
 * ECP is not pinned here, and the reason is the input, not the engine. This case sets embedment
 * equal to the pile length (15 m of 15 m), which makes ECP's compressible depth nil by
 * construction - its model is pileLength minus embedmentDepth - so ECP reports zero dragload and
 * there is no term to exercise. On defaults, where embedment is 1.5 m, ECP gives 445.32 kN on the
 * same cu 50 clay: it is soil-aware and per pile (adhesion x cu over the compressible depth for
 * clay, the beta method for sand), while SBC and ACI use the sand formula over the depth to the
 * water table whatever the soil. Nobody has located a clause for any of the three models, and that
 * disagreement is a separate open question this pin does not settle. The ECP assertion below
 * records the degenerate input, nothing more.
 */
class PileDragloadSteelPinTest {
    private fun input() = PileInput(
        axialLoad = 16000.0, momentLoad = 800.0, lateralLoad = 0.0, cu = 50.0, spacing = 3.0,
        embedmentDepth = 15.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0, numberOfPiles = 4
    )

    @Test fun sbcSteelCarriesTheDragload() {
        val i = input()
        val engine = SBCPileFoundation()
        val r = engine.designPile(i)
        assertEquals(4222.22, r.governingPileLoadKn, 0.5)
        assertEquals(40.52, r.negativeSkinFriction, 0.5)
        val withDrag = engine.designPileReinforcement(i, r.governingPileLoadKn + r.negativeSkinFriction, i.momentLoad / 4.0)
        val without = engine.designPileReinforcement(i, r.governingPileLoadKn, i.momentLoad / 4.0)
        assertEquals(17959.80, withDrag.requiredLongitudinalArea, 1.0)
        assertEquals(17606.04, without.requiredLongitudinalArea, 1.0)
        assertEquals(withDrag.requiredLongitudinalArea, r.pileReinforcement.requiredLongitudinalArea, 1e-6)
        assertTrue(r.pileReinforcement.requiredLongitudinalArea > without.requiredLongitudinalArea)
    }

    @Test fun aciSteelCarriesTheDragload() {
        val i = input()
        val engine = ACIPileFoundation()
        val r = engine.designPile(i)
        assertEquals(4222.22, r.governingPileLoadKn, 0.5)
        assertEquals(40.52, r.negativeSkinFriction, 0.5)
        val withDrag = engine.designPileReinforcement(i, r.governingPileLoadKn + r.negativeSkinFriction, i.momentLoad / 4.0)
        val without = engine.designPileReinforcement(i, r.governingPileLoadKn, i.momentLoad / 4.0)
        assertEquals(5263.94, withDrag.requiredLongitudinalArea, 1.0)
        assertEquals(5030.87, without.requiredLongitudinalArea, 1.0)
        assertEquals(withDrag.requiredLongitudinalArea, r.pileReinforcement.requiredLongitudinalArea, 1e-6)
        assertTrue(r.pileReinforcement.requiredLongitudinalArea > without.requiredLongitudinalArea)
    }

    @Test fun ecpReportsNoDragloadWhenEmbedmentEqualsThePileLength() {
        // Degenerate input, recorded so nobody reads it as "ECP has no dragload term": embedment 15 m
        // of a 15 m pile leaves no compressible depth, so ECP returns zero by construction. On the
        // defaults (embedment 1.5 m) the same clay gives 445.32 kN.
        val r = ECPPileFoundation().designPile(input())
        assertEquals(0.0, r.negativeSkinFriction, 1e-9)
    }
}
