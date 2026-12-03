package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-MAP-1 hand check: the pile sheet summary dropped the cap take-off and every check.
 *
 * Default pile page inputs (ECP, 2x2, 4 piles, D 600 mm, L 15 m, P 2000 kN, clay cu 50 kPa):
 *   cap 3200 x 3200 x 700 mm -> concrete 3.2 * 3.2 * 0.7 = 7.168 m3, steel 312.511 kg
 *   PILE-C2: at 3.0D spacing the cap works as a deep beam, strut-and-tie is not implemented, and the
 *   cap checks (punching, pile punching, one-way shear, pile steel rows gated with them) are NOT
 *   ASSESSED and drop out of the sheet; the listed checks are axial FAIL, settlement 102.236/25 FAIL,
 *   lateral 100/2892.857 PASS - so 3 checks, 2 failed, 0 not assessed (the plain note rides in the
 *   warnings the sheet prints).
 */
class PileDrawingSummaryTest {
    private val result = ECPPileFoundation().designPile(PileInput())

    @Test
    fun sheetCarriesTheCapQuantities() {
        val s = pileDrawingSummary(result)
        assertEquals(7.168, s.concreteVolume, 1e-3)
        assertEquals(312.511, s.steelWeight, 1e-2)
    }

    @Test
    fun sheetListsTheComputedChecksInsteadOfNotAvailable() {
        // PILE-C2: 3.0D spacing gates the cap checks to NOT ASSESSED, so only the axial, settlement
        // and lateral rows are listed.
        val s = pileDrawingSummary(result)
        assertEquals(3, s.safetyChecks.size)
        assertEquals(2, s.failedCheckCount)
        assertEquals(0, s.notAssessedCheckCount)
    }

    @Test
    fun sheetNeverReadsSafeForAPreliminaryPileDesign() {
        val s = pileDrawingSummary(result)
        assertFalse(s.codeAcceptanceComplete)
        assertTrue(s.listedChecksFailed)
        // Hand check of the governing (axial) ratio, bored pile, D 0.6 m, L 15 m, 2x2 at 3D, cu 50, embedment 1.5 m, FS 3:
        //   Qs = alpha 0.35 * 50 = 17.5 kPa * (pi*0.6) * 15 = 494.801 kN   (the design reference)
        //   Qb = 9 * 50 * 0.282743 * min(1.5/(5*0.6), 1) = 63.617 kN        (Nc 9; embedment factor is an app value)
        //   Qall = (494.801 + 63.617) / 3 = 186.139 kN
        //   group efficiency (Converse-Labarre, theta = atan(1/3) = 18.4349 deg):
        //     1 - (18.4349/90) * [0.6*(1+1) + 0.6*sqrt2*1*1] / (4 * 1.8) = 0.941721
        //   allowable per pile = 186.139 * 0.941721 = 175.291 kN
        //   negative skin friction = 17.5 * (pi*0.6) * (15 - 1.5) = 445.321 kN (clay adhesion, same alpha as the shaft)
        //   demand per pile = 2000/4 + 445.321 = 945.321 kN; ratio = 945.321 / 175.291 = 5.39285
        //   concrete working stress 945.321 / (pi*600^2/4 * 4.0 N/mm2 = 1130.97 kN) = 0.836, not governing.
        // Was 4.69766 with alpha 0.5 (before PILE-ALPHA-1).
        assertEquals(5.392852, s.utilizationRatio, 1e-4)
    }
}
