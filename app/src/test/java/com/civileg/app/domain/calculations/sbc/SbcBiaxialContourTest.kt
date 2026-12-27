// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC advanced page's biaxial capacity is the section's own contour, and the worked case says by how much the old
 * one was wrong.
 *
 * The old check formed Mnx = phi fy As (d - d') - every bar in tension, a pure-flexure number that does not depend on Pu
 * - and combined the two directions with (Mux/Mnx)^alpha + (Muy/Mny)^alpha, alpha = 1 + (1 - Pu/phiPo). At 0.79 phiPo
 * that printed 131.74 kN.m for a section whose own capacity at that axial load is 80.2.
 *
 * The worked case, all of it hand arithmetic on 400 x 400, fcu 30 (f'c = 24), fy 420, 8 Dia 16 = 1608.5 mm2, cover 40,
 * beta1 0.85:
 *   Po    = 0.85 x 24 x (160000 - 1608.5) + 420 x 1608.5 = 3 231 187 + 675 567 = 3 906 754 N = 3906.8 kN
 *   phiPo = 0.65 x 3906.8 = 2539.4 kN, and Pu = 2000 kN is 0.79 of it
 *   the section at phiPn = 2000 kN: neutral axis 387.15 mm from the compression face, a = 0.85 x 387.15 = 329.08 mm,
 *   Cc = 0.85 x 24 x 400 x 329.08 = 2685.3 kN at y = +35.5 mm; the three bar layers carry 241.0, 108.4 and 42.2 kN at
 *   y = +142, 0 and -142; Pn = 3076.9 kN so phiPn = 2000.0 kN;
 *   Mn = 2685.3 x 35.5 + 241.0 x 142 - 42.2 x 142 = 123 452 kN.mm = 123.5 kN.m, and phiMn = 0.65 x 123.5 = 80.2 kN.m
 *   the old capacity: Mnx = 0.65 x 420 x 1608.5 x 300 / 1e6 = 131.74 kN.m, which is 131.74 / 80.2 = 1.64 times the
 *   section.
 *
 * The contour samples the direction at 1 degree with each bracketing interval bisected (ACIColumn's own convergence
 * note), so its number is allowed to differ from the hand 80.2 by 2 per cent here - and the assertion below is that
 * same 2 per cent, not a wider band the comment would then overstate: +/- 0.033 on a utilization of 1.64 is 2 per cent
 * of it, which is about +/- 1.8 per cent on the 80.2 kN.m capacity. A band wide enough to accept 131.74 as the capacity
 * would read as a utilization of 1.00 and would make this test worth nothing.
 */
class SbcBiaxialContourTest {

    private val page = SBCAdvancedColumn()

    private fun check(momentX: Double, momentY: Double, pu: Double) = page.checkBiaxialLoading(
        type = ColumnType.Rectangular(400.0, 400.0),
        Pu = pu, Mx = momentX, My = momentY, PnCapacity = 2539.4,
        fcu = 30.0, fy = 420.0, As = 1608.5,
        numberOfBars = 8, barDiameterMm = 16.0
    )

    @Test
    fun `at 0_79 phiPo the uniaxial capacity is the section's 80_2 kN_m and the old 131_7 is refused`() {
        val r = check(momentX = 131.74, momentY = 0.0, pu = 2000.0)
        assertTrue("the check ran: ${r.note}", r.assessed)
        assertFalse("131.7 kN.m on a section that has 80.2 is not a pass", r.isSafe)
        assertEquals("utilization = 131.74 / 80.2 = 1.64, within the 2 per cent the contour is allowed", 1.64, r.interactionFactor, 0.033)
        assertTrue("the basis is SBC's: ${r.formula}", r.formula.contains("SBC 304"))
        assertFalse("and it does not cite ACI: ${r.formula}", r.formula.contains("ACI"))
    }

    @Test
    fun `the same moment at 0_32 phiPo still passes, so the change is the high-axial region`() {
        // At Pu = 800 kN the section's capacity is about 146 kN.m, so 131.74 is inside it - the correction is not a
        // blanket tightening, it is the Pu dependence the old number did not have.
        val r = check(momentX = 131.74, momentY = 0.0, pu = 800.0)
        assertTrue("the check ran: ${r.note}", r.assessed)
        assertTrue("131.74 kN.m at 800 kN is within the section's capacity", r.isSafe)
        assertTrue("and the utilization says how far inside: ${r.interactionFactor}", r.interactionFactor < 1.0)
    }

    @Test
    fun `without a bar layout the check does not run and says why`() {
        val r = page.checkBiaxialLoading(
            type = ColumnType.Rectangular(400.0, 400.0),
            Pu = 2000.0, Mx = 131.74, My = 0.0, PnCapacity = 2539.4,
            fcu = 30.0, fy = 420.0, As = 1608.5
        )
        assertFalse("nothing was assessed", r.assessed)
        assertFalse("and nothing passed", r.isSafe)
        assertEquals("no utilization behind a refusal", 0.0, r.interactionFactor, 0.0)
        assertTrue("the reason names the missing layout: ${r.note}", r.note.orEmpty().contains("bar layout"))
        assertTrue("and the clause", r.note.orEmpty().contains("SBC 304"))
    }
}
