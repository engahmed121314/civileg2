// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The column site of the psi_s boundary, driven through a real confinement design rather than read off the slab
 * function. SBC 304-CR-18 Table 25.4.2.4 prints "Dia 22 and larger bars" 1.0 and "Dia 20 and smaller bars and
 * deformed wires" 0.8, so the boundary is 20 mm. This site carried 19 mm - ACI's No. 6 - and nothing in the slab
 * test would have noticed it drifting back.
 *
 * Hand check, Rectangular 300x600, 8 bars, fy 420, fcu 40 so fc' = 0.8 x 40 = 32, lambda 1.0, psi_t 1.0, psi_e 1.0:
 *   ld(basic) = fy x psiS / (1.1 sqrt 32) x db = 420 / (1.1 x 5.656854) x psiS x db = 67.4976 x psiS x db
 *   ld = max(ld(basic), max(300, 12 db)); seismic 18.7.4.3: max(1.25 ld, 16 db)
 *   Dia 20, psiS 0.8: 67.4976 x 0.8 x 20 = 1079.96 -> x 1.25 = 1349.93 mm   (was 1687.41 at psiS 1.0)
 *   Dia 22, psiS 1.0: 67.4976 x 22 = 1484.95 -> x 1.25 = 1856.16 mm, unchanged by the boundary
 */
class SbcColumnPsiSBoundaryTest {

    private fun ld(db: Double): Double = SBCAdvancedColumn().designSeismicConfinement(
        columnType = ColumnType.Rectangular(300.0, 600.0),
        mainBarDiameter = db,
        numberOfBars = 8,
        isSpiral = false,
        fy = 420.0,
        fcu = 40.0,
        clearHeightMm = 3000.0
    ).developmentLength

    @Test
    fun `a dia 20 column bar takes the 0_8 size factor`() {
        assertEquals("Dia 20 must take psi_s 0.8 (Table 25.4.2.4, Dia 20 and smaller); psi_s 1.0 gives 1687.4 mm",
            1349.9, ld(20.0), 0.5)
    }

    @Test
    fun `a dia 22 column bar takes 1_0, so the column boundary is asserted from both sides`() {
        assertEquals("Dia 22 must take psi_s 1.0 (Table 25.4.2.4, Dia 22 and larger)",
            1856.2, ld(22.0), 0.5)
    }
}
