package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FootingLoadInput
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A combined footing whose two loads are genuinely different, which is the only case that can tell the fix from the defect it
 * replaces. Every other combined fixture hands the engine a factored load and the service load that dividing it by 1.5 would
 * give, so it is a dead-equals-live case by construction.
 *
 * Column 1: D 1200, L 300 -> 1.4*1200 + 1.6*300 = 2160 kN factored, 1500 kN in service.
 * Column 2: D  900, L 200 -> 1.4*900  + 1.6*200 = 1580 kN factored, 1100 kN in service.
 * Total 3740 factored, 2600 in service. The true ratio is 0.695187, not the 0.666667 that 1/1.5 gives.
 *
 * Geometry by hand (columns 400x400, S 4.0 m, SBC 200 kPa, t 500, fcu 25, fy 360):
 *   netSBC = 200 - 25*0.5 = 187.5 kPa
 *   A_req  = 2600*1.1/187.5 = 15.2533 m2
 *   centroid from col1 = 1100*4.0/2600 = 1.69231 m
 *   minLength = 2*max(1.69231 + 0.15 + 0.2, (4.0 - 1.69231) + 0.15 + 0.2) = 5.31538 m
 *   length  = max(sqrt(15.2533*2.5), 5.31538) = 6.17522 m, rounded up to 6.20 m
 *   width   = 15.2533/6.20 = 2.46021 m, rounded up to 2.50 m; area 15.50 m2
 *   the footing is centred on the resultant, so q is uniform: qMax = 3740/15.50 = 241.290 kPa ultimate
 *   service pressure = 241.290 * 2600/3740 = 167.74 kPa
 *
 * What the averaged route produced for the same two columns, for the distance between the numbers:
 *   service loads 2160/1.5 = 1440 and 1580/1.5 = 1053.33, total 2493.33
 *   A_req 14.6276 m2; length 6.05 m; width 2.45 m; area 14.8225 m2
 *   qMax = 3740/14.8225 = 252.319 kPa; service pressure = 252.319/1.5 = 168.21 kPa
 * So the plan the division sized was 14.82 m2 against the 15.50 m2 the entered loads need: 0.15 m shorter and 0.05 m narrower.
 */
class CombinedFootingLoadPairTest {

    @Test
    fun aFootingIsSizedOnTheServiceLoadTheUserEntered() {
        val pair1 = FootingLoadInput.resolve(DesignCode.ECP, deadKn = 1200.0, liveKn = 300.0)
        val pair2 = FootingLoadInput.resolve(DesignCode.ECP, deadKn = 900.0, liveKn = 200.0)
        assertEquals(2160.0, pair1.factoredKn, 1e-9)
        assertEquals(1500.0, pair1.serviceKn, 1e-9)
        assertEquals(1580.0, pair2.factoredKn, 1e-9)
        assertEquals(1100.0, pair2.serviceKn, 1e-9)

        val r = ECPFooting().designCombinedFooting(
            25.0, 360.0, pair1.factoredKn, pair2.factoredKn, 4000.0, 200.0, 500.0,
            LoadCombination.DEAD_LIVE, 400.0, 400.0, 400.0, 400.0,
            pair1.serviceKn, pair2.serviceKn
        )

        assertEquals("length from the entered service total", 6200.0, r.requiredLength, 1.0)
        assertEquals("width from the entered service total", 2500.0, r.requiredWidth, 1.0)
        assertEquals("service pressure, qMax times 2600/3740", 167.74, r.soilPressure, 0.05)

        // The division's plan, had it been used for these columns, is smaller by 0.68 m2 of bearing area.
        val planArea = r.requiredLength * r.requiredWidth / 1e6
        assertTrue("plan area $planArea m2 must be the 15.50 m2 the entered loads need", planArea >= 15.49)
        assertTrue("the averaged route gave 14.82 m2 for these columns", planArea > 14.83)
    }
}
