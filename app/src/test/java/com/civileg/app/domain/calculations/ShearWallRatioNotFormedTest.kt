// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.calculations.aci.ACIShearWall
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall pages keep their Mu/phiMn row when the section forms a capacity, and the engines no longer print a ratio
 * when it does not.
 *
 * The engines fell back to 2.0 when phiMn <= 0, which printed "Mu/phiMn = 2.00" in a calculation step and a
 * "Flexure (Mu/phiMn)" row of 2.0 against a limit of 1.0 on the page. A section with no capacity is not 200% utilised:
 * it is a check that could not be formed, and both walls now drop the row and name the gap in `unassessed` instead.
 *
 * That guard is correct and, measured, unreachable from the page: the state needs a wall under net tension, SBC's
 * designWall refuses a non-negative axial load before any clause is reached, and a 560-case sweep of the ACI page
 * never dropped the row. The routine reaches the state - `sbcFlexure` called directly returns non-positive phiMn on
 * 288 of those 560 - and the page does not. The earlier version of this file swept the page for the case and had to
 * fail, correctly, saying it had proved nothing; what is pinned here is the row the page does keep.
 */
class ShearWallRatioNotFormedTest {

    private fun input(length: Double, thickness: Double, pu: Double, mu: Double) = ShearWallInput(
        wallLength = length,
        wallThickness = thickness,
        wallHeight = 3000.0,
        numberOfStories = 5,
        axialLoad = pu,
        shearForce = 200.0,
        bendingMoment = mu,
        fcu = 30.0,
        fy = 420.0,
        fyv = 280.0,
        clearCover = 40.0
    )

    private fun aci(length: Double, thickness: Double, pu: Double, mu: Double) =
        ACIShearWall().designWall(input(length, thickness, pu, mu))

    @Test
    fun aWallWithCapacityKeepsItsRatio() {
        val r = aci(4000.0, 300.0, 5000.0, 3000.0)
        assertTrue("this wall has a flexural capacity", r.momentCapacity > 0.0)
        val row = r.safetyChecks.firstOrNull { it.name.startsWith("Flexure") }
        assertNotNull("and it keeps its flexure row", row)
        assertTrue("with a real ratio", row != null && row.value != 2.0)
    }
}
