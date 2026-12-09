package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A design the engine refused is not printed as a design.
 *
 * Past the single-reinforcement limit the three engines design the section with compression steel. When the bars
 * then do not settle in the depth, the engine says so in its own words - "the section is too small for this moment,
 * the numbers shown are not a design" - and the result carries that sentence as [ReinforcementResult.notAssessedReason]
 * instead of arriving at the page as a set of numbers with a verdict beside them.
 *
 * The reason is the engine's sentence, never one this row shape writes: the pages print it, and a page cannot claim a
 * limit or a clause the engine did not state.
 *
 * Section 250 x 300, d 250, fcu 25, fy 420, Mu 150 kN.m for the refused case; 300 x 400, d 344, fcu 30, fy 420 for
 * the designed ones.
 */
class BeamFlexureRefusalRowTest {

    private val refusalFragment = "the section is too small for this moment"

    private fun ecp(fcu: Double, b: Double, d: Double, h: Double, mu: Double) =
        ECPBeam().calculateFlexureReinforcement(fcu, 420.0, b, d, h, mu, LoadCombination.DEAD_LIVE)

    private fun aci(fcu: Double, b: Double, d: Double, h: Double, mu: Double) =
        ACIBeam().calculateFlexureReinforcement(fcu, 420.0, b, d, h, mu, LoadCombination.DEAD_LIVE)

    private fun sbc(fcu: Double, b: Double, d: Double, h: Double, mu: Double) =
        SBCBeam().calculateFlexureReinforcement(fcu, 420.0, b, d, h, mu, LoadCombination.DEAD_LIVE)

    private fun assertRefused(name: String, r: ReinforcementResult) {
        val reason = r.notAssessedReason
        assertNotNull("$name carried no reason for a section the engine could not lay out", reason)
        assertTrue("$name reported a refused design as safe", !r.isSafe)
        assertTrue("$name: the row shape is not on ($reason)", r.notAssessed)
        assertTrue("$name reason is not the engine's sentence: $reason", reason!!.contains(refusalFragment))
        assertTrue("$name did not warn in the same words: ${r.warnings}", r.warnings.any { it == reason })
        // The design was made and then refused, so compression steel is still reported: this row does not refuse the
        // doubly reinforced path, it stops the page printing an unlaid design as one.
        assertTrue("$name carried no compression steel: ${r.compressionSteelRequired}", r.compressionSteelRequired > 0.0)
        // The reason must be the engine's, not a limit sentence written at this layer.
        assertFalse("$name reason claims a limit the engine did not state: $reason",
            reason.contains("singly reinforced limit"))
    }

    @Test
    fun ecpReportsTheEngineReasonWhenTheBarsDoNotSettle() {
        assertRefused("ECP", ecp(25.0, 250.0, 250.0, 300.0, 150.0))
    }

    @Test
    fun aciReportsTheEngineReasonWhenTheBarsDoNotSettle() {
        assertRefused("ACI", aci(25.0, 250.0, 250.0, 300.0, 150.0))
    }

    @Test
    fun sbcReportsTheEngineReasonWhenTheBarsDoNotSettle() {
        assertRefused("SBC", sbc(25.0, 250.0, 250.0, 300.0, 150.0))
    }

    @Test
    fun aDoublyReinforcedSectionThatLaysOutCarriesNoReason() {
        val r = ecp(30.0, 300.0, 344.0, 400.0, 200.0)
        assertNull("ECP refused a section it could lay out: ${r.notAssessedReason}", r.notAssessedReason)
        assertTrue("ECP designed no compression steel above the singly limit: ${r.compressionSteelRequired}",
            r.compressionSteelRequired > 0.0)
        assertTrue("ECP printed no provided steel", r.astProvided > 0.0)
        assertTrue("ECP reported a laid out design as unsafe", r.isSafe)
    }

    @Test
    fun aSinglyReinforcedSectionInsideTheLimitCarriesNoReason() {
        for ((name, r) in listOf(
            "ECP" to ecp(30.0, 300.0, 344.0, 400.0, 100.0),
            "ACI" to aci(30.0, 300.0, 344.0, 400.0, 100.0),
            "SBC" to sbc(30.0, 300.0, 344.0, 400.0, 100.0)
        )) {
            assertNull("$name refused a section inside the limit: ${r.notAssessedReason}", r.notAssessedReason)
            assertEquals("$name designed compression steel where none is needed", 0.0, r.compressionSteelRequired, 0.0)
            assertTrue("$name reported a design inside the limit as unsafe", r.isSafe)
        }
    }
}
