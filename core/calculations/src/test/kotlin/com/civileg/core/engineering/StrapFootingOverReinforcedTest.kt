package com.civileg.core.engineering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A flexure section that cannot carry its moment at the depth it was given has no steel area.
 *
 * The engine used to substitute b*d*0.04 and hand that to the bar chooser, which turned one failed pad into 951 dia 16
 * at 7.7 mm spacing and 17 tonnes of steel in the schedule and in the weight, with a verdict of UNSAFE sitting beside a
 * full schedule as if the steel were a quantity. These tests hold the refusal in place.
 */
class StrapFootingOverReinforcedTest {

    private fun inputs(strapDepth: Double = 250.0) = StrapFootingDesignEngine.Inputs(
        column1Load = 1200.0, column2Load = 900.0, distanceBetweenColumns = 4000.0,
        column1Width = 400.0, column1Depth = 400.0, column2Width = 400.0, column2Depth = 400.0,
        soilBearingCapacity = 200.0, fcu = 25.0, fy = 360.0,
        strapBeamWidth = 400.0, strapBeamDepth = strapDepth,
        // The ECP hook as the app wires it: NaN when k is above kLimit(fy), which is 0.126 at fy 360 (Eq 4-4 / Table 4-1).
        flexureAs = { mu, b, d, fcu, _ ->
            val k = mu * 1e6 / (fcu * b * d * d)
            if (k > 0.126) Double.NaN else mu * 1e6 / (360.0 / 1.15 * 0.9 * d)
        },
        footingNotThinnerThanColumn = true,
        footingMinSteelRatio = 0.0015
    )

    @Test
    fun `an over-reinforced section issues no bars and no area, and the design fails`() {
        val r = StrapFootingDesignEngine.design(inputs())
        assertFalse(r.isSafe)
        assertTrue(r.strapBeam.topReinforcement.notIssued)
        assertEquals(0, r.strapBeam.topReinforcement.numberOfBars)
        assertTrue(r.strapBeam.topReinforcement.areaRequired.isNaN())
        assertEquals(0.0, r.strapBeam.topReinforcement.areaProvided, 1e-9)
        assertEquals(0.0, r.strapBeam.topReinforcement.spacing, 1e-9)
    }

    @Test
    fun `the refusal names the section, the moment, the depth and which check set the depth`() {
        val r = StrapFootingDesignEngine.design(inputs())
        val why = r.unquantified.joinToString(" | ")
        assertTrue(why.contains("no bar quantity is issued"))
        assertTrue(r.warnings.any { it.contains("the depth here was set by the depth entered for the strap beam") })
        assertTrue(r.warnings.any { it.contains("the depth here was set by punching at the column") })
        assertTrue(r.calculationSteps.any { it.contains("set by punching at the column") })
        assertTrue(r.calculationSteps.any { it.contains("no area and no bar quantity") })
    }

    @Test
    fun `no group reports a substituted area, and every group either has a finite area or none`() {
        val r = StrapFootingDesignEngine.design(inputs())
        listOf(
            r.footing1.reinforcement, r.footing2.reinforcement,
            r.strapBeam.topReinforcement, r.strapBeam.bottomReinforcement
        ).forEach { g ->
            if (g.notIssued) {
                assertTrue(g.areaRequired.isNaN())
                assertEquals(0, g.numberOfBars)
            } else {
                assertTrue(g.areaRequired.isFinite())
                assertTrue(g.numberOfBars > 0)
            }
        }
    }

    @Test
    fun `a section that passes still issues its bars`() {
        val r = StrapFootingDesignEngine.design(inputs())
        assertFalse(r.footing2.reinforcement.notIssued)
        assertTrue(r.footing2.reinforcement.numberOfBars > 0)
        assertTrue(r.footing2.reinforcement.areaRequired.isFinite())
    }
}
