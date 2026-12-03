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
 * Harness-verified on the SBC engine: PileInput(axialLoad = 600, Es = 20 MPa, allowable 25 mm) is
 * SAFE; the same input without Es is NOT SAFE with both prompts in the warnings; spacing 2.5D blocks
 * SAFE with the minimum-spacing warning.
 */
class PileVerdictGateTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test
    fun completePassingInputIsSafe() {
        // PILE-C2: the cap verdict needs the beam model, allowed only above 3D, so this passing case
        // runs at 3.5D.
        for (e in engines) {
            val r = e.designPile(PileInput(axialLoad = 600.0, spacing = 3.5, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
            assertTrue(r.warnings.none { it.contains("soil modulus") || it.contains("allowable settlement") })
            assertTrue(r.isSafe)
        }
    }

    @Test
    fun spacingAtOrBelowThreeDiametersBlocksSafeQuietly() {
        // PILE-C2 (pile-02 form): the cap works as a deep beam, strut-and-tie is not implemented, so
        // the page stays NOT SAFE with a plain note and the cap rows are omitted - never a label.
        for (e in engines) {
            val r = e.designPile(PileInput(axialLoad = 600.0, spacing = 3.0, soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0))
            assertFalse(r.isSafe)
            assertTrue(r.warnings.contains(com.civileg.app.domain.PILE_CAP_STRUT_TIE_NOTE))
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
}
