package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * ACI 318M-14 / SBC 304-CR-18 second-order magnification on the live column path (SBC 6.6.4.4.4b, 6.6.4.5.2,
 * 6.6.4.5.4, 6.2.6). Nonsway, k = 1.0, Cm = 1.0, beta_dns = 1.0.
 *
 * Hand case: 300 x 400, fcu 30 (f'c 24), 8 D16 (As 1608.5), SBC cover 50 + tie 10 -> d' 60, d - d' = 280, Lu 6000,
 * bending about the 400 side, Pu 1000 kN, Mx 50 kN.m.
 *   Ec = 4700 sqrt24 = 23 025 MPa; Ig = 300 x 400^3 / 12 = 1.6e9 mm4; 0.2 Ec Ig = 7.368e12
 *   Ise = 1608.5 x 280^2 / 4 = 3.153e7; Es Ise = 6.305e12
 *   EI = (7.368e12 + 6.305e12) / 2 = 6.837e12 N.mm2; Pc = pi^2 EI / Lu^2 = 1874 kN; 0.75 Pc = 1406 kN
 *   delta = 1 / (1 - 1000/1406) = 3.465 > 1.4 -> the 6.2.6 row fails.
 *   M2,min = 1000 x (15 + 0.03 x 400) = 27 kN.m < 50, so Mx = 50 x 3.465 = 173.2 kN.m.
 * The 300 side is the weak axis: about it Ig = 9e8, EI = 3.37e12, Pc = 925 kN, 0.75 Pc = 694 kN < Pu 1000, so that axis is unstable
 * (no delta). The strong-axis delta and the 6.2.6 row are still reported; the verdict fails twice (UNSTABLE and 6.2.6).
 * The previous formula (EI = 0.4 Ec Ig + Es Ise, no 0.75 Pc) gave delta 1.21 and a passing second-order result.
 */
class ColumnSecondOrderTest {
    private fun engine(): CalculatorEngine {
        val type = Class.forName("sun.misc.Unsafe")
        val field = type.getDeclaredField("theUnsafe").apply { isAccessible = true }
        return type.getMethod("allocateInstance", Class::class.java)
            .invoke(field.get(null), CalculatorEngine::class.java) as CalculatorEngine
    }

    private fun slenderCase(mx: Double) = engine().designColumn(
        300.0, 400.0, 1000.0, mx, 0.0, 30.0, 400.0, DesignCode.SBC,
        clearHeight = 6000.0, autoOptimize = false, manualNumBars = 8, preferredDiameter = 16,
        autoIncludeSelfWeight = false,
        // The bracing condition and the two end ratios are inputs the engine refuses to default, so the test that asks what
        // the magnifier does has to answer them. SBC is designed here on k = 1.0 with He = the clear length, so the values
        // move none of the numbers this test asserts; they only supply what the engine will not decide for the engineer.
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
    )

    @Test fun handCaseDeltaAndSixPointTwoPointSixRowFail() {
        val r = slenderCase(50.0)
        assertTrue(r.isSlender)
        assertEquals(173.2, r.mx, 0.6)
        val row = r.safetyChecks.first { it.name.contains("6.2.6") }
        assertEquals(3.465, row.value, 0.02)
        assertEquals(1.4, row.limit, 1e-9)
        assertFalse("delta > 1.4 fails", row.isSafe)
        assertFalse("not reported safe", r.isSafe)
        // No moment entered about the weak axis: M2,min = 1000 x (15 + 0.03 x 300) = 24 kN.m is applied there (each axis), and that
        // axis is unstable (no delta), so it stays 24.
        assertEquals("M2,min about the weak axis", 24.0, r.my, 1e-6)
        assertTrue("weak axis is unstable", r.warnings.any { it.startsWith("UNSTABLE") })
        assertTrue(r.warnings.any { it.startsWith("FAIL: second-order delta") && it.contains("6.2.6") })
        assertTrue(r.warnings.any { it.contains("braced (nonsway) frame") && it.contains("bracing condition entered") && it.contains("k = 1.0") })
    }

    @Test fun minimumMomentAppliesWhenNoMomentIsEntered() {
        // Same column, no entered moment. M2,min is applied about both axes: across the 300 side 1000 x (15 + 0.03 x 300) = 24 kN.m,
        // across the 400 side 1000 x (15 + 0.03 x 400) = 27 kN.m, and the 400 axis is magnified: delta 3.465 gives 27 x 3.465 = 93.6 kN.m
        // (it was 0 and 24 before: only the axis across the smaller side was given a minimum moment).
        // About that axis: Ig = 400 x 300^3 / 12 = 9e8, 0.2 Ec Ig = 4.14e12, Ise = 1608.5 x 180^2 / 4 = 1.30e7,
        // Es Ise = 2.60e12, EI = 3.37e12, Pc = 924 kN, 0.75 Pc = 693 kN < Pu 1000 -> unstable, no passing result.
        val r = engine().designColumn(
            300.0, 400.0, 1000.0, 0.0, 0.0, 30.0, 400.0, DesignCode.SBC,
            clearHeight = 6000.0, autoOptimize = false, manualNumBars = 8, preferredDiameter = 16,
            autoIncludeSelfWeight = false,
            bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
        )
        assertEquals(24.0, r.my, 1e-6)
        assertEquals(93.6, r.mx, 0.3)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.startsWith("UNSTABLE") })
    }
}
