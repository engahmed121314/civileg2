// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.shearwall

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The verdict is decided by the rows and the gaps, and by nothing a person set by hand.
 *
 * The result carried a `sourceVerified` flag that one engine assigned `true` as a literal and the other two never
 * assigned at all. It read as "every rule was checked against a code source", which nothing could check, and it held
 * two engines at INCOMPLETE for a reason the page could not show - a trap that would have surfaced the day their gaps
 * closed, as a page that could not pass and would not say why. It is gone: FAIL when a row failed, INCOMPLETE when a
 * required check did not run, PASS when neither holds.
 *
 * These tests are the reachability the flag used to block: PASS is reachable, INCOMPLETE is caused by a named gap, and
 * FAIL outranks both.
 */
class ShearWallVerdictReachabilityTest {

    private fun wall(type: WallType = WallType.ORDINARY, shearDepth: Double? = null) = ShearWallInput(
        wallType = type,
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
        shearDepth = shearDepth
    )

    @Test
    fun `a wall with no failed row and no gap reaches PASS`() {
        val res = ECPShearWall().designWall(wall())
        assertTrue("the case must have no failed row: ${res.safetyChecks.filter { !it.isSafe }.map { it.name }}",
            res.safetyChecks.none { !it.isSafe })
        assertTrue("the case must have no gap: ${res.unassessed}", res.unassessed.isEmpty())
        assertEquals("nothing but the rows and the gaps decides the verdict", ShearWallVerdict.PASS, res.verdict)
    }

    @Test
    fun `a gap alone holds INCOMPLETE and names itself`() {
        // The slenderness gap is gone - it was replaced by the thickness check of Table 11.3.1.1 - so the case that
        // still holds a verdict back is a wall the flexure declines: the demand it would need is not entered, and the
        // page says which check it is waiting on rather than reading as a pass.
        val res = SBCShearWall().designWall(wall(WallType.SPECIAL))
        assertEquals(ShearWallVerdict.INCOMPLETE, res.verdict)
        assertTrue("the gap must be a sentence on the page: ${res.unassessed}", res.unassessed.isNotEmpty())
        assertTrue("the gap names the check it is waiting on: ${res.unassessed}",
            res.unassessed.any { it.startsWith("Flexure and axial") })
    }

    @Test
    fun `a failed row outranks the gaps`() {
        val res = SBCShearWall().designWall(wall(WallType.SPECIAL).copy(shearForce = 4000.0))
        assertTrue("the case must fail a row", res.safetyChecks.any { !it.isSafe })
        assertEquals(ShearWallVerdict.FAIL, res.verdict)
    }
}
