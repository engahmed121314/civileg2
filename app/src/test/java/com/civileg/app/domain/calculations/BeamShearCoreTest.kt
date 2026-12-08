package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand calculations for the beam page shear path (BeamDesignEnginePart2.designShear via BeamShearCore).
 * b = 300, d = 500, fcu = 25, fy = 360.
 *
 * ECP 203-2025: root = sqrt(25/1.5) = 4.08248; qcu = 0.16 root = 0.65320 (Eq 4-29); cracked 0.12 root = 0.48990 (Eq 4-30);
 * qu,max = 0.7 root = 2.85774; fyd = 360/1.15 = 313.043.
 *   Vu = 300 kN: qu = 300000/(300 x 500) = 2.0; qs = 2.0 - 0.48990 = 1.51010;
 *   Ø8 2 legs: Av = 100.531, s = 100.531 x 313.043 / (1.51010 x 300) = 69.5 mm < 75, so Ø10;
 *   Ø10: Av = 157.080, s = 157.080 x 313.043 / 453.03 = 108.5 mm, rounded down to 25 mm = 100 mm.
 *   Vu = 120 kN: qu = 0.8 > 0.6532, so stirrups are required (the old 0.24 model said none up to 0.98).
 * ACI / SBC: f'c = 0.8 x 25 = 20, sqrt = 4.47214; Vc = 0.17 x 4.47214 = 0.76026; phi Vc = 0.57020;
 *   qu,max = 0.75 x (0.17 + 0.66) x 4.472136 = 2.78390 (sqrt to six places: at 4.47214 the product rounds to 2.78391).
 *   Vu = 300 kN: qu = 2.0; qs = (2.0 - 0.57020)/0.75 = 1.90640;
 *   Ø8: s = 100.531 x 360 / (1.9064 x 300) = 63.3 mm < 75, so Ø10: s = 157.080 x 360 / 571.92 = 98.9 mm, floor to 25 = 75 mm.
 *   Vu = 97.5 kN: qu = 0.65, between phi Vc = 0.5702 and Vc = 0.7603: calculated stirrups, qs = (0.65 - 0.5702)/0.75 = 0.1064.
 */
class BeamShearCoreTest {
    private fun shear(code: DesignCode, vu: Double) =
        BeamDesignEnginePart2.designShear(b = 300.0, d = 500.0, vu = vu, fcu = 25.0, fy = 360.0, code = code, span = 6.0)

    @Test fun ecpLimits() {
        val l = BeamShearCore.limits(DesignCode.ECP, 25.0, 360.0)
        assertEquals(0.65320, l.concreteStress, 1e-4)
        assertEquals(2.85774, l.quMax, 1e-4)
        assertEquals(313.043, l.fyd, 1e-3)
    }

    @Test fun ecpHighShearSpacingFollowsTheShear() {
        val r = shear(DesignCode.ECP, 300.0)
        // vu 300 kN on 300 x 500: qu = 300e3 / (300 x 500) = 2.000 MPa; vs = qu - 0.12 sqrt(fcu/gc)
        // = 2.000 - 0.12 x sqrt(25/1.5) = 2.000 - 0.489898 = 1.51010 MPa (Eq 4-33, 4-34)
        assertEquals(1.51010, r.vs, 1e-4)
        assertEquals(10, r.stirrupDia)
        assertEquals(100.0, r.spacingSupport, 1e-9)
        assertTrue(r.stirrupsAdequate)
    }

    @Test fun ecpNoStirrupLimitIsPoint16() {
        val r = shear(DesignCode.ECP, 120.0)
        assertTrue("qu 0.8 > 0.6532 needs calculated stirrups", r.vs > 0.0)
    }

    @Test fun aciUsesPhiAndCap() {
        val l = BeamShearCore.limits(DesignCode.ACI, 25.0, 360.0)
        // vc = 0.17 sqrt(0.8 fcu) = 0.17 x sqrt(20) = 0.76026 MPa (22.5.5.1)
        assertEquals(0.76026, l.concreteStress, 1e-4)
        // phi Vc = 0.75 x 0.76026 = 0.57020 MPa
        assertEquals(0.57020, l.noStirrupLimit, 1e-4)
        // phi (0.17 + 0.66) sqrt(f'c) = 0.75 x 0.83 x sqrt(20) = 2.7839046320 MPa (22.5.1.2), which is
        // what BeamShearCore computes for this input (fc = 0.8 x 25 = 20, PHI_SHEAR_ACI = 0.75).
        // The value pinned here was 2.78396, the miscomputed figure from the doc block above, and it
        // passed only because 1e-4 is wider than the 5.54e-5 error.
        assertEquals(2.7839046320, l.quMax, 1e-9)
        val r = shear(DesignCode.ACI, 300.0)
        // vs = (qu - phi Vc) / phi = (2.000 - 0.57020) / 0.75 = 1.90640 MPa
        assertEquals(1.90640, r.vs, 1e-4)
        assertEquals(10, r.stirrupDia)
        assertEquals(75.0, r.spacingSupport, 1e-9)
    }

    @Test fun aciBetweenPhiVcAndVcStillGetsCalculatedStirrups() {
        val r = shear(DesignCode.SBC, 97.5)
        // qu = 97.5e3 / (300 x 500) = 0.650 MPa, above phi Vc 0.57020 and below Vc 0.76026:
        // vs = (0.650 - 0.57020) / 0.75 = 0.10640 MPa
        assertEquals(0.1064, r.vs, 1e-3)
    }

    @Test fun sectionTooSmallIsFlagged() {
        val r = shear(DesignCode.ECP, 450.0) // qu = 3.0 > 2.85774
        assertTrue(r.appliedStress > r.maxStress)
        assertTrue(r.warnings.any { it.contains("maximum") })
    }

    @Test fun noStirrupsBelowLimitUsesCap() {
        val r = shear(DesignCode.ECP, 50.0) // qu = 0.333 <= 0.6532
        assertEquals(0.0, r.vs, 0.0)
        assertEquals(200.0, r.spacingSupport, 1e-9)
        assertFalse(r.warnings.any { it.contains("below 75") })
    }

    // ECP Av,min = max(0.4/fy, 0.0010) x b for fy 360: 0.4/360 = 0.0011111 x 300 = 0.33333 mm2/mm (the old 0.4 b/(fy/1.15) gave 0.38333)
    @Test fun ecpAvMinUsesCharacteristicFy() {
        assertEquals(0.33333, shear(DesignCode.ECP, 50.0).avMin, 1e-4)
        // fy 240: max(0.4/240 = 0.0016667, 0.0015) x 300 = 0.5 mm2/mm
        val r = BeamDesignEnginePart2.designShear(b = 300.0, d = 500.0, vu = 50.0, fcu = 25.0, fy = 240.0, code = DesignCode.ECP, span = 6.0)
        assertEquals(0.5, r.avMin, 1e-4)
    }

    // ECP max spacing is 200 mm, not d/2: d = 600 gives 200 (min(d/2,200) also 200), d = 300 must still give 200 not 150
    @Test fun ecpMaxSpacingIs200() {
        val r = BeamDesignEnginePart2.designShear(b = 300.0, d = 300.0, vu = 30.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, span = 6.0)
        assertEquals(200.0, r.maxSpacing, 1e-9)
        assertEquals(200.0, r.spacingSupport, 1e-9)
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
