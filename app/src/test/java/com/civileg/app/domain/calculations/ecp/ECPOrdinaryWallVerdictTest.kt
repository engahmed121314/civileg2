// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
