package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A refusal the reader cannot read is not a refusal.
 *
 * The ECP flexure path built its reason in two languages and the advanced page dropped the English half one line
 * after it was written, so an English reader saw "As required 0 mm²" and an Arabic sentence. ACI and SBC wrote one
 * bilingual sentence and had no English twin at all. Both defects are the same one: the reason reached the card in
 * one language or none.
 *
 * 300 x 300, 6 m, fcu 30, fy 420, dead 25, live 15 is the section MinimumSteelOnAnUndesignableSectionTest already
 * uses: past the peak of the section's moment-steel curve, so no tension steel carries it and all three codes must
 * say so.
 */
class BeamRefusalInBothLanguagesTest {

    private fun ecp(): AdvancedBeamResult = ECPAdvancedBeam().designBeam(
        BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR,
        fcu = 30.0, fy = 420.0, deadLoad = 25.0, liveLoad = 15.0,
        width = 300.0, depth = 300.0, inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun sbc(): AdvancedBeamResult = SBCAdvancedBeam().designBeam(
        BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR,
        fcu = 30.0, fy = 420.0, deadLoad = 25.0, liveLoad = 15.0,
        width = 300.0, depth = 300.0, inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun aci(): AdvancedBeamResult = ACIAdvancedBeam().designBeam(
        BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR,
        fcu = 30.0, fy = 420.0, deadLoad = 25.0, liveLoad = 15.0,
        width = 300.0, depth = 300.0, inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun everyCodeCarriesItsCompressionSteelRefusalInBothLanguages() {
        val cases = listOf<Pair<String, AdvancedBeamResult>>("ECP" to ecp(), "SBC" to sbc(), "ACI" to aci())
        for ((code, result) in cases) {
            val flexure = result.flexureResult
            assertTrue(
                "$code: the card prints this list, so the reason must be in it",
                flexure.warnings.any { it.contains("compression steel", ignoreCase = true) }
            )
            assertTrue(
                "$code: the English half must be readable on its own for the exports",
                flexure.warningsEn.any { it.contains("compression steel", ignoreCase = true) }
            )
            assertTrue(
                "$code: the advanced result must carry the English half on, not drop it",
                result.warningsEn.any { it.contains("compression steel", ignoreCase = true) }
            )
            assertTrue(
                "$code: the sentence the card prints must carry the Arabic half too",
                flexure.warnings.any { it.contains("ضغط") }
            )
        }
    }
}
