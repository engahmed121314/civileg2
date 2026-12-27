// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A cap that fails a check says which one, and by how much, in the notes the page prints.
 *
 * Before this, ECP designPileCap kept a second local list beside `notes` and returned only `notes`, so the four failure
 * sentences - column punching, pile punching, beam shear, cap flexure - were written and thrown away. The page then showed
 * red rows and no sentence, and the reader had to work out from the numbers which check had refused him.
 *
 * Each fixture below is chosen for one failure path, and the assertion is not that a list exists but that the sentence
 * arrives in it, carrying the two numbers the result itself reports. The fixtures are load cases, not designs: the load is
 * what keeps a check failing past the 2500 mm thickness cap or past the point where the thickness search starts refusing.
 */
class PileCapFailureSentencesTest {

    private val base = PileCapInput(axialLoad = 1000.0)

    private fun notesOf(i: PileCapInput) = ECPPileFoundation().designPileCap(i).notes

    private fun has(notes: List<String>, prefix: String) = notes.any { it.startsWith(prefix) }

    /** 2 piles D600 at 5000 kN: the column punching stress runs past the capacity at the thickness the search reaches. */
    @Test
    fun aFailingColumnPunchingReachesThePrintedNotes() {
        val r = ECPPileFoundation().designPileCap(base.copy(axialLoad = 5000.0, numberOfPiles = 2, pileDiameter = 600.0))
        assertFalse("the fixture must fail the column punching, or the path is not exercised", r.punchingShearOk)
        assertTrue(
            "the punching failure must reach the printed notes with its two numbers",
            has(r.notes, "Punching shear ") &&
                r.notes.any { it.startsWith("Punching shear ") && it.contains(" > ") && it.contains("%.2f".format(r.punchingShearStress)) }
        )
    }

    /** 6 piles D400 at 10000 kN: punching clears, the one-way shear does not, so this fixture is the beam shear path alone. */
    @Test
    fun aFailingBeamShearReachesThePrintedNotes() {
        val r = ECPPileFoundation().designPileCap(base.copy(axialLoad = 10000.0, numberOfPiles = 6, pileDiameter = 400.0))
        assertTrue("punching clears in this fixture, so the sentence below is the beam shear one", r.punchingShearOk)
        assertFalse("the fixture must fail the one-way shear, or the path is not exercised", r.beamShearOk)
        assertTrue(
            "the beam shear failure must reach the printed notes with its two numbers",
            has(r.notes, "Beam shear ") && r.notes.any { it.startsWith("Beam shear ") && it.contains(" > ") }
        )
    }

    /**
     * 3 piles D300 at 2000 mm and 16250 kN: the pile punching runs and fails, the column checks clear.
     *
     * The geometry comes from the section, not from nudging the old fixture. ECP 203 4-2-4-3 puts the pile section at
     * d/2 from the loaded area's own dimensions, so a D300 pile carries a section 150 + d/2 from its centre. The fixture
     * this replaced sat at 1800 mm spacing with D400 piles, and at that geometry the corrected section leaves the
     * 2800 x 2600 cap on THREE sides: three cut sides is no closed perimeter, so the engine refused the check by name
     * and the failure sentence this test words was never reached. The old case did not move to passing; it stopped
     * being a check. That boundary - a cap whose section loses a third side and is refused rather than falling back to
     * a longer expression - is decided by counting cut sides, and it sits one spacing step away from a normal design.
     *
     * At 2000 mm spacing with D300 piles the cap is 2800 x 2550, the governing pile keeps two cut sides, and the corner
     * expression applies, b_o = 2 (150 + d/2).
     *
     * Hand arithmetic at the depth the thickness search stops on, d = 2215 mm (t = 2300 less 75 cover less 10):
     *   column: b_o = 2 (400 + 400) + 4 x 2215 = 10460 mm, q_cup = 0.316 (1000/2215)^0.25 sqrt(30/1.5) = 1.1580 MPa,
     *           stress = 16250 x 1.6 / (10460 x 2215) = 1.1222 MPa, so it clears by 3 per cent - one 50 mm thickness
     *           step, which is the most headroom the search can leave on the check it is solving for.
     *   pile:   b_o = 2 (150 + 1107.5) = 2515 mm, one pile carries 16250 x 1.6 / 3 = 8666.7 kN,
     *           stress = 8666.7e3 / (2515 x 2215) = 1.5558 MPa against the same 1.1580 MPa, so it fails by 34 per cent.
     */
    @Test
    fun aFailingPilePunchingReachesThePrintedNotes() {
        val r = ECPPileFoundation().designPileCap(
            base.copy(axialLoad = 16250.0, numberOfPiles = 3, pileDiameter = 300.0, pileSpacing = 2000.0)
        )
        assertTrue("the column checks clear in this fixture", r.punchingShearOk && r.beamShearOk)
        assertTrue("the pile punching must have run, not been refused", r.pilePunchingRefusal == null)
        assertFalse("the fixture must fail the pile punching, or the path is not exercised", r.pilePunchingOk)
        assertTrue(
            "the pile punching failure must reach the printed notes with its two numbers and its clause",
            r.notes.any {
                it.startsWith("Pile punching ") && it.contains(" > ") &&
                    it.contains("%.2f".format(r.pilePunchingStress)) && it.contains("ECP 203 4-2-4-3")
            }
        )
    }

    /** 2 piles D400 at 5000 kN: the face moment is past the singly-reinforced limit at the 2500 mm cap. */
    @Test
    fun aCapPastTheFlexureLimitReachesThePrintedNotes() {
        val r = ECPPileFoundation().designPileCap(base.copy(axialLoad = 5000.0, numberOfPiles = 2, pileDiameter = 400.0))
        assertTrue("the fixture must reach the flexure limit, or the path is not exercised", r.flexureOverReinforced)
        assertTrue(
            "the flexure refusal must reach the printed notes",
            r.notes.any { it.startsWith("Cap flexure:") && it.contains("K_bal") && it.contains("2500 mm limit") }
        )
    }

    /** A cap that passes every check prints none of these sentences: the failure text is not decoration on a green cap. */
    @Test
    fun aCapThatPassesPrintsNoFailureSentence() {
        val r = ECPPileFoundation().designPileCap(base.copy(axialLoad = 2000.0, numberOfPiles = 4, pileDiameter = 600.0))
        assertTrue("the control fixture must pass", r.punchingShearOk && r.beamShearOk && r.pilePunchingOk && !r.flexureOverReinforced)
        for (prefix in listOf("Punching shear ", "Pile punching ", "Beam shear ", "Cap flexure:")) {
            assertFalse("a passing cap must not print '$prefix'", has(r.notes, prefix))
        }
    }
}
