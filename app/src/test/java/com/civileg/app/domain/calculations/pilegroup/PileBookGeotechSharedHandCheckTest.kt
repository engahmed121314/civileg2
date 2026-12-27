// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PILE-GEO-1: SBC and ACI single-pile capacity in clay and sand use the same the design reference
 * (2016) method as ECP (PILE-ALPHA-1/2, PILE-SAND-1; printed), because neither
 * SBC 304-CR-18 nor ACI 318-14 gives a geotechnical capacity method.
 * PILE-02: the invented end-bearing embedment factor min(embedment/(5D), 1) was removed (no printed
 * source), so the clay end bearing is the full Nc x cu x A and the sand end bearing the full Nq x sig' x A.
 *
 * Hand values (D 0.6 m, L 15 m, gamma 18, water table 5 m, SF 3.0; area = pi*0.6^2/4 = 0.2827433 m2):
 *   clay bored default: Qs = 0.35*50*(pi*0.6)*15 = 494.8008; Qb = 9*50*0.2827433 = 127.2345;
 *                       Qa = (494.8008 + 127.2345) / 3 = 207.3451 kN
 *   sand bored phi30:   phi' = 30-3 = 27 -> Nq = 15 + (30-15)*(27-25)/5 = 21 (printed table 4-5);
 *                       sig'(L) = 18*5 + (18-9.81)*10 = 171.9 kPa; sig'(L/2) = 90 + 8.19*2.5 = 110.475 kPa;
 *                       Qs = 0.7*110.475*tan(22.5 deg)*(pi*0.6)*15 = 905.6883;
 *                       Qb = 21*171.9*0.2827433 = 1020.6752; Qa = 1926.3635 / 3 = 642.1212 kN
 *   sand driven phi30:  phi' = (30+40)/2 = 35 -> Nq = 75; K 1.0 shaft: Qs = 1293.8404;
 *                       Qb = 75*171.9*0.2827433 = 3645.2685; Qa = 4939.1089 / 3 = 1646.3696 kN
 * Before PILE-02 the same cases read 186.139 / 472.009 / 1038.825 kN (embedment factor 0.5).
 */
class PileBookGeotechSharedHandCheckTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test fun clayBoredDefault() {
        for (e in engines) {
            val r = e.calculatePileCapacity(PileInput())
            assertEquals(494.801, r.shaftResistance, 1e-2)
            assertEquals(127.234, r.endBearingResistance, 1e-2)
            assertEquals(207.345, r.allowableCapacity, 1e-2)
        }
    }

    @Test fun sandBoredPhi30() {
        for (e in engines) {
            val r = e.calculatePileCapacity(PileInput(soilType = SoilType.SAND, phi = 30.0))
            assertEquals(905.688, r.shaftResistance, 1e-2)
            assertEquals(1020.675, r.endBearingResistance, 1e-2)
            assertEquals(642.121, r.allowableCapacity, 1e-2)
        }
    }

    @Test fun sandDrivenPhi30() {
        for (e in engines) {
            val r = e.calculatePileCapacity(PileInput(pileType = PileType.DRIVEN, soilType = SoilType.SAND, phi = 30.0))
            assertEquals(1646.370, r.allowableCapacity, 1e-2)
        }
    }
}
