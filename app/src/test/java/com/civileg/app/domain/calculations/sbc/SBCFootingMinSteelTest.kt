// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.FootingDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Finding 6: footing minimum reinforcement per SBC 304 13.3.3.1 referring to
 * Chapters 7 and 8; Table 7.6.1.1 / Table 8.6.1.1:
 * fy < 420 -> 0.0020*Ag; fy >= 420 -> greater of (0.0018*420/fy)*Ag and 0.0014*Ag; Ag = gross b*h.
 * The pre-fix formula max(0.0018, 1.33*sqrt(f'c)/fy) is not in the code (at fcu=25 it gives
 * 1.487%, over 7x the required minimum).
 *
 * Also: a spacing clamp at 100 mm must not silently deliver less steel than required.
 *
 * Hand calculations (f'c = 25 MPa, the strength entered and used as entered, d=415 mm, h_gross = 415+75+10 = 500 mm):
 *   fy=400: rho_min = 0.0020 -> As,min = 0.0020*1000*500 = 1000 mm2/m
 *   fy=500: rho_min = max(0.0018*420/500, 0.0014) = 0.001512 -> As,min = 756 mm2/m
 *   Mu = 620 kN.m/m: Rn = 620e6/(0.9*1000*415^2) = 4.0 MPa
 *     rho = (0.85*25/400)*(1-sqrt(1-2*4.0/21.25)) = 0.011176 -> As = 4638 mm2/m
 *     -> 25 mm bars @ 100 mm provide 4909 mm2/m (before the strength basis was stated the same entry
 *        was read as f'c = 20 and gave 4804 mm2/m, so the required steel falls 3.5%)
 *   Mu = 900 kN.m/m: Rn = 5.806 MPa, rho = (0.85*25/400)*(1-sqrt(1-2*5.806/21.25)) = 0.017352
 *     -> As = 7201 mm2/m > 25mm@100 can deliver -> must report unsafe.
 */
class SBCFootingMinSteelTest {
    private val footing = SBCFooting()

    @Test
    fun minSteelFollowsTable7611ForFyBelow420() {
        val r = footing.calculateFootingReinforcement(25.0, 400.0, 2000.0, 2000.0, 415.0, 0.0, FootingDirection.LONG)
        assertEquals(1000.0, r.astRequired, 1.0)
        assertTrue(r.astProvided >= r.astRequired)
    }

    @Test
    fun minSteelFollowsTable7611ForFyAtOrAbove420() {
        val r = footing.calculateFootingReinforcement(25.0, 500.0, 2000.0, 2000.0, 415.0, 0.0, FootingDirection.LONG)
        assertEquals(756.0, r.astRequired, 1.0)
    }

    @Test
    fun highDemandStepsUpBarDiameterInsteadOfClampingSpacing() {
        val r = footing.calculateFootingReinforcement(25.0, 400.0, 2000.0, 2000.0, 415.0, 620.0, FootingDirection.LONG)
        assertEquals(4638.0, r.astRequired, 5.0)
        assertEquals(25.0, r.barDiameter, 0.01)
        assertTrue("provided ${r.astProvided} must cover required ${r.astRequired}", r.astProvided >= r.astRequired)
        assertTrue(r.isSafe)
    }

    @Test
    fun undeliverableDemandIsReportedUnsafe() {
        val r = footing.calculateFootingReinforcement(25.0, 400.0, 2000.0, 2000.0, 415.0, 900.0, FootingDirection.LONG)
        assertFalse("25mm @ 100mm delivers 4909 < required ${r.astRequired}; must not be safe", r.isSafe)
        assertTrue(r.warnings.any { it.contains("spacing floor") })
    }
}
