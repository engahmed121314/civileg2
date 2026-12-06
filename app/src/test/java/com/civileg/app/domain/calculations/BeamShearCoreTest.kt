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
}
