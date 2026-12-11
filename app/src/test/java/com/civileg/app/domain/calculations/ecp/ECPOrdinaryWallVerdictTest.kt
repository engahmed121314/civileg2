package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An ordinary ECP wall reaches a verdict.
 *
 * Every row the page carries is computed from the text the engine cites, so nothing is left open to hold
 * the page at PRELIMINARY. The ordinary shear note, the slenderness note, the cross-tie note are gone; a grade with no column in the tables names the column it used instead of
 * flagging the grade; and a wall the thickness rule does not cover no longer reports a failed slenderness
 * pair it never assessed.
 */
class ECPOrdinaryWallVerdictTest {

    private val engine = ECPShearWall()

    private fun ordinary(fy: Double = 360.0, fyv: Double = 250.0) = ShearWallInput(
        numberOfStories = 10,
        wallType = WallType.ORDINARY, fy = fy, fyv = fyv
    )

    @Test
    fun ordinaryWallHasNoOpenItemHoldingTheVerdict() {
        val r = engine.designWall(ordinary())
        assertTrue("an ordinary wall carries no unassessed row: " + r.unassessed, r.unassessed.isEmpty())
        assertFalse(r.verdict == ShearWallVerdict.INCOMPLETE)
        assertTrue(r.safetyChecks.any { it.name.startsWith("Flexure") })
        assertTrue(r.safetyChecks.any { it.name.startsWith("Minimum wall thickness") })
        // No row and no note stand in for a clause the page does not hold.
        assertFalse(r.safetyChecks.any { it.name.startsWith("Wall shear") })
        assertFalse(r.safetyChecks.any { it.name.startsWith("Slenderness") })
    }

    // 6-5-3-6: Vu above a quarter of the design axial, so the not-exempt branch is taken and not merely
    // reachable. 2000 kN > 0.25 x 5000 kN = 1250 kN.
    @Test
    fun ordinaryWallNotExemptUnder6_5_3_6NamesBothConditionsAndTheCode() {
        val r = engine.designWall(ordinary().copy(shearForce = 2000.0))
        val rowA = r.safetyChecks.firstOrNull { it.name.contains("6-5-3-6 (أ)") }
        assertTrue("the (أ) row is on the page", rowA != null)
        assertFalse("(أ) does not hold for this wall", rowA!!.isSafe)
        assertEquals(2000.0, rowA.value, 1e-9)
        assertEquals(1250.0, rowA.limit, 1e-9)
        val noteB = r.codeNotes.firstOrNull { it.contains("6-5-3-6 (ب)") }
        assertTrue("(ب) prints on a wall that is not exempt under (أ)", noteB != null)
        assertTrue("(ب) carries its limit and units", noteB!!.contains("0.40 N/mm2"))
        assertTrue("(ب) says it was not evaluated", noteB.contains("not evaluated"))
        assertTrue("the sheet says which condition failed",
            r.codeNotes.any { it.contains("Not exempt under 6-5-3-6 (أ)") })
        // The refusal used to say only that the capacity was not established, which reads as a missing read rather
        // than a scoped clause. It now names the reason: the wall shear provision is scoped by 6-8-3-1 to ductile
        // walls forming part of the seismic-force-resisting system, and the print gives no wall shear clause outside
        // that section. The assertion moves with the sentence, and the reason is asserted too, not just the absence.
        assertTrue("the sheet says the capacity is not established here",
            r.codeNotes.any { it.contains("the wall's shear capacity is not established here") })
        assertTrue("the sheet does not say why the capacity is not established",
            r.codeNotes.any { it.contains("6-8-3") && it.contains("seismic-force-resisting system") })
        val bare = (r.codeNotes + r.warnings).filter { it.contains("not exempt", ignoreCase = true) }
            .filterNot { it.contains("under 6-5-3-6 (أ)") }
        assertTrue("no line says not exempt without naming the condition: " + bare, bare.isEmpty())
        assertTrue("(ب) is not an unassessed entry: " + r.unassessed, r.unassessed.isEmpty())
        assertFalse(r.verdict == ShearWallVerdict.INCOMPLETE)
    }

    @Test
    fun aFailingRowStillFailsTheWall() {
        val r = engine.designWall(ordinary().copy(wallThickness = 100.0))
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
        assertTrue(r.safetyChecks.any { it.name.startsWith("Minimum wall thickness") && !it.isSafe })
    }

    @Test
    fun theGradeNotesNameTheirColumn() {
        val r = engine.designWall(ordinary(fy = 300.0, fyv = 300.0))
        assertTrue(r.codeNotes.any { it.contains("takes the 240 column") })
        assertTrue(r.codeNotes.none { it.contains("not a grade") })
    }
}
