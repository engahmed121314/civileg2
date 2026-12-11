package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 1 % closed-hoop branch is reached by a real wall, and this is the test 0032 said it owed.
 *
 * Until the vertical steel was sized from the moment, the branch was unreached: the distributed steel was the
 * minimum ratio laid out as whole bars, and a member that is a wall under 6-5-1 item 1 cannot get above 1 % that
 * way. The demand search changed that. A 4000 x 300 ordinary wall at Mu = 15000 m lands on 2.09 % of the section,
 * so 6-5-2-2-2 (ج) fires and the page prints the closed-hoop requirement instead of the "not required" row.
 *
 * What this holds: above 1 % the trigger note prints with the ratio, the closed-hoop note prints with its floor
 * and the four points per square metre, and the "Cross ties not required" row does NOT print. Below 1 % the
 * opposite holds, so the branch is conditional rather than always on.
 */
class ShearWallHoopTriggerReachedTest {

    private fun design(mu: Double) =
        ECPShearWall().designWall(
            ShearWallInput(
                wallType = WallType.ORDINARY,
                wallLength = 4000.0, wallThickness = 300.0, numberOfStories = 1,
                axialLoad = 5000.0, bendingMoment = mu, wallHeight = 3000.0
            )
        )

    @Test
    fun `a searched wall above 1 per cent prints the closed hoops, not the not-required row`() {
        val r = design(15000.0)
        val ratio = r.verticalReinforcement.providedArea / (300.0 * 4000.0) * 100.0
        assertTrue("this wall is not above 1 %: $ratio", ratio > 1.0)
        val trigger = r.codeNotes.filter { it.startsWith("Cross ties (") }
        assertTrue(
            "the 1 % trigger note did not print: ${r.codeNotes}",
            trigger.any { it.contains("%") && it.contains("above the 1.00 %") }
        )
        val hoops = r.codeNotes.filter { it.startsWith("Closed hoops not less than") }
        assertTrue("the closed-hoop note did not print: ${r.codeNotes}", hoops.size == 1)
        assertTrue("the hoop note lost the four points per square metre: ${hoops.first()}", hoops.first().contains("four points per square metre"))
        assertTrue("the hoop note lost the 0.25 x bar diameter term: ${hoops.first()}", hoops.first().contains("0.25 x the vertical bar diameter"))
        assertFalse(
            "the page both required hoops and said they are not required: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.any { it.name.startsWith("Cross ties not required") }
        )
    }

    @Test
    fun `a wall below 1 per cent prints the not-required row and no hoop note`() {
        val r = design(3000.0)
        val ratio = r.verticalReinforcement.providedArea / (300.0 * 4000.0) * 100.0
        assertTrue("this wall is not below 1 %: $ratio", ratio < 1.0)
        assertTrue(
            "the not-required row did not print: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.any { it.name.startsWith("Cross ties not required") }
        )
        assertFalse(
            "hoops were required below 1 %: ${r.codeNotes}",
            r.codeNotes.any { it.startsWith("Closed hoops not less than") }
        )
    }
}
