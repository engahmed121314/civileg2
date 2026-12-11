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

    /** 3 piles D400 at 1800 mm and 20000 kN: the pile punching runs and fails, the column checks clear. */
    @Test
    fun aFailingPilePunchingReachesThePrintedNotes() {
        val r = ECPPileFoundation().designPileCap(
            base.copy(axialLoad = 20000.0, numberOfPiles = 3, pileDiameter = 400.0, pileSpacing = 1800.0)
        )
        assertTrue("the column checks clear in this fixture", r.punchingShearOk && r.beamShearOk)
        assertTrue("the pile punching must have run, not been refused", r.pilePunchingRefusal == null)
        assertFalse("the fixture must fail the pile punching, or the path is not exercised", r.pilePunchingOk)
        assertTrue(
            "the pile punching failure must reach the printed notes with its two numbers and its clause",
            r.notes.any {
                it.startsWith("Pile punching ") && it.contains(" > ") &&
                    it.contains("%.2f".format(r.pilePunchingStress)) && it.contains("ECP 203 4-2-2-3")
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
