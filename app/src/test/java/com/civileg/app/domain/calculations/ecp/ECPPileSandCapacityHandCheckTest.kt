package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.SoilType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PILE-SAND-1: sand shaft and tip from the design reference:
 * shaft Fs = K_HC * sigma' * tan(3/4 phi), sigma' at mid length, K_HC table 4-6
 * tip qb = q * Nq, Nq table 4-5 (phi' 25/30/35/40 -> 15/30/75/150), phi' = (phi+40)/2 driven, phi-3 bored.
 * Inputs: D 0.6 m, L 15 m, gamma 18, water table 5 m, embedment 1.5 (factor 0.5), area 0.282743 m2, perimeter 1.884956 m.
 *   sigma'(7.5) = 18*5 + 8.19*2.5 = 110.475;  sigma'(15) = 18*5 + 8.19*10 = 171.9
 * BORED phi 30: K_HC 0.7, tan(22.5 deg)=0.414214 -> Fs 32.032 kPa, Qs 905.688 kN; phi' 27 -> Nq 15+15*2/5 = 21;
 *   Qb = 21*171.9*0.282743*0.5 = 510.338 kN; Qa = 1416.026/3 = 472.009 kN   (was shaft 463.854, tip 972.072, Qa 478.642)
 * BORED phi 35: Qs 1078.275 (Fs 38.136), phi' 32 -> Nq 48, Qb 1166.486, Qa 748.254 (was Qa 847.288)
 * DRIVEN phi 30: K_HC 1.0, Fs 45.760, Qs 1293.840; phi' 35 -> Nq 75, Qb 1822.634, Qa 1038.825 (was 756.954)
 */
class ECPPileSandCapacityHandCheckTest {
    private val engine = ECPPileFoundation()

    private fun cap(t: PileType, phi: Double) =
        engine.calculatePileCapacity(PileInput(pileType = t, soilType = SoilType.SAND, phi = phi))

    @Test fun boredPhi30() {
        val r = cap(PileType.BORED, 30.0)
        assertEquals(905.688, r.shaftResistance, 1e-2)
        assertEquals(510.338, r.endBearingResistance, 1e-2)
        assertEquals(472.009, r.allowableCapacity, 1e-2)
    }

    @Test fun boredPhi35() {
        val r = cap(PileType.BORED, 35.0)
        assertEquals(1078.275, r.shaftResistance, 1e-2)
        assertEquals(1166.486, r.endBearingResistance, 1e-2)
        assertEquals(748.254, r.allowableCapacity, 1e-2)
    }

    @Test fun drivenPhi30() {
        val r = cap(PileType.DRIVEN, 30.0)
        assertEquals(1293.840, r.shaftResistance, 1e-2)
        assertEquals(1822.634, r.endBearingResistance, 1e-2)
        assertEquals(1038.825, r.allowableCapacity, 1e-2)
    }

    @Test fun nqTableInterpolation() {
        assertEquals(15.0, engine.nqTable45(20.0) ?: Double.NaN, 1e-9)
        assertEquals(30.0, engine.nqTable45(30.0) ?: Double.NaN, 1e-9)
        assertEquals(52.5, engine.nqTable45(32.5) ?: Double.NaN, 1e-9)
        assertEquals(112.5, engine.nqTable45(37.5) ?: Double.NaN, 1e-9)
        assertEquals(150.0, engine.nqTable45(45.0) ?: Double.NaN, 1e-9)
    }
}
