package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PILE_CAP_NOT_ASSESSED_NOTE
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileLoadCase
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import com.civileg.app.ui.compose.components.drawings.pileDrawingSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-LF-1: the cap checks use a factored load. The cited combinations for dead plus live service load are
 * ECP 203-2025 Eq [3-1] (printed p.3-2) and SBC 304-CR-18 Table 5.3.1 (printed p.32). The wind and seismic load cases
 * would need W or E, which PileInput does not carry, so the cap checks are NOT ASSESSED for them: flagged, shown on the
 * sheet as N/A, left out of the utilisation. The D+L case keeps its checks.
 *
 * Hand check, SBC default pile page input (P 2000, M 50, 4 piles D600 @ 3D = 1800 mm, col 400, fcu 30, fy 400):
 * SBC service factor 1.7 gives Pu = 3400 kN, cap 2560 x 2560 x 800, punching 1.0911 vs 1.2125 MPa
 * (see SBCPileFoundationHandCheckTest).
 */
class PileCapLoadCaseNotAssessedTest {
    private val input = PileInput(axialLoad = 2000.0)

    private fun check(r: com.civileg.app.domain.PileDesignResult) {
        assertTrue(r.capChecksNotAssessed)
        assertTrue(r.warnings.contains(PILE_CAP_NOT_ASSESSED_NOTE))
        assertFalse(r.codeAcceptanceComplete)
        val rows = pileDrawingSummary(r).safetyChecks.filter { it.name.startsWith("Cap") }
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.notAssessed && !it.passed })
        // PILE-LF-1: the shaft steel check is factored too, so it is NOT ASSESSED for these load cases as well
        val steel = pileDrawingSummary(r).safetyChecks.first { it.name.startsWith("Pile longitudinal") }
        assertTrue(steel.notAssessed && !steel.passed)
    }

    @Test fun ecpWind() = check(ECPPileFoundation().designPile(input.copy(loadCase = PileLoadCase.WIND)))
    @Test fun sbcSeismic() = check(SBCPileFoundation().designPile(input.copy(loadCase = PileLoadCase.SEISMIC)))
    @Test fun aciWind() = check(ACIPileFoundation().designPile(input.copy(loadCase = PileLoadCase.WIND)))

    @Test
    fun deadPlusLiveKeepsTheCapChecks() {
        listOf(ECPPileFoundation().designPile(input), SBCPileFoundation().designPile(input), ACIPileFoundation().designPile(input)).forEach { r ->
            assertFalse(r.capChecksNotAssessed)
            assertFalse(r.warnings.contains(PILE_CAP_NOT_ASSESSED_NOTE))
            assertTrue(pileDrawingSummary(r).safetyChecks.filter { it.name.startsWith("Cap") || it.name.startsWith("Pile longitudinal") }.none { it.notAssessed })
        }
    }

    @Test
    fun sbcFactorIsOnePointSeven() {
        // 4 piles, P = 2000, no moment: Pu = 2000 x 1.7 = 3400 kN (was 3200 at 1.6); the SBC cap punching stress
        // at its sized thickness is Pu*1000/(bo*d) with bo = 4*(400+d). Check with the result's own d.
        val r = SBCPileFoundation().designPileCap(
            com.civileg.app.domain.PileCapInput(axialLoad = 2000.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0, cover = 75.0, fcu = 30.0, fy = 400.0)
        )
        val d = r.capThickness - 75.0 - 20.0
        val bo = 4.0 * (400.0 + d)
        assertEquals(3400.0 * 1000.0 / (bo * d), r.punchingShearStress, 1e-6)
    }
}
