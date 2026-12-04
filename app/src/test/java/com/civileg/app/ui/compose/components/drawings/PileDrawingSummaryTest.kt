package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-MAP-1 hand check (PILE-02 update): the pile sheet summary carries the cap take-off and every
 * computed check, and its verdict is SAFE or NOT SAFE from the engine isSafe alone.
 *
 * Default pile page inputs (ECP, 2x2, 4 piles, D 600 mm, L 15 m, P 2000 kN, clay cu 50 kPa, Es not entered):
 *   cap 3200 x 3200 x 700 mm -> concrete 3.2 * 3.2 * 0.7 = 7.168 m3, steel 312.511 kg
 *   PILE-C2 (pile-02 form): the app's own rule (no ECP cite) - at the default 3.0D spacing this page
 *   treats the cap as a stocky element, so the cap shear rows are omitted and the strut-and-tie note
 *   rides in the warnings. Listed checks: axial
 *   945.321/207.345 FAIL, lateral per pile 25/481.230 PASS, pile steel 4.111% > 4% FAIL (the demand is
 *   clamped at the 4% cap and the bar round-up overshoots it) - so 3 checks, 2 failed.
 *   The settlement row is NOT listed either: Es was not entered, the row is not computed, and its
 *   plain prompt rides in the warnings the sheet prints (PILE-02).
 */
class PileDrawingSummaryTest {
    private val result = ECPPileFoundation().designPile(PileInput(settlingLayerDepth = 13.5))

    @Test
    fun sheetCarriesTheCapQuantities() {
        val s = pileDrawingSummary(result)
        assertEquals(7.168, s.concreteVolume, 1e-3)
        assertEquals(312.511, s.steelWeight, 1e-2)
    }

    @Test
    fun sheetListsTheComputedChecksAndOmitsTheUncomputedSettlement() {
        val s = pileDrawingSummary(result)
        assertEquals(3, s.safetyChecks.size)
        // axial (945.321/207.345) and pile steel (4.111% > 4%) fail; lateral passes.
        assertEquals(2, s.failedCheckCount)
        assertEquals(0, s.notAssessedCheckCount)
        assertTrue(s.safetyChecks.none { it.name.contains("Settlement") })
        assertTrue(s.safetyChecks.none { it.name.startsWith("Cap") })
        // The settlement row appears once Es and the allowable settlement are entered.
        val withEs = pileDrawingSummary(
            ECPPileFoundation().designPile(PileInput(settlingLayerDepth = 13.5, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
        )
        assertTrue(withEs.safetyChecks.any { it.name == "Settlement" })
        // Above 3D the beam model applies and the cap shear rows come back (PILE-C2).
        val wide = pileDrawingSummary(
            ECPPileFoundation().designPile(PileInput(spacing = 3.5, settlingLayerDepth = 13.5, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
        )
        assertTrue(wide.safetyChecks.count { it.name.startsWith("Cap") } >= 2)
    }

    @Test
    fun sheetVerdictFollowsIsSafeAlone() {
        val s = pileDrawingSummary(result)
        // PILE-02: every listed check is code- or reference-cited, so the acceptance flag is always
        // complete and the sheet prints NOT SAFE here because the axial check failed.
        assertTrue(s.codeAcceptanceComplete)
        assertFalse(s.isSafe)
        assertTrue(s.listedChecksFailed)
        // Hand check of the governing (axial) ratio, bored pile, D 0.6 m, L 15 m, 2x2 at 3D, cu 50, FS 3:
        //   Qs = alpha 0.35 * 50 = 17.5 kPa * (pi*0.6) * 15 = 494.801 kN   (the design reference)
        //   Qb = 9 * 50 * 0.282743 = 127.234 kN                            (Nc 9, the design reference)
        //   Qall = (494.801 + 127.234) / 3 = 207.345 kN
        //   group: eta 1.0 (bored clay, GEC-12 7.2.2.2); block 9792 kN does not govern (Eq 7-36/7-37)
        //   allowable per pile = 829.380 / 4 = 207.345 kN
        //   negative skin friction = 17.5 * (pi*0.6) * (15 - 1.5) = 445.321 kN (clay adhesion, same alpha as the shaft)
        //   demand per pile = 2000/4 + 445.321 = 945.321 kN; ratio = 945.321 / 207.345 = 4.55919
        assertEquals(4.55919, s.utilizationRatio, 1e-4)
    }
}
