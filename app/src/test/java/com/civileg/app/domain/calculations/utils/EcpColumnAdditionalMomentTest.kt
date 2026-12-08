package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * ECP 203-2025 6-4-5 additional-moment method on the live column path (braced assumed, He = clear height).
 *
 * Hand case: 300 x 400, fcu 30, Lu 7000, Pu 800 kN (self-weight off), Mx 50 kN.m (bending about the 400 side, t = 400).
 *   lambda_t = 7000 / 400 = 17.5 > 15 (Table 6-7) ; lambda_b = 7000 / 300 = 23.3 <= 30 (Table 6-8)
 *   delta = lambda^2 t / 2000 = 17.5^2 x 400 / 2000 = 61.25 mm            (Eq 6-37a)
 *   Madd = Pu delta = 800 x 0.06125 = 49.0 kN.m                            (Eq 6-36)
 *   e_min = max(0.05 x 400, 20) = 20 mm -> Pu e_min = 16 kN.m < 50, so M2 = 50 (Eq 4-11)
 *   design Mx = M2 + Madd = 99.0 kN.m (M1 = M2, conservative branch of Eq 6-38)
 * The previous Pcr magnifier (8 D16, Ec = 4400 sqrt30, EI = 2.265e13, Pcr = 4563 kN) gave delta 1.21 and Mx 60.6.
 */
class EcpColumnAdditionalMomentTest {
    private fun engine(): CalculatorEngine {
        val type = Class.forName("sun.misc.Unsafe")
        val field = type.getDeclaredField("theUnsafe").apply { isAccessible = true }
        return type.getMethod("allocateInstance", Class::class.java)
            .invoke(field.get(null), CalculatorEngine::class.java) as CalculatorEngine
    }

    private fun run(pu: Double, mx: Double, my: Double, lu: Double) = engine().designColumn(
        300.0, 400.0, pu, mx, my, 30.0, 400.0, DesignCode.ECP,
        clearHeight = lu, autoOptimize = false, manualNumBars = 8, preferredDiameter = 16,
        autoIncludeSelfWeight = false,
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 10.0
    )

    @Test fun handCaseAddsMaddToM2() {
        // Braced, fixed/pinned: alpha1 = 1, alpha2 = 10, so Eq 6-33 gives He = 0.90 x 7000 = 6300 mm. About X the side in
        // the plane of bending is the depth 400: lambda = 6300/400 = 15.75, delta = 15.75^2 x 400/2000 = 49.61 mm,
        // Madd = 800 x 49.61/1000 = 39.69 kN.m, and M1 = M2 = 50 gives 89.69 kN.m (Eq 6-38, M1 + Madd governs).
        val r = run(800.0, 50.0, 0.0, 7000.0)
        assertTrue(r.isSlender)
        assertEquals(89.69, r.mx, 0.05)
        assertTrue(r.warnings.any { it.contains("additional moment") && it.contains("M1 = M2") })
        assertNull(r.safetyChecks.firstOrNull { it.name.contains("6.2.6") })
    }

    @Test fun noMomentEnteredUsesMinimumEccentricityPlusMaddOnWeakAxis() {
        // He = 6300 mm as above. Across the 300 side (the axis with no entered moment): lambda = 6300/300 = 21.0,
        // delta = 21.0^2 x 300 / 2000 = 66.15 mm, Madd = 52.92 kN.m. M2 = Pu e_min = 800 x 0.020 = 16 kN.m, so
        // My = 16 + 52.92 = 68.92 kN.m and Mx stays 0 (no moment is entered about X, so the minimum eccentricity is not
        // applied there).
        val r = run(800.0, 0.0, 0.0, 7000.0)
        assertEquals(68.92, r.my, 0.05)
        assertEquals(0.0, r.mx, 1e-9)
    }

    @Test fun aboveTable68LimitFailsAsRow() {
        // Braced, fixed/pinned: alpha1 = 1.0 and alpha2 = 10.0. Eq 6-33a gives Ho (0.7 + 0.05 x 11) = 1.25 Ho and
        // 6-33b gives Ho (0.85 + 0.05 x 1) = 0.90 Ho; the smaller governs and it is under the Ho cap Eq 6-33 prints
        // (clause 6-4-5-1), so He = 0.90 x 12000 = 10800 mm and lambda_b = 10800 / 300 = 36.0, above the braced ceiling
        // of 30. Lu is 12000 rather than 9500 because at 9500 the same pair gives He 8550 and lambda 28.5, inside the
        // ceiling: the input has to exercise the case this test is named for, so the input moves, not the test's meaning.
        val r = run(800.0, 50.0, 0.0, 12000.0)
        val row = r.safetyChecks.first { it.name.contains("Table 6-8") }
        assertEquals(36.0, row.value, 0.01)
        assertEquals(30.0, row.limit, 1e-9)
        assertFalse(row.isSafe)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.startsWith("FAIL: slenderness") })
    }

    @Test fun lowAxialLoadIsNotSlenderFor6_4_1c() {
        // 0.04 fcu Ac = 0.04 x 30 x 120000 = 144 kN; Pu 100 kN is below it, so Tables 6-7 / 6-8 do not apply: no Madd, Mx stays 20.
        val r = run(100.0, 20.0, 0.0, 7000.0)
        assertFalse(r.isSlender)
        assertEquals(20.0, r.mx, 1e-6)
    }
}
