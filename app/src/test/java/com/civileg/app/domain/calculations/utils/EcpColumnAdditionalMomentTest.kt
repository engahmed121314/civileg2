package com.civileg.app.domain.calculations.utils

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
        autoIncludeSelfWeight = false
    )

    @Test fun handCaseAddsMaddToM2() {
        val r = run(800.0, 50.0, 0.0, 7000.0)
        assertTrue(r.isSlender)
        assertEquals(99.0, r.mx, 0.05)
        // The weak axis is slender too (lambda_b = 23.33 > 15), so it is designed even though no moment was entered about
        // it: M2 = Pu e_min = 16 kN.m, delta = 23.33^2 x 300 / 2000 = 81.67 mm, Madd = 65.33, My = 81.33 kN.m. Before this
        // it stayed 0 and the steel came from the strong axis alone.
        assertEquals(81.33, r.my, 0.05)
        assertTrue(r.warnings.any { it.contains("additional moment") && it.contains("M1 = M2") })
        assertNull(r.safetyChecks.firstOrNull { it.name.contains("6.2.6") })
    }

    @Test fun noMomentEnteredDesignsBothSlenderAxes() {
        // No entered moment, so M2 about each axis is Pu e_min = 800 x 0.020 = 16 kN.m (Eq 4-11), and every axis whose
        // lambda exceeds the Table 6-7 limit of 15 takes its own additional moment:
        //   across the 400 side: lambda_t = 7000/400 = 17.5, delta = 17.5^2 x 400 / 2000 = 61.25 mm, Madd = 49.0 -> Mx = 65.0
        //   across the 300 side: lambda_b = 7000/300 = 23.33, delta = 81.67 mm, Madd = 65.33 -> My = 81.33
        // The rule used to reach only the axis across the smaller dimension, so Mx stayed 0. Clause 6-4-4-a asks for the
        // ratio in both directions, and the additional moment follows the ratio.
        val r = run(800.0, 0.0, 0.0, 7000.0)
        assertEquals(65.0, r.mx, 0.05)
        assertEquals(81.33, r.my, 0.05)
    }

    @Test fun aboveTable68LimitFailsAsRow() {
        // Lu 9500: lambda_b = 9500 / 300 = 31.67 > 30.
        val r = run(800.0, 50.0, 0.0, 9500.0)
        val row = r.safetyChecks.first { it.name.contains("Table 6-8") }
        assertEquals(31.67, row.value, 0.01)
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
