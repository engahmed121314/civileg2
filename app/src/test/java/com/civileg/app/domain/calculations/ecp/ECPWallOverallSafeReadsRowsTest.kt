// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP wall's `isSafe` reads the rows it publishes.
 *
 * The page's verdict reads the rows itself, so the banner was right while the field said safe: a 150 mm ordinary wall
 * under 8000 kN.m fails its flexure row, the page printed FAIL, and `isSafe` was true because flexure is carried as a
 * row rather than as one of the three values the expression beside it reads. Anything that reads the field - a report,
 * an export, a project total - then takes the wrong answer, which is the defect this test pins.
 *
 * The second test keeps the first honest: a term that forced `isSafe` false everywhere would pass the first test.
 */
class ECPWallOverallSafeReadsRowsTest {

    private fun wall(
        thickness: Double, axial: Double, shear: Double, moment: Double, hu: Double? = 3000.0
    ) = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 4000.0,
        wallThickness = thickness,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = axial,
        shearForce = shear,
        bendingMoment = moment,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        clearHeight = hu,
        shearDepth = 3200.0
    )

    @Test
    fun `a wall whose flexure row fails does not report safe`() {
        val res = ECPShearWall().designWall(wall(thickness = 150.0, axial = 500.0, shear = 100.0, moment = 8000.0))
        val failed = res.safetyChecks.filter { !it.isSafe }
        assertTrue("the case must fail a row, or it does not test the reading", failed.isNotEmpty())
        assertEquals(
            "the page already said FAIL; the field must not disagree with it",
            ShearWallVerdict.FAIL, res.verdict
        )
        assertFalse(
            "isSafe must read the rows: ${failed.map { it.name }} failed while isSafe was ${res.isSafe}",
            res.isSafe
        )
    }

    @Test
    fun `a wall with no failed row still reports safe`() {
        val designs = listOf(
            wall(thickness = 400.0, axial = 2000.0, shear = 400.0, moment = 2000.0),
            wall(thickness = 300.0, axial = 1000.0, shear = 100.0, moment = 500.0),
            wall(thickness = 250.0, axial = 500.0, shear = 100.0, moment = 200.0)
        ).map { ECPShearWall().designWall(it) }
        val clean = designs.filter { res -> res.safetyChecks.none { !it.isSafe } && res.unassessed.isEmpty() }
        assertTrue("the list must contain a wall with no failed row and no gap", clean.isNotEmpty())
        clean.forEach { res ->
            assertTrue("a wall with no failed row and no gap must report safe", res.isSafe)
        }
    }
}
