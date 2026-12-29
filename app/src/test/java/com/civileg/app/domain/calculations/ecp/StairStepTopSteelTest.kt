package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.max

/**
 * Eq. 6-2's partial-fixity minimum is a minimum on the span between monolithic supports. A cantilever or
 * spiral step is fixed at one end and has no such span, so the clause does not reach it and the row must
 * not print a number for it - not a zero, not a dash. The item 9 top mesh is a thickness rule and does
 * reach a step, so that is the only top-steel row a step gets.
 *
 * The expectations are the engine's own fields: the required area is compared with the mesh floor rebuilt
 * here from the result's own main steel (0.2*As,main against 5Ø8/m), never with a number the engine printed.
 */
class StairStepTopSteelTest {
    private fun design(type: StairType, waist: Double) = ECPStaircase().designStaircase(
        StaircaseInput(stairType = type, span = 4.0, totalRise = 2.25, stairWidth = 1.2,
            waistThickness = waist, fcu = 25.0, fy = 360.0, deadLoad = 5.0, liveLoad = 4.0,
            supportCondition = StairSupportCondition.UNSPECIFIED)
    )

    private val eq62 = "Support top steel (Eq. 6-2 / §6-2-1-2-3 item 9)"
    private val mesh = "Top mesh at waist > 160 mm (§6-2-1-2-3 item 9)"

    @Test fun aStepHasNoPartialFixityRowAtAll() {
        for (t in listOf(StairType.CANTILEVER, StairType.SPIRAL)) {
            val r = design(t, 200.0)
            assertFalse("$t prints the Eq 6-2 row", r.safetyChecks.any { it.name == eq62 })
            assertTrue("$t prints the item 9 mesh row", r.safetyChecks.any { it.name == mesh })
        }
    }

    @Test fun theStepMeshRowCarriesTheMeshOnly() {
        val r = design(StairType.CANTILEVER, 200.0)
        val row = r.safetyChecks.first { it.name == mesh }
        val meshFloor = max(0.2 * r.mainRebarArea, 5.0 * PI * 8.0 * 8.0 / 4.0)
        assertEquals("the required area is the mesh floor, with no wL2/16 term", meshFloor, row.limit, 1e-6)
        assertTrue("and the row says the clause does not reach", row.description.startsWith("Eq. 6-2 does not apply"))
    }

    @Test fun aThinStepPrintsNeitherRow() {
        val r = design(StairType.CANTILEVER, 140.0)
        assertFalse(r.safetyChecks.any { it.name == eq62 })
        assertFalse(r.safetyChecks.any { it.name == mesh })
    }

    @Test fun aFlightKeepsTheEq62Row() {
        val r = design(StairType.STRAIGHT, 200.0)
        val row = r.safetyChecks.first { it.name == eq62 }
        assertTrue("the flight row keeps the partial-fixity number", row.limit > 0.0)
        assertTrue(row.description.contains("w·L²/16"))
    }
}
