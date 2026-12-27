// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * s0 is the clause's four-term minimum, and the tie that produces it is a value the page can point at.
 *
 * 6-8-3-3-3 (د) refers the concentrated end bars to 6-8-2-3-2, whose item (ي) prints four limits: the bar-diameter
 * term, 24 x the tie diameter, half the smaller section dimension, and 150 mm. The page asks for the tie diameter and
 * the term is applied from it. Two blanks are not the same input: a field never filled leaves the term out and the
 * spacing printed is an upper bound, which the sheet states; a field the user emptied refuses the spacing, because a
 * spacing that silently drops one of the clause's four terms is a number nobody's rule produced, and this spacing is
 * drawn and scheduled from here.
 *
 * The wall below is one whose every other check passes, so a verdict that moves is the tie's doing and not a second
 * failure standing behind it.
 */
class ECPWallTieSpacingTest {

    private fun wall(tieDiameter: Double? = null, cleared: Boolean = false) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = 1500.0,
        shearForce = 300.0,
        bendingMoment = 2000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 3200.0,
        endBarCount = 8,
        endBarDiameter = 20.0,
        endZoneLength = 400.0,
        tieDiameter = tieDiameter,
        tieDiameterCleared = cleared
    )

    @Test
    fun `the 24 x tie diameter term is applied, not printed beside the spacing`() {
        // A tie small enough for the clause's own term to govern: 24 x 5 = 120 mm, under the 150 mm cap and under the
        // bar-diameter term of 8 x 20 = 160 mm. An engine that printed an upper bound returned 150 here.
        val res = ECPShearWall().designWall(wall(tieDiameter = 5.0))
        assertEquals("the page entered this diameter, so it is the one the design used", 5.0, res.boundaryElementTieDiameterMm!!, 1e-9)
        assertEquals("s0 = min(8 x 20, 24 x 5, 400/2, 150)", 120.0, res.boundaryElementTieSpacingMm!!, 1e-9)
        assertEquals("the schedule carries the spacing the clause produced", 120, res.boundaryElementReinforcement!!.spacing)
        assertEquals("this wall has no other failing check", ShearWallVerdict.PASS, res.verdict)
    }

    @Test
    fun `a blank tie diameter prints the clause's bound and says the term was left out`() {
        val res = ECPShearWall().designWall(wall())
        assertNull("no diameter was entered, so the result states none", res.boundaryElementTieDiameterMm)
        // Three terms: 8 x 20 = 160 mm, half the zone 200 mm, and the 150 mm cap, which governs.
        assertEquals(150.0, res.boundaryElementTieSpacingMm!!, 1e-9)
        assertTrue(
            "a bound is not a refusal: ${res.unassessed}",
            res.unassessed.none { it.startsWith("Tie spacing s0") }
        )
        assertEquals("the wall is otherwise complete", ShearWallVerdict.PASS, res.verdict)
    }

    @Test
    fun `a cleared tie diameter refuses the spacing and holds the verdict`() {
        val res = ECPShearWall().designWall(wall(cleared = true))
        assertNull("the field was emptied, so no s0 was computed", res.boundaryElementTieSpacingMm)
        assertEquals("the row must not carry a spacing the design refused", 0, res.boundaryElementReinforcement!!.spacing)
        assertNotNull("the end-zone steel is still designed", res.boundaryElementReinforcement)
        assertTrue(
            "the reason must name the missing input: ${res.unassessed}",
            res.unassessed.any { it.startsWith("Tie spacing s0") }
        )
        // The same wall passes every other check, so the refusal is what holds it: an engine that dropped the clause's
        // fourth term instead would return 150 mm and a PASS.
        assertEquals("a refused s0 is not a pass", ShearWallVerdict.INCOMPLETE, res.verdict)
    }
}
