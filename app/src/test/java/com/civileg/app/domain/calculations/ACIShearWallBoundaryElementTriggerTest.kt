package com.civileg.app.domain.calculations

import com.civileg.app.domain.BoundaryElementType
import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.aci.ACIShearWall
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Whether ACI 18.10.6.3 requires a boundary element, and which rule decides it.
 *
 * The page's own note answers the clause with the extreme fibre stress against 0.2 f'c. The design decision was
 * taken on a different rule: the neutral axis depth against Lw/6, then further ratios of it. So the engine computed
 * one criterion for the sheet and designed to another, and the two disagree. On the fixtures below the deleted rule
 * returned a special boundary element for every moment from 200 kN.m up (c/Lw = 0.240 at 3000 kN.m, against its
 * 0.167 threshold), while the stress criterion returns none until 6 Mu/(bw Lw^2) carries the extreme fibre stress
 * past 0.2 f'c = 6.0 N/mm2, at about 1385 kN.m.
 *
 * The clause text is the reading this repository records, not a page read from an ACI or SBC print: no such print
 * exists for this user. This test pins the engine to the criterion the page prints, not to a printed page.
 */
class ACIShearWallBoundaryElementTriggerTest {

    private fun wall(moment: Double, wallType: WallType = WallType.SPECIAL, fcu: Double = 30.0) =
        ShearWallInput(
            wallType = wallType,
            wallLength = 4000.0,
            wallThickness = 300.0,
            wallHeight = 3000.0,
            numberOfStories = 10,
            axialLoad = 5000.0,
            shearForce = 800.0,
            bendingMoment = moment,
            fcu = fcu,
            fy = 400.0,
            fyv = 250.0,
            clearCover = 25.0
        )

    /** The criterion the page prints: Pu/(bw Lw) + 6 Mu/(bw Lw^2) against 0.2 f'c. */
    private fun stressRequires(input: ShearWallInput): Boolean {
        val sg = input.axialLoad * 1000.0 / (input.wallThickness * input.wallLength) +
            6.0 * input.bendingMoment * 1e6 / (input.wallThickness * input.wallLength * input.wallLength)
        return sg > 0.2 * input.fcu
    }

    @Test
    fun theDecisionFollowsTheCriterionThePagePrints() {
        for (moment in listOf(1.0, 200.0, 500.0, 1000.0, 1400.0, 2000.0, 3000.0, 6000.0, 9000.0)) {
            val input = wall(moment)
            val expected = if (stressRequires(input)) BoundaryElementType.SPECIAL else BoundaryElementType.NONE
            assertEquals("moment $moment: the stress criterion decides",
                expected, ACIShearWall().designBoundaryElements(input).type)
        }
    }

    @Test
    fun theWallTheTwoRulesDisagreeOnTakesTheStressAnswer() {
        // 1000 kN.m: the extreme fibre stress is 5.42 N/mm2, under 0.2 f'c = 6.0, so no element is required. The
        // deleted rule gave a special boundary element here, because the neutral axis depth sat at c/Lw = 0.240.
        assertEquals(BoundaryElementType.NONE,
            ACIShearWall().designBoundaryElements(wall(1000.0)).type)
        // 2000 kN.m: 6.67 N/mm2 is over the limit, so the element is required.
        assertEquals(BoundaryElementType.SPECIAL,
            ACIShearWall().designBoundaryElements(wall(2000.0)).type)
    }

    @Test
    fun anOrdinaryWallGetsNoBoundaryElementFromThisSection() {
        assertEquals(BoundaryElementType.NONE,
            ACIShearWall().designBoundaryElements(wall(9000.0, wallType = WallType.ORDINARY)).type)
    }

    @Test
    fun aFlangedWallClaimsNoElementBecauseTheFlangeStressIsNotModelled() {
        val flanged = wall(9000.0).copy(flangeThickness = 200.0, flangeWidth = 800.0)
        assertEquals(BoundaryElementType.NONE, ACIShearWall().designBoundaryElements(flanged).type)
    }
}
