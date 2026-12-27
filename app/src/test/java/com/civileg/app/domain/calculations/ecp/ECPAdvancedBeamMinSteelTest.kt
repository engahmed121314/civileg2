// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced ECP beam's minimum flexural steel, pinned to Eq 4-9 as printed: mu_min = 0.225 sqrt(f_cu)/f_y,
 * not less than 1.1/f_y, with the percentage floors of the same clause. At f_cu 30 N/mm2 and f_y 420 N/mm2
 * that is 0.225 x 5.47723 / 420 = 0.002934, i.e. 0.293 %. The expression this replaces,
 * max(0.26 sqrt(f_cu)/f_y, 0.0013), gave 0.339 % on the same section, and the page announced it as 0.5 %.
 */
class ECPAdvancedBeamMinSteelTest {

    private val fcu = 30.0
    private val fy = 420.0
    private val webWidth = 250.0
    private val webDepth = 500.0

    private fun designTBeam() = ECPAdvancedBeam().designTBeam(
        beamType = BeamType.SimplySupported(span = 5.0),
        flangeWidth = 250.0,
        flangeThickness = 120.0,
        webWidth = webWidth,
        webDepth = webDepth,
        fcu = fcu,
        fy = fy,
        deadLoad = 5.0,
        liveLoad = 5.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        continuity = ECPAdvancedBeam.FlangeContinuity.SIMPLY_SUPPORTED,
        adjacentBeamsSpacingMm = 3000.0
    )

    private fun designLBeam() = ECPAdvancedBeam().designLBeam(
        beamType = BeamType.SimplySupported(span = 5.0),
        flangeWidth = 600.0,
        flangeThickness = 120.0,
        webWidth = webWidth,
        webDepth = webDepth,
        fcu = fcu,
        fy = fy,
        deadLoad = 5.0,
        liveLoad = 5.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        continuity = ECPAdvancedBeam.FlangeContinuity.SIMPLY_SUPPORTED,
        adjacentBeamsSpacingMm = 3000.0
    )

    private fun notesOf(notes: List<String>): String? =
        notes.firstOrNull { it.startsWith("Minimum reinforcement applied") }

    @Test
    fun eq49AtThirtyAndFourTwentyIsPointTwoNineThreePercent() {
        val ratio = EcpMinSteel.ratioEq49(fcu, fy)
        assertEquals("0.225 sqrt(30) / 420", 0.002934, ratio, 1e-6)
        assertEquals("the same ratio in percent", 0.293, ratio * 100.0, 0.001)
    }

    /**
     * The ratio a minimum-steel note prints is the clause's relief form, not Eq 4-9's bare value:
     *
     *   rho_min = min( 1.30 x rho_calculated , Eq 4-9 )
     *
     * At fcu 30 and fy 420, Eq 4-9 gives 0.225 x sqrt(30) / 420 = 0.2934%. The relief is only a cap: the printed
     * number is the calculated ratio increased by 30%, and it reaches 0.2934% only when the calculation is at or
     * above 0.2257%. Both beams here are below that, so both print their own relieved value and neither prints the
     * cap - which is what makes them a test of the rule rather than of a constant.
     */
    @Test
    fun theTCallPrintsTheRatioItUsedAndCarriesThatArea() {
        val r = designTBeam()
        val note = notesOf(r.codeNotes) ?: notesOf(r.flexureResult.codeNotes)
        assertTrue("the section is at its minimum and the page has to say so", note != null)
        // 0.1615% calculated x 1.30 = 0.210%, under the 0.2934% Eq 4-9 cap, so the relief governs and the note
        // prints the relieved value. A note printing 0.293% here would be printing the cap as if it were the answer.
        assertTrue("the note prints the relieved minimum, 0.210%: $note", note!!.contains("0.210%"))
        assertTrue("the Eq 4-9 cap was not reached, so it must not be printed as the minimum: $note",
            !note.contains("ρ_min = 0.293%"))
        val printed = Regex("As,min = (\\d+) mm").find(note)!!.groupValues[1].toDouble()
        assertTrue("the printed minimum is a real area: $printed", printed > 0.0)
        assertEquals("the area the design carries is the minimum it printed", printed, r.flexureResult.astRequired, 1.0)
    }

    @Test
    fun theLCallUsesTheSameRatio() {
        val r = designLBeam()
        val note = notesOf(r.codeNotes) ?: notesOf(r.flexureResult.codeNotes)
        assertTrue("the L beam is at its minimum too", note != null)
        // Same clause, same form, its own number: 0.1754% calculated x 1.30 = 0.228%, under the 0.2934% cap.
        assertTrue("the L call prints its own relieved minimum, 0.228%: $note", note!!.contains("0.228%"))
        assertTrue("the cap was not reached on the L call either: $note", !note.contains("ρ_min = 0.293%"))
        assertTrue("the L call prints the area the relieved ratio gives: $note", note.contains("As,min = 325 mm"))
    }
}
