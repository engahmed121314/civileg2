// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.SoilType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PILE-SAND-1: sand shaft and tip from the design reference:
 * shaft Fs = K_HC * sigma' * tan(3/4 phi), sigma' at mid length, K_HC table 4-6
 * tip qb = q * Nq, Nq table 4-5 (phi' 25/30/35/40 -> 15/30/75/150), phi' = (phi+40)/2 driven, phi-3 bored.
 * Inputs: D 0.6 m, L 15 m, gamma 18, water table 5 m, area 0.282743 m2, perimeter 1.884956 m.
 *   sigma'(7.5) = 18*5 + 8.19*2.5 = 110.475;  sigma'(15) = 18*5 + 8.19*10 = 171.9
 * BORED phi 30: K_HC 0.7, tan(22.5 deg)=0.414214 -> Fs 32.032 kPa, Qs 905.688 kN; phi' 27 -> Nq 15+15*2/5 = 21;
 *   Qb = 21*171.9*0.282743 = 1020.675 kN; Qa = (905.688+1020.675)/3 = 642.121 kN   (was shaft 463.854, tip 972.072, Qa 478.642)
 * BORED phi 35: Qs 1078.275 (Fs 38.136), phi' 32 -> Nq 48, Qb 48*171.9*0.282743 = 2332.972, Qa = 3411.247/3 = 1137.082 (was Qa 847.288)
 * DRIVEN phi 30: K_HC 1.0, Fs 45.760, Qs 1293.840; phi' 35 -> Nq 75, Qb 75*171.9*0.282743 = 3645.268,
 *   Qa = (1293.840+3645.268)/3 = 1646.370 (was 756.954)
 * PILE-02: the end-bearing values above no longer carry the old embedment factor min(embedment/5D, 1)
 * (0.5 for the default 1.5 m embedment); it had no printed source and was removed, so Qb doubled against
 * the old pins (510.338 / 1166.486 / 1822.634).
 */
class ECPPileSandCapacityHandCheckTest {
    private val engine = ECPPileFoundation()

    private fun cap(t: PileType, phi: Double) =
        engine.calculatePileCapacity(PileInput(pileType = t, soilType = SoilType.SAND, phi = phi))

    @Test fun boredPhi30() {
        val r = cap(PileType.BORED, 30.0)
        assertEquals(905.688, r.shaftResistance, 1e-2)
        assertEquals(1020.675, r.endBearingResistance, 1e-2)
        assertEquals(642.121, r.allowableCapacity, 1e-2)
    }

    @Test fun boredPhi35() {
        val r = cap(PileType.BORED, 35.0)
        assertEquals(1078.275, r.shaftResistance, 1e-2)
        assertEquals(2332.972, r.endBearingResistance, 1e-2)
        assertEquals(1137.082, r.allowableCapacity, 1e-2)
    }

    @Test fun drivenPhi30() {
        val r = cap(PileType.DRIVEN, 30.0)
        assertEquals(1293.840, r.shaftResistance, 1e-2)
        assertEquals(3645.268, r.endBearingResistance, 1e-2)
        assertEquals(1646.370, r.allowableCapacity, 1e-2)
    }

    @Test fun nqTableInterpolation() {
        // PILE-02: the clamps that returned 15 below phi' 25 and 150 above phi' 40 had no printed source
        // and were removed; outside the printed table range the table gives null and the page asks for a
        // friction angle inside it (a plain input prompt). The in-range interpolation is unchanged.
        assertNull(engine.nqTable45(20.0))
        assertEquals(30.0, engine.nqTable45(30.0)!!, 1e-9)
        assertEquals(52.5, engine.nqTable45(32.5)!!, 1e-9)
        assertEquals(112.5, engine.nqTable45(37.5)!!, 1e-9)
        assertNull(engine.nqTable45(45.0))
    }
}
