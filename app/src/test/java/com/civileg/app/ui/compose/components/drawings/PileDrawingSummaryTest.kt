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
 *   checks: axial 1136.172/241.856 FAIL, settlement 102.236/25 FAIL, cap punching 1.2816/1.4132 PASS,
 *           cap one-way shear 0.5362/0.7155 PASS, lateral 100/2892.857 PASS, pile steel 0.569%/4% PASS
 *   so 6 checks, 2 failed, 0 not assessed (the sheet printed "CHECKS: N/A")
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
    fun sheetListsTheSixChecksInsteadOfNotAvailable() {
        val s = pileDrawingSummary(result)
        assertEquals(6, s.safetyChecks.size)
        assertEquals(2, s.failedCheckCount)
        assertEquals(0, s.notAssessedCheckCount)
    }

    @Test
    fun sheetNeverReadsSafeForAPreliminaryPileDesign() {
        val s = pileDrawingSummary(result)
        assertFalse(s.codeAcceptanceComplete)
        assertTrue(s.listedChecksFailed)
        assertEquals(4.69766, s.utilizationRatio, 1e-4)
    }
}
