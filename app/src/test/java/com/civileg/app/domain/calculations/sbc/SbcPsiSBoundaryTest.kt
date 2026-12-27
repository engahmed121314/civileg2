// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SBC 304-CR-18 Table 25.4.2.4, size factor, printed as two rows: "Dia 22 and larger bars" 1.0 and "Dia 20 and
 * smaller bars and deformed wires" 0.8. The boundary is 20 mm. The app carried 19 mm, which is ACI's No. 6, so a
 * Dia 20 bar took 1.0 and its development length came out 25 per cent long.
 *
 * Hand check for both sides, fc 30, fy 420, cover 25, spacing 150, bottom bar, h 250:
 *   db 20: cb = min(25 + 10, 75) = 35, cb/db = 1.75, ld = 420/(1.1 sqrt 30) x psiS / 1.75 x 20
 *          420/(1.1 x 5.477226) = 69.710; x 20 / 1.75 = 796.69 mm before (psiS 1.0), 637.35 mm after (psiS 0.8)
 *   db 22: cb = min(25 + 11, 75) = 36, cb/db = 1.63636, ld = 69.710 / 1.63636 x 22 = 937.2 mm, psiS 1.0 either way
 */
class SbcPsiSBoundaryTest {

    private fun ld(db: Double) = SBCSlabCommon.developmentLength(
        fc = 30.0, fy = 420.0, db = db, cover = 25.0, spacing = 150.0, topBar = false, h = 250.0)

    @Test
    fun `a dia 20 bar takes the 0_8 size factor`() {
        assertEquals("Dia 20 must take psi_s 0.8 (Table 25.4.2.4, Dia 20 and smaller)", 637.3, ld(20.0), 0.2)
    }

    @Test
    fun `a dia 22 bar takes 1_0, so the boundary is asserted from both sides`() {
        assertEquals("Dia 22 must take psi_s 1.0 (Table 25.4.2.4, Dia 22 and larger)", 937.2, ld(22.0), 0.3)
    }

    @Test
    fun `a dia 16 bar is unchanged at 0_8`() {
        assertEquals("Dia 16 is below the boundary and must stay at 0.8", 432.6, ld(16.0), 0.3)
    }
}
