package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteMemberDesignResult
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.FrameMemberType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Red is a verdict. Amber is the absence of one.
 *
 * The column and concrete-beam cards used to take their colour straight from isSafe, so a member whose check never ran
 * - no section, no envelope, no length - was painted the same red as a member the code found unsafe, with the reason
 * sitting inside it in a quieter colour. This pins the third state so a later line has to argue with it.
 */
class VerdictSurfaceTest {

    @Test
    fun `an unassessed member is neither a pass nor a failure`() {
        assertEquals(VerdictSurface.NOT_ASSESSED, verdictSurface(assessed = false, isSafe = false))
        // The dangerous reading: an unassessed member that happens to carry isSafe = true must still not be a pass.
        assertEquals(VerdictSurface.NOT_ASSESSED, verdictSurface(assessed = false, isSafe = true))
    }

    @Test
    fun `an assessed member is a pass or a failure on its own flag`() {
        assertEquals(VerdictSurface.PASS, verdictSurface(assessed = true, isSafe = true))
        assertEquals(VerdictSurface.FAIL, verdictSurface(assessed = true, isSafe = false))
    }

    @Test
    fun `a concrete member result built without the flag is unassessed, not safe`() {
        // The default is false on purpose: a construction site that has not been taught to set it must read as
        // "nothing was checked here", never as a pass.
        val result = ConcreteMemberDesignResult(
            memberId = 1,
            memberName = "B1",
            memberType = FrameMemberType.Beam,
            section = ConcreteSectionProps(300.0, 500.0, 30.0, 420.0, 50.0),
            maxMoment = 10.0,
            maxShear = 5.0,
            axialForce = 0.0,
            isSafe = true
        )
        assertEquals(false, result.assessed)
        assertEquals(VerdictSurface.NOT_ASSESSED, verdictSurface(result.assessed, result.isSafe))
    }
}
