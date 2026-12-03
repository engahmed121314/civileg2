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
 *   qu,max = 0.75 x (0.17 + 0.66) x 4.47214 = 2.78396.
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
        assertEquals(0.76026, l.concreteStress, 1e-4)
        assertEquals(0.57020, l.noStirrupLimit, 1e-4)
        assertEquals(2.78396, l.quMax, 1e-4)
        val r = shear(DesignCode.ACI, 300.0)
        assertEquals(1.90640, r.vs, 1e-4)
        assertEquals(10, r.stirrupDia)
        assertEquals(75.0, r.spacingSupport, 1e-9)
    }

    @Test fun aciBetweenPhiVcAndVcStillGetsCalculatedStirrups() {
        val r = shear(DesignCode.SBC, 97.5)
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
}
