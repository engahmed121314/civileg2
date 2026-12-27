// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 * Case, all engines: 4 piles, D 600, spacing 3.0 m, P 16,000 kN service, M 800 kN.m, cu 50 (clay),
 * pile length 15 m (default), embedment 10 m, no lateral load, settling-layer depth entered as 5.0 m
 * (PILE-NSF-5: with no depth entered there is no dragload). The dragload depth is the entered depth limited to
 * the shaft above the tip, min(5.0, 15 - 10) = 5.0 m; at embedment 15 m that limit is 0 and the dragload would be 0.
 * The shaft steel call reads the governing pile load and the dragload only, so the embedment does not move it.
 *   governing pile 4222.22 kN from the elastic distribution, M/4 = 200 kN.m head moment per pile.
 *   dragload (all three engines, clay adhesion) = 0.35 x 50 = 17.5 kPa x pi x 0.6 x 5.0 = 164.934 kN.
 *   Shaft section: d = 600 - 75 - 10 = 515 mm, lever arm 0.7 d = 360.5 mm, Ag = 282,743 mm2.
 *   SBC (Pu = 1.7 P, Mu = 1.7 M, phi 0.9 flexure, 0.8 x 0.65 axial):
 *     with the dragload (4222.22 + 164.934 = 4387.16 kN) the axial term governs: required area 19,045.85 mm2;
 *     without it (4222.22 kN) 17,606.04 mm2. The dragload adds 1,439.80 mm2 (+8.18%).
 *   ACI (Pu = max(1.4 P, 1.2 P), Mu likewise, tied phi 0.65):
 *     with the dragload required area 5,979.45 mm2, without it 5,030.87 mm2 (+948.58, +18.86%).
 *   The difference is the point: the axial enters the demand, so 164.934 kN on 4222.22 kN is worth
 *   8.18% of the SBC steel and 18.86% of the ACI steel at constant moment.
 *
 * ECP is not pinned on steel here. With the depth entered its dragload is the same 164.934 kN as the other
 * two engines (the depth and the clay adhesion are shared), which the ECP assertion below pins.
 */
class PileDragloadSteelPinTest {
    private fun input() = PileInput(
        axialLoad = 16000.0, momentLoad = 800.0, lateralLoad = 0.0, cu = 50.0, spacing = 3.0,
        embedmentDepth = 10.0, settlingLayerDepth = 5.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0, numberOfPiles = 4
    )

    @Test fun sbcSteelCarriesTheDragload() {
        val i = input()
        val engine = SBCPileFoundation()
        val r = engine.designPile(i)
        assertEquals(4222.22, r.governingPileLoadKn, 0.5)
        assertEquals(164.934, r.negativeSkinFriction, 0.01)
        val withDrag = engine.designPileReinforcement(i, r.governingPileLoadKn + r.negativeSkinFriction, i.momentLoad / 4.0)
        val without = engine.designPileReinforcement(i, r.governingPileLoadKn, i.momentLoad / 4.0)
        assertEquals(19045.85, withDrag.requiredLongitudinalArea, 1.0)
        assertEquals(17606.04, without.requiredLongitudinalArea, 1.0)
        assertEquals(withDrag.requiredLongitudinalArea, r.pileReinforcement.requiredLongitudinalArea, 1e-6)
        assertTrue(r.pileReinforcement.requiredLongitudinalArea > without.requiredLongitudinalArea)
    }

    @Test fun aciSteelCarriesTheDragload() {
        val i = input()
        val engine = ACIPileFoundation()
        val r = engine.designPile(i)
        assertEquals(4222.22, r.governingPileLoadKn, 0.5)
        assertEquals(164.934, r.negativeSkinFriction, 0.01)
        val withDrag = engine.designPileReinforcement(i, r.governingPileLoadKn + r.negativeSkinFriction, i.momentLoad / 4.0)
        val without = engine.designPileReinforcement(i, r.governingPileLoadKn, i.momentLoad / 4.0)
        assertEquals(5979.45, withDrag.requiredLongitudinalArea, 1.0)
        assertEquals(5030.87, without.requiredLongitudinalArea, 1.0)
        assertEquals(withDrag.requiredLongitudinalArea, r.pileReinforcement.requiredLongitudinalArea, 1e-6)
        assertTrue(r.pileReinforcement.requiredLongitudinalArea > without.requiredLongitudinalArea)
    }

    @Test fun ecpDragloadMatchesTheOtherEnginesOnTheSameEnteredDepth() {
        // Clay adhesion 17.5 kPa x pi x 0.6 x 5.0 m = 164.934 kN, the same on every engine.
        val r = ECPPileFoundation().designPile(input())
        assertEquals(164.934, r.negativeSkinFriction, 0.01)
    }
}
