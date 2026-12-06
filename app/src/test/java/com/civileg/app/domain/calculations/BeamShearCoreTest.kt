package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hand calculations for BeamShearCore.limits.
 * ECP 203-2025: root = sqrt(25/1.5) = 4.08248; qcu = 0.16 root = 0.65320 (Eq 4-29);
 *   qu,max = 0.7 root = 2.85774; fyd = 360/1.15 = 313.043.
 * ACI / SBC: f'c = 0.8 x 25 = 20, sqrt = 4.47214; Vc = 0.17 x 4.47214 = 0.76026;
 *   phi Vc = 0.57020; qu,max = 0.75 x (0.17 + 0.66) x 4.47214 = 2.78396.
 */
class BeamShearCoreTest {

    @Test fun ecpLimits() {
        val l = BeamShearCore.limits(DesignCode.ECP, 25.0, 360.0)
        assertEquals(0.65320, l.concreteStress, 1e-4)
        assertEquals(2.85774, l.quMax, 1e-4)
        assertEquals(313.043, l.fyd, 1e-3)
    }

    @Test fun aciUsesPhiAndCap() {
        val l = BeamShearCore.limits(DesignCode.ACI, 25.0, 360.0)
        assertEquals(0.76026, l.concreteStress, 1e-4)
        assertEquals(0.57020, l.noStirrupLimit, 1e-4)
        assertEquals(2.78396, l.quMax, 1e-4)
    }

    /*
     * Wide beam, ECP, fcu 25, fy 360, b = 600, d = 500, Vu = 50 kN (qu = 0.1667 <= 0.6532, minimum steel only).
     * legs = max(4, ceil(600/250) + 1) = max(4, 4) = 4. avMin = max(0.4/360, 0.0010) x 600 = 0.0011111 x 600 = 0.66667 mm2/mm.
     * Ø8, 4 legs: Av = 4 x 50.265 = 201.06; Av/avMin = 301.6 mm; capped at 200 -> 200 mm.
     * With the old 2 legs: Av = 100.53; 100.53 / 0.66667 = 150.8 mm, so Ø8 @ 200 would be under the minimum (0.5027 < 0.6667).
     */
    @Test fun ecpWideBeamUsesFourLegsAndMeetsMinimum() {
        val r = BeamDesignEnginePart2.designShear(b = 600.0, d = 500.0, vu = 50.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, span = 6.0)
        assertEquals(4, r.legs)
        assertEquals(0.66667, r.avMin, 1e-4)
        assertEquals(200.0, r.spacingSupport, 1e-9)
        assertTrue(r.avProvided / r.spacingSupport >= r.avMin)
    }

    /*
     * Narrow ECP beam keeps 2 legs: b = 300, avMin = 0.33333; Ø8 2 legs: 100.53 / 0.33333 = 301.6 > 200 cap -> 200 mm.
     * Min-steel binding case: ECP fy 240, b = 450 (4 legs: max(4, ceil(1.8)+1 = 3) = 4): avMin = max(0.4/240 = 0.0016667, 0.0015) x 450 = 0.75 mm2/mm,
     * Ø8 4 legs: 201.06 / 0.75 = 268 mm > 200 cap -> 200 mm. Provided 201.06 / 200 = 1.005 >= 0.75.
     */
    @Test fun narrowBeamKeepsTwoLegs() {
        val r = shear(DesignCode.ECP, 50.0)
        assertEquals(2, r.legs)
        assertEquals(200.0, r.spacingSupport, 1e-9)
    }

    @Test fun aciSbcKeepTwoLegs() {
        assertEquals(2, BeamDesignEnginePart2.designShear(b = 600.0, d = 500.0, vu = 50.0, fcu = 25.0, fy = 360.0, code = DesignCode.ACI, span = 6.0).legs)
    }

    /* Min-steel binds when avMin is large: ECP fy 240, b = 1000, d = 500, Vu = 50: legs max(4, ceil(4)+1 = 5) = 5;
     * avMin = 0.0016667 x 1000 = 1.66667; Ø8 5 legs Av = 251.33; 251.33 / 1.66667 = 150.8 -> floor 25 = 150 mm (< the 200 cap). */
    @Test fun minimumSteelBindsOnVeryWideBeam() {
        val r = BeamDesignEnginePart2.designShear(b = 1000.0, d = 500.0, vu = 50.0, fcu = 25.0, fy = 240.0, code = DesignCode.ECP, span = 6.0)
        assertEquals(5, r.legs)
        assertEquals(150.0, r.spacingSupport, 1e-9)
        assertTrue(r.avProvided / r.spacingSupport >= r.avMin)
    }
}
