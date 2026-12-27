// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.utils.RebarCalculator.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rebar tool's development length against hand-worked values taken from the clauses.
 *
 * Each expected number is worked by hand from the code, not read back out of the code under test:
 *  - ECP 203 section 4-2-5-1, Eq 4-66: Ld = alpha beta eta (fy / gamma_s) / (4 fbu) db with
 *    fbu = 0.30 sqrt(fcu / gamma_c). For fy 360, fcu 25, db 16: fbu = 0.30 sqrt(16.6667) =
 *    1.224745 MPa, so Ld = 0.75 (360 / 1.15) / (4 x 1.224745) x 16 = 766.8 mm, and the minimum
 *    max(40 x 16, 300) = 640 mm does not govern.
 *  - ACI 318 and SBC 304, Table 25.4.2.2, other-cases row, bar of 19 mm and under:
 *    ld = fy / (1.4 lambda sqrt(fc')) db. For fy 360, fcu 25 so fc' = 0.8 x 25 = 20 MPa, db 16:
 *    360 / (1.4 sqrt(20)) x 16 = 920.0 mm.
 *  - the same bar on the spacing and cover row: 360 / (2.1 sqrt(20)) x 16 = 613.3 mm.
 */
class RebarToolDevelopmentLengthTest {

    private val tol = 0.5

    @Test
    fun ecpMatchesEq4_66() {
        val r = RebarCalculator.developmentLengthECP(16.0, 360.0, 25.0)
        assertEquals(766.8, r.basicLd, tol)
        assertEquals(766.8, r.modifiedLd, tol)
    }

    @Test
    fun ecpMinimumIsFortyDbOr300() {
        // fy 240, fcu 30, db 10: fbu = 0.30 sqrt(20) = 1.341641 MPa,
        // Ld = 0.75 (240 / 1.15) / (4 x 1.341641) x 10 = 291.7 mm; the minimum max(40 x 10, 300) = 400 mm governs.
        val r = RebarCalculator.developmentLengthECP(10.0, 240.0, 30.0)
        assertEquals(291.7, r.basicLd, tol)
        assertEquals(400.0, r.modifiedLd, tol)
    }

    @Test
    fun ecpTopBarTakesEtaOnePointThree() {
        val bottom = RebarCalculator.developmentLengthECP(16.0, 360.0, 25.0)
        val top = RebarCalculator.developmentLengthECP(16.0, 360.0, 25.0, isTopBar = true)
        assertEquals(766.8 * 1.3, top.modifiedLd, 1.0)
        assertEquals(bottom.modifiedLd * 1.3, top.modifiedLd, 1.0)
    }

    @Test
    fun aciAndSbcOtherCasesRow() {
        val aci = RebarCalculator.developmentLengthAciSbc(16.0, 360.0, 25.0, DesignCode.ACI_318)
        assertEquals(920.0, aci.modifiedLd, tol)
        val sbc = RebarCalculator.developmentLengthAciSbc(16.0, 360.0, 25.0, DesignCode.SBC_304)
        assertEquals(920.0, sbc.modifiedLd, tol)
    }

    @Test
    fun spacingAndCoverRowNeedsBothNumbers() {
        val met = RebarCalculator.developmentLengthAciSbc(
            16.0, 360.0, 25.0, DesignCode.ACI_318, clearCoverMm = 40.0, clearSpacingMm = 40.0
        )
        assertEquals(613.3, met.modifiedLd, tol)
        // Cover of db is there but the clear spacing is below 2 db, so the row is not reached.
        val notMet = RebarCalculator.developmentLengthAciSbc(
            16.0, 360.0, 25.0, DesignCode.ACI_318, clearCoverMm = 40.0, clearSpacingMm = 30.0
        )
        assertEquals(920.0, notMet.modifiedLd, tol)
        // Cover below db is not enough either, however wide the spacing.
        val lowCover = RebarCalculator.developmentLengthAciSbc(
            16.0, 360.0, 25.0, DesignCode.ACI_318, clearCoverMm = 15.0, clearSpacingMm = 60.0
        )
        assertEquals(920.0, lowCover.modifiedLd, tol)
    }

    @Test
    fun smallBarBoundaryFollowsEachCode() {
        // 20 mm is "20 mm and under" in SBC 304 and larger than "19 mm and under" in ACI 318.
        val aci = RebarCalculator.developmentLengthAciSbc(20.0, 360.0, 25.0, DesignCode.ACI_318)
        val sbc = RebarCalculator.developmentLengthAciSbc(20.0, 360.0, 25.0, DesignCode.SBC_304)
        assertEquals(1463.6, aci.modifiedLd, 1.0)  // 360 / (1.1 sqrt(20)) x 20
        assertEquals(1150.0, sbc.modifiedLd, 1.0)  // 360 / (1.4 sqrt(20)) x 20
    }

    @Test
    fun aciSbcMinimumIs300() {
        // fy 240, fcu 30 so fc' = 24, db 8: 240 / (1.4 sqrt(24)) x 8 = 279.9 mm, and the 300 mm minimum governs.
        val r = RebarCalculator.developmentLengthAciSbc(8.0, 240.0, 30.0, DesignCode.ACI_318)
        assertEquals(300.0, r.modifiedLd, tol)
    }

    @Test
    fun theUnitMixIsGone() {
        // The tool used to print 12 612 mm for this bar, 13.7 times the code's other-cases row.
        val r = RebarCalculator.developmentLengthAciSbc(16.0, 360.0, 25.0, DesignCode.ACI_318)
        assertTrue(
            "development length ${r.modifiedLd} mm is not a length for a 16 mm bar",
            r.modifiedLd < 2000.0
        )
        val ecp = RebarCalculator.developmentLengthECP(16.0, 360.0, 25.0)
        assertTrue(
            "ECP length ${ecp.modifiedLd} mm is below the 40 db minimum",
            ecp.modifiedLd >= 40.0 * 16.0
        )
    }

    @Test
    fun notesNameTheRowAndTheBasis() {
        val aci = RebarCalculator.developmentLengthAciSbc(16.0, 360.0, 25.0, DesignCode.ACI_318)
        assertTrue(aci.notes.any { it.contains("other-cases row") })
        assertTrue(aci.notes.any { it.contains("fc' = 0.8 fcu") })
        assertTrue(aci.notes.any { it.contains("Table 25.4.2.2") })
        val ecp = RebarCalculator.developmentLengthECP(16.0, 360.0, 25.0)
        assertTrue(ecp.notes.any { it.contains("Eq 4-66") })
        assertTrue(ecp.notes.any { it.contains("gamma_s = 1.15") })
    }
}
