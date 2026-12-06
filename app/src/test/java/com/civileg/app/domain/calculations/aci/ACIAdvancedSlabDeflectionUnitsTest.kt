package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The deflection row on the ACI advanced page. The span fields are in metres; the check divided the span by 1000
 * before using it, so a 6 m span became 0.006 m, the demand fell to about 1e-11 mm and the allowable to 0.025 mm.
 * The row passed whatever was entered. These tests feed a span that must fail and show it failing.
 *
 * Hand check for the 6 m case, worked from the code: fc' = 0.8 x 30 = 24 MPa, Ec = 4700 sqrt(24) = 23025 MPa,
 * d = 200 - 26 = 174 mm, n = 200000/23025 = 8.686, rho 0.005 so kd = (2 n rho + sqrt(4 n^2 rho^2 + 4 n rho))/2 =
 * 0.2563 and Icr = max(1000 (kd d)^3/3 + n rho 1000 d (d - kd d)^2, 0.5 x 1000 x 200^3/12) = max(5.16e7, 3.33e8)
 * = 3.33e8 mm4. With w = 5 kN/m2, L = 6000 mm: delta_i = 5 x 5 x 6000^4 / (384 x 23025 x 3.33e8) = 11.0 mm, and
 * the long-term value is 3 x delta_i = 33.0 mm against L/240 = 25 mm, so it FAILS.
 */
class ACIAdvancedSlabDeflectionUnitsTest {
    private val engine = ACIAdvancedSlab()

    private fun design(span: Double, thickness: Double = 200.0) = engine.designSlab(
        SlabType.OneWay(thickness, span, 1.0), 30.0, 420.0, 5.0, 3.0, null, LoadCombination.DEAD_LIVE
    ).deflectionCheck

    @Test
    fun aSixMetreSlabFailsTheDeflectionRow() {
        val d = design(span = 6.0)
        assertEquals(10.993, d.immediateDeflection, 0.05)
        assertEquals(32.980, d.calculatedDeflection, 0.1)
        assertEquals(25.0, d.allowableDeflection, 1e-6)      // L/240 of 6000 mm, not 0.025
        assertEquals(1.3192, d.ratio, 1e-3)
        assertFalse("a 200 mm slab over 6 m must not pass on these assumptions", d.isSafe)
    }

    @Test
    fun aThreeMetreSlabStillPassesSoTheRowIsNotStuckAtFail() {
        val d = design(span = 3.0)
        assertEquals(2.0613, d.calculatedDeflection, 0.01)   // 32.980 x (3/6)^4
        assertEquals(12.5, d.allowableDeflection, 1e-6)
        assertTrue(d.isSafe)
    }

    @Test
    fun theDemandAndTheLimitBothScaleWithTheSpan() {
        val six = design(span = 6.0)
        val twelve = design(span = 12.0)
        assertEquals(16.0 * six.calculatedDeflection, twelve.calculatedDeflection, 1.0)  // fourth power
        assertEquals(2.0 * six.allowableDeflection, twelve.allowableDeflection, 1e-6)    // linear
    }
}
