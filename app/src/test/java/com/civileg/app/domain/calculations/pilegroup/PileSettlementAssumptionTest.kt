package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PILE_SETTLEMENT_ASSUMPTION
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The settlement row says what it is, on every code.
 *
 * All three engines compute settlement from one soil modulus over the whole shaft, leave the consolidation term at zero
 * and model no soil profile. The page collects one Es, one gamma and one cu, and nothing in the app holds layers, so a
 * settlement number that reads like a full analysis is the dangerous case: an engineer who assumes layers were accounted
 * for will not go looking. Each engine now prints PILE_SETTLEMENT_ASSUMPTION beside the row when it computes one, and
 * prints nothing of the sort when the row did not run, where the reason for not running is already stated instead.
 */
class PileSettlementAssumptionTest {

    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test
    fun `every engine states what the settlement number does not cover`() {
        for (engine in engines) {
            val result = engine.designPile(
                PileInput(soilModulusEsMpa = 20.0, allowableSettlementMm = 25.0, settlingLayerDepth = 13.5)
            )
            assertTrue(
                "${engine.javaClass.simpleName} computed a settlement without saying what it is not: ${result.warnings}",
                result.settlementResult.computed && result.warnings.contains(PILE_SETTLEMENT_ASSUMPTION)
            )
        }
    }

    @Test
    fun `a settlement that did not run carries its reason, not the assumption`() {
        for (engine in engines) {
            val result = engine.designPile(PileInput(soilModulusEsMpa = 0.0, allowableSettlementMm = 25.0))
            assertFalse(
                "${engine.javaClass.simpleName} printed the assumption for a check that never ran",
                result.warnings.contains(PILE_SETTLEMENT_ASSUMPTION)
            )
        }
    }
}
