package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-02 verdict gates. One verdict per page, SAFE or NOT SAFE only:
 *   SAFE needs every assessed check passing, no open input prompt, and spacing at or above the
 *   printed minimum (3D friction pile, 2D on rock, the design reference). A missing settlement input
 *   is a plain prompt that keeps the page out of SAFE; the settlement row itself is omitted
 *   (computed = false), never labelled.
 *
 * Harness-verified: PileInput(axialLoad = 600, spacing = 3.5, pileDiameter = 1200, embedmentDepth = 15,
 * settling depth 5, Es = 20 MPa, allowable 25 mm) is SAFE on all three engines (engine runs: util 0.300 on
 * all three); the same input without Es is NOT SAFE with both prompts in the warnings; spacing 2.5D blocks
 * SAFE with the minimum-spacing warning.
 *
 * PILE-NSF-4/5: the SBC/ACI figure was 0.463 while the dragload was the sand expression over the water-table
 * depth, and 0.961 once clay took the adhesion and the depth was still the water-table depth. With the
 * settling-layer depth entered as an input (PILE-NSF-5) this pile has no shaft above the tip, 15.0 - 15.0 = 0,
 * so there is no settling soil on the shaft and no dragload: demand 600/4 = 150 kN against a 499.513 kN
 * allowable = 0.300292 on every engine. The 0.961 was the water-table depth charging a pile that had no
 * compressible layer on its shaft.
 */
class PileVerdictGateTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test
    fun completePassingInputIsSafe() {
        // PILE-C2: the cap verdict needs the beam model, allowed only above 3D, so this passing case
        // runs at 3.5D. The pile is fully embedded (embedment = length), so there is no compressible
        // layer and no dragload: the ECP clay dragload is the adhesion over pileLength - embedmentDepth
        // (PILE-NSF-1), which for the default 600 mm / 1.5 m embedment case is 445.3 kN per pile against
        // a 207.3 kN allowable - that case was only ever harness-verified on the SBC engine and is NOT
        // SAFE on the ECP engine, so it cannot pin a passing verdict. D = 1200 mm, embedment 15 m:
        // engine runs ECP util 0.300, SBC/ACI util 0.463, all SAFE.
        for (e in engines) {
            val r = e.designPile(PileInput(axialLoad = 600.0, spacing = 3.5, pileDiameter = 1200.0, embedmentDepth = 15.0, settlingLayerDepth = 5.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
            assertTrue(r.warnings.none { it.contains("soil modulus") || it.contains("allowable settlement") })
            assertTrue(r.isSafe)
        }
    }

    @Test
    fun spacingAtOrBelowThreeDiametersBlocksSafeQuietly() {
        // PILE-C2 (pile-02 form): an app rule, not an ECP one. This page does not implement strut-and-tie,
        // so at 3.0D spacing it treats the cap as a stocky element: the page stays NOT SAFE with a plain
        // note and the cap rows are omitted - never a label. ECP 203-2025 6-7-2-4 permits strut-and-tie
        // (6-7-2-4-1, 6-7-2-4-3) and 6-7-2-4-2 spreads the tie steel over 1.5D where centres exceed 3D; neither
        // clause makes 3D a threshold, so the note names the 3D rule as the app's own.
        for (e in engines) {
            val r = e.designPile(PileInput(axialLoad = 600.0, spacing = 3.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
            assertFalse(r.isSafe)
            assertTrue(r.warnings.contains(com.civileg.app.domain.PILE_CAP_APP_RULE_NOTE))
        }
        // The ECP clause itself belongs to the ECP page: SBC and ACI print the app rule alone.
        val ecp = ECPPileFoundation().designPile(PileInput(axialLoad = 600.0, spacing = 3.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
        assertTrue(ecp.warnings.contains(com.civileg.app.domain.PILE_CAP_STRUT_TIE_NOTE))
    }

    @Test
    fun theAciAndSbcPagesPrintNoEcpClauseOnAStockyCap() {
        // PILE-C2 (pile-02 form): the ECP clause belongs to the ECP page. An ACI or SBC pile page prints
        // only the code-neutral app-rule note, so no warning on it may name ECP.
        for (e in listOf(ACIPileFoundation(), SBCPileFoundation())) {
            val r = e.designPile(PileInput(axialLoad = 600.0, spacing = 3.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
            assertTrue(r.warnings.contains(com.civileg.app.domain.PILE_CAP_APP_RULE_NOTE))
            assertFalse(r.warnings.any { it.contains("ECP") })
        }
    }

    @Test
    fun missingSettlementInputsBlockSafeWithPlainPrompts() {
        for (e in engines) {
            val r = e.designPile(PileInput(axialLoad = 600.0))
            assertFalse(r.isSafe)
            assertFalse(r.settlementResult.computed)
            assertTrue(r.warnings.any { it.contains("soil modulus Es") })
            assertTrue(r.warnings.any { it.contains("allowable settlement") })
        }
    }

    @Test
    fun spacingBelowTheMinimumBlocksSafe() {
        for (e in engines) {
            val r = e.designPile(PileInput(axialLoad = 600.0, spacing = 2.5, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
            assertFalse(r.isSafe)
            assertTrue(r.warnings.any { it.contains("below the minimum 3.0 d") })
        }
    }

    @Test
    fun rockHasNoSettlementOrLateralRows() {
        for (e in engines) {
            val r = e.designPile(PileInput(soilType = SoilType.ROCK, cu = 2000.0, axialLoad = 600.0))
            // No sourced rock-socket settlement or lateral method: rows not computed, no prompts either.
            assertFalse(r.settlementResult.computed)
            assertFalse(r.warnings.any { it.contains("soil modulus Es") })
            assertTrue(r.lateralCapacity == 0.0)
        }
    }

    @Test
    fun settlementThatDidNotRunIsNamedAndCannotReadSafe() {
        // PILE-SET-1: rock has no settlement row and no input prompt, so the page used to read SAFE in silence.
        for (e in engines) {
            val r = e.designPile(PileInput(soilType = SoilType.ROCK, cu = 2000.0, axialLoad = 600.0, spacing = 3.5, pileDiameter = 1200.0, embedmentDepth = 15.0))
            assertFalse(r.settlementResult.computed)
            assertFalse(r.isSafe)
            assertTrue(r.warnings.count { it.startsWith("Settlement: not run") } == 1)
            val s = com.civileg.app.ui.compose.components.drawings.pileDrawingSummary(r)
            assertFalse(s.codeAcceptanceComplete)
            assertFalse(s.listedChecksFailed)
            assertTrue(s.acceptanceIncomplete)
            assertTrue(s.codeNotes.any { it.startsWith("Settlement: not run") })
        }
    }
}
