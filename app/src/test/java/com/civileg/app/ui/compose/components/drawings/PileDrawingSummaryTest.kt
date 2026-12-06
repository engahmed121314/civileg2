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
 *   cap 3200 x 3200 x 850 mm -> concrete 3.2 * 3.2 * 0.85 = 8.704 m3, steel 470.556 kg
 *   steel 470.556 kg is the app's take-off, not a weighed bar list: bottom 31 dia 14 each way and
 *   top 28 dia 14 each way, every bar 3200 mm (the full cap width, no cover deduction) plus 100 mm
 *   per bar for the bends = 31 x 3.2 x 2 + 28 x 3.2 x 2 + 118 x 0.1 = 389.4 m; dia 14 at 7850 kg/m3
 *   is 1.20841 kg/m, so 389.4 x 1.20841 = 470.556 kg. The old 312.511 kg read the same way:
 *   30 dia 16 each way, 3200 mm, plus 100 mm per bar = 198.0 m at 1.57833 kg/m.
 *     850 mm is the one-way shear at d/2 from the column face: the governing direction carries
 *     1644.4 kN over 3200 x 765 mm = 0.6718 MPa against qcu 0.7155 MPa; at 800 mm the same section
 *     reads 0.7186 MPa and fails, so the 50 mm step lands on 850
 *   PILE-C2 (pile-02 form): the app's own rule (no ECP cite) - at the default 3.0D spacing this page
 *   treats the cap as a stocky element, so the cap shear rows are omitted and the strut-and-tie note
 *   rides in the warnings. Listed checks: axial
 *   959.209/207.345 FAIL, lateral per pile 25/481.230 PASS, pile steel 0.569% PASS (the shaft moment is
 *   the 36.2 kN.m at the applied lateral load, so the 0.5% minimum governs: 8 dia 16 = 1608.5 mm2 over
 *   282743 mm2) - so 3 checks, 1 failed.
 *   The settlement row is NOT listed either: Es was not entered, the row is not computed, and its
 *   plain prompt rides in the warnings the sheet prints (PILE-02).
 */
class PileDrawingSummaryTest {
    private val result = ECPPileFoundation().designPile(PileInput(settlingLayerDepth = 13.5))

    @Test
    fun sheetCarriesTheCapQuantities() {
        val s = pileDrawingSummary(result)
        assertEquals(8.704, s.concreteVolume, 1e-3)
        assertEquals(470.556, s.steelWeight, 1e-2)
    }

    @Test
    fun sheetListsTheComputedChecksAndOmitsTheUncomputedSettlement() {
        val s = pileDrawingSummary(result)
        assertEquals(3, s.safetyChecks.size)
        // the axial row fails; lateral and pile steel pass. The row prints the GOVERNING pile
        // (513.889 + 445.321 = 959.209 kN), not the average 500 kN, so the row and the verdict ratio
        // divide to the same number.
        assertEquals(1, s.failedCheckCount)
        val axialRow = s.safetyChecks.first { it.name.startsWith("Pile axial") }
        assertEquals(959.209, axialRow.calculated, 1e-2)
        assertEquals(207.345, axialRow.limit, 1e-2)
        assertEquals(s.utilizationRatio, axialRow.calculated / axialRow.limit, 1e-4)
        assertFalse(axialRow.passed)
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
        //   governing pile load (MS-1) = 2000/4 + 50 x 0.9 / 3.24 = 513.889 kN
        //   demand per pile = 513.889 + 445.321 = 959.209 kN; ratio = 959.209 / 207.345 = 4.62615
        assertEquals(4.62615, s.utilizationRatio, 1e-4)
    }

    @Test
    fun theStripNamesTheCodeTheSheetHeaderNames() {
        // The header prints foundationCodeTitle(code); the strip's CODE line is printed by
        // DrawingUtils only when designCodeLabel is not blank, so a blank label meant the sheet said the
        // edition in one place and nothing in the other.
        assertEquals("ECP 203-2025", pileDrawingSummary(result).designCodeLabel)
        val sbc = com.civileg.app.domain.calculations.sbc.SBCPileFoundation().designPile(PileInput())
        assertEquals("SBC 304-CR-2018", pileDrawingSummary(sbc).designCodeLabel)
        val aci = com.civileg.app.domain.calculations.aci.ACIPileFoundation().designPile(PileInput())
        assertEquals("ACI 318 (edition not verified)", pileDrawingSummary(aci).designCodeLabel)
    }
}
