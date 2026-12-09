package com.civileg.app.domain.calculations

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.base.PileFoundationDesign
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The cover the drawing prints is the cover the pile section was detailed to.
 *
 * Before this the cover never travelled at all: the card hardcoded 75.0 in two places and the sheet was handed a
 * literal 75.0 by the view model, so a design detailed at another cover drew and printed 75 mm and no test could see
 * it, because the number had no path out of the engines.
 *
 * What the engines actually detail the pile section to is not one thing, and that is why this file pins each case
 * separately rather than asserting a single rule:
 *  - ECP uses PILE_COVER, its own constant (75 mm), for d, d' and the bar layout.
 *  - ACI and SBC build d from the cap cover field (input.capConcreteCover).
 *  - PileInput.cover, the field the page shows as the cover, reaches the cap's effective depth on all three and
 *    never the pile section. The third test pins that, so unifying the sources has to change a test on purpose
 *    instead of quietly changing a drawing.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 */
class PileCoverCarryTest {

    private fun engines(): List<PileFoundationDesign> =
        listOf(ECPPileFoundation(), ACIPileFoundation(), SBCPileFoundation())

    @Test
    fun `ECP details the pile section to its own 75 mm constant and the result carries it`() {
        val res = ECPPileFoundation().designPile(PileInput(cover = 60.0, capConcreteCover = 60.0))
        assertEquals(
            "ECP's pile section is detailed to PILE_COVER, so 60 mm on the page does not move it",
            75.0, res.coverMm, 1e-9
        )
    }

    @Test
    fun `ACI and SBC detail the pile section to the cap cover field and the result carries it`() {
        listOf(ACIPileFoundation(), SBCPileFoundation()).forEach { engine ->
            val res = engine.designPile(PileInput(cover = 60.0, capConcreteCover = 60.0))
            assertEquals(
                "${engine::class.simpleName}: designPileReinforcement reads the cap cover for d, so 60 in is 60 out",
                60.0, res.coverMm, 1e-9
            )
        }
    }

    @Test
    fun `the page's cover field does not reach the pile section on any code`() {
        // Characterisation of the defect this row found, not an endorsement of it: PileInput.cover governs the
        // cap's effective depth and nothing else. If the sources are ever unified, this test fails first, which is
        // the point - the drawing's cover would move, and that must be a decision and not a side effect.
        engines().forEach { engine ->
            val thin = engine.designPile(PileInput(cover = 40.0))
            val thick = engine.designPile(PileInput(cover = 90.0))
            assertEquals(
                "${engine::class.simpleName}: the pile section's cover does not follow the page's cover field",
                thin.coverMm, thick.coverMm, 1e-9
            )
        }
    }
}
