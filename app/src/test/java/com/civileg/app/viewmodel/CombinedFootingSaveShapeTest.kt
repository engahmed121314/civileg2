// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.ecp.ECPCombinedFooting
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The saved record carries the bars the design holds.
 *
 * The defect this exists to stop: the dead save built a FootingResult with a default ReinforcementBar, so a reopened
 * combined design printed one row of ten bars and priced nothing else. These assert the mapping against a design the
 * engine actually produced, not against a hand-built result - a mapping test that fed itself its own numbers would
 * prove nothing about what the screen shows.
 *
 * The cover here is pinned at 75 mm to hold the mapping still: it is the value the engine used to carry and the
 * value these expectations were written against. It is not the code's cover - the app resolves one from ECP 203
 * Table 4-13 by exposure class and fcu, and the open cover row moves it to 20 to 25 mm. When that row lands these
 * expectations move with it, and a red here is that change, not the mapping breaking.
 */
class CombinedFootingSaveShapeTest {

    // The engine no longer defaults a cover: it refuses rather than stand a constant in for
    // Table 4-13. These tests are about the service statics and the saved shape, so they hand it
    // the 75 mm the engine used to carry, which keeps every number they assert.
    private fun design() = ECPCombinedFooting().apply { coverMm = 75.0 }.design(
        p1 = 1200.0,
        p2 = 1600.0,
        col1Width = 400.0,
        col1Depth = 400.0,
        col2Width = 400.0,
        col2Depth = 400.0,
        distanceBetweenColumns = 5000.0,
        soilBearingCapacity = 200.0,
        footingThickness = 600.0,
        fcu = 25.0,
        fy = 360.0
    ,
            p1Service = (1200.0) / 1.5, p2Service = (1600.0) / 1.5)

    private fun state() = CombinedFootingUiState(
        p1 = "1200", p2 = "1600",
        col1Width = "400", col1Depth = "400",
        col2Width = "400", col2Depth = "400",
        distanceBetweenColumns = "5000",
        soilBearingCapacity = "200",
        footingThickness = "600"
    )

    @Test
    fun `the bottom row is the design's own count, diameter and spacing`() {
        val res = design()
        val saved = combinedFootingSaveResult(res, state(), DesignCode.ECP)
        assertEquals(res.longBottomBarCount, saved.reinforcementBottom.numBars)
        assertEquals(res.longBottomBarDia, saved.reinforcementBottom.diameter)
        assertEquals(res.longBottomBarSpacing, saved.reinforcementBottom.spacing, 0.0)
        assertEquals(res.longBottomBarCount, saved.barsX)
        assertEquals(res.longBottomBarDia, saved.barDiameter)
    }

    @Test
    fun `the transverse row is stated, not left at the default`() {
        val res = design()
        val saved = combinedFootingSaveResult(res, state(), DesignCode.ECP)
        val transverse = saved.transverseBottom
        assertNotNull("a combined design states its transverse row", transverse)
        assertEquals(res.transBottomBarCount, transverse!!.numBars)
        assertEquals(res.transBottomBarDia, transverse.diameter)
        assertEquals(res.transBottomBarSpacing, transverse.spacing, 0.0)
        assertEquals(res.transBottomBarCount, saved.barsY)
    }

    @Test
    fun `the top row and its lengths are carried`() {
        val res = design()
        val saved = combinedFootingSaveResult(res, state(), DesignCode.ECP)
        assertEquals(res.longTopBarCount, saved.reinforcementTopX)
        assertEquals(res.topBarLength, saved.topBarLength, 0.0)
        assertEquals(res.topBarHookLength, saved.topBarHookLength, 0.0)
    }

    @Test
    fun `the pressures are carried at the level each field is documented at`() {
        val res = design()
        val saved = combinedFootingSaveResult(res, state(), DesignCode.ECP)
        assertEquals(res.qMaxService, saved.soilPressure, 1e-9)
        assertEquals(200.0, saved.allowablePressure, 1e-9)
        assertTrue("service pressure is below the ultimate one", saved.soilPressure < res.qMax)
    }

    @Test
    fun `a record that states no bars does not become ten of them`() {
        // A design the engine produced before the count fields existed reads 0 for every count. The mapping must carry
        // the zero through rather than let a default turn it into a schedule row.
        val res = design().copy(
            longBottomBarCount = 0, longBottomBarDia = 0,
            transBottomBarCount = 0, transBottomBarDia = 0,
            longTopBarCount = 0
        )
        val saved = combinedFootingSaveResult(res, state(), DesignCode.ECP)
        assertEquals(0, saved.reinforcementBottom.numBars)
        assertEquals(0, saved.barsX)
        assertEquals(0, saved.reinforcementTopX)
    }
}
