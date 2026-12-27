package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sentence a section over the app's strain limit gets, and what it may claim.
 *
 * The engine designs only where phi is the constant 0.90, which is εt ≥ 0.005. ACI 318 9.3.3.1 permits εt down to
 * 0.004 with phi reduced through the Table 21.2.2 transition. The warning used to read "Section exceeds
 * tension-controlled limit ... εt < 0.005", which reads as though the clause set 0.005; it sets 0.004. The sentence
 * now says what the app does and what the code allows, and this test pins both halves.
 *
 * The case is swept rather than written down, because which moment lands in the band is the engine's arithmetic: the
 * claim is that some section does, and that the sentence it gets names the code's 0.004 and not only the app's 0.005.
 */
class StrainLimitSentenceTest {

    private fun aci(moment: Double) = ACIBeam().calculateFlexureReinforcement(
        fcu = 30.0, fy = 420.0, width = 250.0, effectiveDepth = 300.0, totalDepth = 350.0,
        designMoment = moment, loadCombination = LoadCombination.DEAD_LIVE
    )

    private fun sbc(moment: Double) = SBCBeam().calculateFlexureReinforcement(
        fcu = 30.0, fy = 420.0, width = 250.0, effectiveDepth = 300.0, totalDepth = 350.0,
        designMoment = moment, loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `the ACI warning names the code's 0_004 and not only the app's 0_005`() {
        val warning = (1..400).map { it * 0.5 }.asSequence()
            .map { aci(it) }
            .flatMap { it.warnings.asSequence() }
            .firstOrNull { it.contains("0.005") }
        assertTrue("no section produced the strain-limit warning", warning != null)
        assertTrue("the sentence must name the code's limit: $warning", warning!!.contains("0.004"))
        assertTrue("and the clause: $warning", warning.contains("9.3.3.1"))
        assertFalse(
            "it must not present 0.005 as the code's tension-controlled limit: $warning",
            warning.contains("exceeds tension-controlled limit")
        )
    }

    @Test
    fun `the SBC warning carries the same two numbers`() {
        val warning = (1..400).map { it * 0.5 }.asSequence()
            .map { sbc(it) }
            .flatMap { it.warnings.asSequence() }
            .firstOrNull { it.contains("0.005") }
        assertTrue("no section produced the strain-limit warning", warning != null)
        assertTrue("the sentence must name the code's limit: $warning", warning!!.contains("0.004"))
        assertTrue("and the clause: $warning", warning.contains("9.3.3.1"))
    }
}
