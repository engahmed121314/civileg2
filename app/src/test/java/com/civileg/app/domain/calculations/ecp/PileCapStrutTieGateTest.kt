package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PILE_CAP_STRUT_TIE_NOTE
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import com.civileg.app.ui.compose.components.drawings.pileDrawingSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-C2 hand reasoning.
 *
 * ECP 203-2025 6-7-2-7-4 states the strut-and-tie model for pile caps; 6-7-2-7-2-4 allows the beam
 * model only when the pile-centre spacing exceeds 3 pile diameters. At or below 3D (the common case)
 * the page's own note says the beam model does not apply, yet the verdict used to come from that
 * model's checks. Strut-and-tie is not implemented on this page, so in that regime the cap checks are
 * NOT ASSESSED: flagged with a plain note, left out of the sheet rows, out of the utilisation, and the
 * page cannot print SAFE from them. The note stays; the verdict gate is what changes.
 *
 * All three engine paths share the gate (the deep-beam regime is a geometry fact, not code-specific);
 * the SBC/ACI cap notes already said their checks assume a slender cap.
 *
 * Gate boundary: spacing is entered in diameters, so 3.0 x D is gated and 3.5 x D is not.
 * Harness-verified on the SBC and ACI engines (the ECP engine shares the identical edit):
 *   PileInput()           (3.0D): capChecksNotAssessed = true,  note present
 *   PileInput(spacing=3.5) (3.5D): capChecksNotAssessed = false, note absent
 */
class PileCapStrutTieGateTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test
    fun spacingAtOrBelowThreeDiametersGatesTheCapVerdict() {
        for (e in engines) {
            val r = e.designPile(PileInput())
            assertTrue(r.capChecksNotAssessed)
            assertTrue(r.warnings.contains(PILE_CAP_STRUT_TIE_NOTE))
            assertFalse(r.codeAcceptanceComplete)
            // The cap rows drop out of the sheet; the axial/settlement/lateral rows stay.
            val rows = pileDrawingSummary(r).safetyChecks
            assertTrue(rows.none { it.name.startsWith("Cap") || it.name.startsWith("Pile longitudinal") })
            assertEquals(0, pileDrawingSummary(r).notAssessedCheckCount)
        }
    }

    @Test
    fun spacingAboveThreeDiametersKeepsTheCapChecks() {
        for (e in engines) {
            val r = e.designPile(PileInput(spacing = 3.5))
            assertFalse(r.capChecksNotAssessed)
            assertFalse(r.warnings.contains(PILE_CAP_STRUT_TIE_NOTE))
            assertTrue(pileDrawingSummary(r).safetyChecks.count { it.name.startsWith("Cap") } >= 3)
        }
    }

    @Test
    fun theStrutTieNoteItselfStaysOnThePage() {
        // The designPileCap note with the 6-7-2-7 clause numbers is kept, not deleted.
        val r = ECPPileFoundation().designPile(PileInput())
        assertTrue(r.capResult.notes.any { it.contains("6-7-2-7-4") && it.contains("strut-and-tie is required") })
    }
}
