// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PILE-ALPHA-2: driven concrete pile in clay, the design reference printed table 4-4
 * (timber or concrete rows): cohesion c -> maximum adhesion Ca, linear between the table points:
 *   c 0 -> 0, 12.5 -> 12.5, 25 -> 24, 50 -> 37.5, 100 -> 47.5, 200 -> 65 kN/m2 (above 200: 65).
 * The code used alpha = 1.0 for DRIVEN, i.e. Fs = c (50 kPa at c = 50).
 * Hand values (D 600 mm, L 15 m, embedment 1.5 m, perimeter 1.8849556 m, compressible depth 13.5 m):
 *   c = 50 : Ca = 37.5  -> shaft 37.5*1.8849556*15 = 1060.288 kN, dragload 37.5*1.8849556*13.5 = 954.259 kN (was 50 -> 1413.717 / 1272.345)
 *   c = 75 : Ca = 37.5 + (75-50)/(100-50)*(47.5-37.5) = 42.5 -> shaft 1201.6 kN
 *   c = 150: Ca = 47.5 + (50/100)*17.5 = 56.25
 *   c = 300: Ca = 65 (table end) -> shaft 65*1.8849556*15 = 1837.832 kN
 */
class ECPPileDrivenAdhesionHandCheckTest {
    private val engine = ECPPileFoundation()

    @Test
    fun tablePointsAndInterpolation() {
        assertEquals(37.5, engine.clayUnitAdhesion(PileType.DRIVEN, 50.0), 1e-9)
        assertEquals(42.5, engine.clayUnitAdhesion(PileType.DRIVEN, 75.0), 1e-9)
        assertEquals(56.25, engine.clayUnitAdhesion(PileType.DRIVEN, 150.0), 1e-9)
        assertEquals(65.0, engine.clayUnitAdhesion(PileType.DRIVEN, 300.0), 1e-9)
        assertEquals(18.25, engine.clayUnitAdhesion(PileType.DRIVEN, 18.75), 1e-9)
    }

    @Test
    fun drivenShaftAndDragloadFollowTable() {
        val i = PileInput(pileType = PileType.DRIVEN, settlingLayerDepth = 13.5)
        assertEquals(1060.288, engine.calculatePileCapacity(i).shaftResistance, 1e-2)
        assertEquals(954.259, engine.calculateNegativeSkinFriction(i), 1e-2)
        assertEquals(1837.832, engine.calculatePileCapacity(PileInput(pileType = PileType.DRIVEN, cu = 300.0)).shaftResistance, 1e-2)
    }
}
