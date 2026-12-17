package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two rules in the ECP column that existed but could not be reached.
 *
 * The maximum longitudinal steel is 4 per cent at an interior column, 5 at an edge and 6 at a corner (6-4-7 item B).
 * The axial capacity function clamped the steel it was given at the interior figure for every column, so an edge or
 * corner column carrying steel the code allows had its capacity computed on less steel than the section holds. The
 * clamp is gone: the capacity uses the steel it is given, and the maximum is enforced in the verdict, which is the only
 * place that holds the position.
 *
 * The same item allows 8 per cent in the lap-splice region. The app designs one steel area for the whole member and
 * does not model a lap region, so nothing can say whether a section sits at a splice. The rule carried a parameter for
 * it that no caller could answer; the parameter is gone and the allowance is recorded as not implemented rather than
 * left reachable by nobody.
 */
class EcpColumnPositionReachesEveryLimitTest {

    private val engine = ECPColumn()

    @Test
    fun `a corner column's capacity uses the steel the code allows it to hold`() {
        // 400 x 400, fcu 25: 6400 mm2 is 4 per cent of Ag, 9600 is 6 per cent, both legal at a corner column.
        val atFour = engine.calculateAxialCapacity(25.0, 420.0, 400.0, 400.0, 6400.0, LoadCombination.DEAD_LIVE)
        val atSix = engine.calculateAxialCapacity(25.0, 420.0, 400.0, 400.0, 9600.0, LoadCombination.DEAD_LIVE)
        assertEquals("Eq 4-12-a at 6400 mm2", 3144.96, atFour, 0.01)
        assertEquals(
            "Eq 4-12-a at 9600 mm2: on the tree before this change this read 3144.96, the interior 4 per cent clamp",
            4017.44, atSix, 0.01
        )
        assertTrue("more steel the code allows must carry more load", atSix > atFour)
    }

    @Test
    fun `the lap allowance is recorded, not reachable`() {
        for (position in EcpColumnRules.Position.values()) {
            assertTrue(
                "no position reaches the 8 per cent lap allowance: $position",
                EcpColumnRules.maxSteelRatio(position) < 0.08
            )
        }
        assertEquals(0.04, EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE), 1e-12)
        assertEquals(0.05, EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.EDGE), 1e-12)
        assertEquals(0.06, EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.CORNER), 1e-12)
    }
}
