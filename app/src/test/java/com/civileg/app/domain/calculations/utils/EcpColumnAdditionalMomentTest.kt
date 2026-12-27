// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * ECP 203-2025 6-4-5 additional-moment method on the live column path, about BOTH axes. The case is BRACED with
 * alpha1 = alpha2 = 10 (pinned at both ends), which is the clamp of Eq 6-35, so He = Ho = the clear height and every
 * hand number below is unchanged by entering it.
 *
 * Hand case: 300 x 400, fcu 30, Lu 7000, Pu 800 kN (self-weight off), Mx 50 kN.m (bending about the 400 side, t = 400).
 *   lambda_t = 7000 / 400 = 17.5 > 15 (Table 6-7) ; lambda_b = 7000 / 300 = 23.3 <= 30 (Table 6-8)
 *   delta_t = lambda^2 t / 2000 = 17.5^2 x 400 / 2000 = 61.25 mm            (Eq 6-37a)
 *   Madd_t = Pu delta_t = 800 x 0.06125 = 49.0 kN.m                        (Eq 6-36)
 *   delta_b = 23.333^2 x 300 / 2000 = 81.67 mm ; Madd_b = 65.33 kN.m
 *   e_min = max(0.05 x 400, 20) = 20 mm about the depth and max(0.05 x 300, 20) = 20 mm about the width, so the
 *   6-4-3 floor is Pu e_min = 16 kN.m on each axis (Eq 4-11). 16 < 50, so M2x = 50.
 *   design Mx = M2x + Madd_t = 99.0 kN.m, design My = Pu e_min + Madd_b = 81.33 kN.m
 *     (M1 = M2, the conservative branch of Eq 6-38, on both axes; 6-4-5-2 item (b) designs a column bent about one
 *      axis as biaxially loaded with the other axis's INITIAL moment zero, which is the floor and not a zero).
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
        bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
    )

    @Test fun handCaseAddsMaddToM2OnTheBentAxisAndTheFloorOnTheOther() {
        val r = run(800.0, 50.0, 0.0, 7000.0)
        assertTrue(r.isSlender)
        assertEquals(99.0, r.mx, 0.05)
        // The axis with no entered moment carries Pu e_min and, because that direction is slender as well, its own
        // Madd: 16.0 + 65.33. It is not zero, and it is not the other axis's minimum either.
        assertEquals(81.33, r.my, 0.05)
        assertTrue(r.warnings.any { it.contains("additional moment") && it.contains("M1 = M2") })
        assertNull(r.safetyChecks.firstOrNull { it.name.contains("6.2.6") })
    }

    @Test fun noMomentEnteredTakesMinimumEccentricityAndMaddOnBothAxes() {
        // No entered moment at all: each axis is designed for its own Pu e_min plus its own Madd.
        // About the depth: 16.0 + 49.0 = 65.0. About the width: 16.0 + 65.33 = 81.33.
        val r = run(800.0, 0.0, 0.0, 7000.0)
        assertEquals(65.0, r.mx, 0.05)
        assertEquals(81.33, r.my, 0.05)
    }

    @Test fun aColumnOnItsMinimumAboutBothAxesKeepsTheAxialRoute() {
        // Lu 4800: lambda_t = 12.0, so no Madd about the depth and Mx is the floor, 16.0; lambda_b = 16.0, so
        // My = 16.0 + 30.72 = 46.72. The applied eccentricity is 20.0 mm about the depth against its own 20.0 mm
        // minimum, and 20.0 mm about the width against its own 20.0 mm minimum, so 4-2-1-3 (ج) applies and the axial
        // row is assessed. A resultant eccentricity compared with the depth's minimum alone is what used to decide this.
        val r = run(800.0, 5.0, 0.0, 4800.0)
        assertEquals(16.0, r.mx, 0.05)
        assertEquals(46.72, r.my, 0.05)
        assertTrue(r.axialAssessed)
        assertNotNull("the axial row must be present when both axes are on their own minimum",
            r.safetyChecks.firstOrNull { it.name == "Axial Capacity" })
    }

    @Test fun aColumnBentBeyondItsMinimumLosesTheAxialRouteAndSaysWhy() {
        // Mx 50 on Pu 800 is e = 62.5 mm about the depth against its 20.0 mm minimum, so Eq 4-12-a does not apply and
        // the row is not fabricated. The note names both pairs, so the reason is readable and is the depth's own.
        val r = run(800.0, 50.0, 0.0, 7000.0)
        assertFalse(r.axialAssessed)
        assertNull(r.safetyChecks.firstOrNull { it.name == "Axial Capacity" })
        val note = r.codeNotes.firstOrNull { it.contains("about the depth") && it.contains("about the width") }
        assertNotNull("both eccentricity pairs must be printed: ${r.codeNotes}", note)
        assertTrue(note!!.contains("62.5"))
        assertTrue(note.contains("20.0"))
    }

    @Test fun aSlenderColumnWithNoEnteredMomentKeepsTheAxialRowAndTheMomentCheckDecidesIt() {
        // The direction this change loosens, pinned so it cannot drift back unnoticed: with no moment entered the
        // applied eccentricity is the minimum on both axes, so 4-2-1-3 (ج) applies and the axial route is taken. The
        // old resultant test, against the depth's minimum alone, removed the row here and failed the column for an
        // arithmetic reason. The row is present, and the section is not left unchecked: the biaxial moment verdict of
        // the 6-4-6 load contour is the check that governs it.
        val r = run(800.0, 0.0, 0.0, 7000.0)
        assertTrue(r.isSlender)
        assertTrue("the axial route applies at the minimum on both axes", r.axialAssessed)
        assertNotNull("the axial row must be present", r.safetyChecks.firstOrNull { it.name == "Axial Capacity" })
        val moment = r.safetyChecks.first { it.name == "Biaxial Moment" }
        assertFalse("the section verdict is the moment check's, and it ran: ${moment.reason}", moment.notAssessed)
        assertTrue("the 6-4-6 load contour is the method that decides it: ${r.codeNotes}",
            r.codeNotes.any { it.contains("load contour") })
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
        // 0.04 fcu Ac = 0.04 x 30 x 120000 = 144 kN; Pu 100 kN is below it, so Tables 6-7 / 6-8 do not apply: no Madd,
        // no second-order branch at all, and neither moment moves.
        val r = run(100.0, 20.0, 0.0, 7000.0)
        assertFalse(r.isSlender)
        assertEquals(20.0, r.mx, 1e-6)
        assertEquals(0.0, r.my, 1e-6)
    }
}
