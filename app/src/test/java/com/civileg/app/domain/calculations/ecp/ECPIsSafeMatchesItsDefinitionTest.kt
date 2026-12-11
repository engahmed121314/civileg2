package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.ShearWallVerdict
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * isSafe has to mean what its own comment says: every required check ran and passed.
 *
 * The ECP lane computed it from the unassessed list, the thickness pair and the end-zone steel, and never
 * looked at the checks themselves, so a wall whose flexure row failed came back isSafe = true. The verdict
 * was right (it reads the rows), and the saved record uses the verdict, so nothing the user saw was wrong -
 * which is exactly why the field would have been believed later.
 *
 * SBC and ACI both carry the failed-check term. This pins that the ECP lane now does too, in both directions:
 * a wall with a failing row is not safe, and a wall with no failing row and no gap still is.
 */
class ECPIsSafeMatchesItsDefinitionTest {

    private val engine = ECPShearWall()

    @Test
    fun `a wall whose flexure row fails is not safe`() {
        // 60000 kN.m against the minimum layout's 8708 kN.m: the row fails, so the field must fail with it.
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5, bendingMoment = 60000.0))
        val flexure = r.safetyChecks.first { it.name.startsWith("Flexure Mu <= Mn") }
        assertFalse("the row did not fail, so this test is not testing what it says: $flexure", flexure.isSafe)
        assertFalse("a failed check left the field true", r.isSafe)
        assertTrue("the verdict and the field now agree on failure", r.verdict == ShearWallVerdict.FAIL)
    }

    @Test
    fun `a wall with no failing row and no gap is safe`() {
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5, bendingMoment = 3000.0))
        assertTrue("a row failed on the reference wall: ${r.safetyChecks.filter { !it.isSafe }}",
            r.safetyChecks.all { it.isSafe })
        assertTrue("the unassessed list is not empty: ${r.unassessed}", r.unassessed.isEmpty())
        assertTrue("the field is false with nothing failing", r.isSafe)
    }

    @Test
    fun `a gap still keeps the field false when no row fails`() {
        // A ductile wall with the clear storey height not entered: the thickness row is a gap, not a failure.
        val r = engine.designWall(ShearWallInput(wallType = com.civileg.app.domain.WallType.SPECIAL,
            wallLength = 4000.0, wallThickness = 300.0, numberOfStories = 10))
        assertTrue("a row failed, so the gap is not what is being tested: ${r.safetyChecks.filter { !it.isSafe }}",
            r.safetyChecks.all { it.isSafe })
        assertTrue("the gap is not recorded: ${r.unassessed}", r.unassessed.any { it.contains("hu") })
        assertFalse("a gap left the field true", r.isSafe)
    }
}
