// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing engine refuses to design without a cover, and the app is what answers that refusal.
 *
 * [EcpCombinedFootingCoverTest] proves the engine refuses. It cannot prove the app gives it a cover:
 * `ECPFooting.designCombinedFooting` hands the combined engine `getMinCover()`, and if that line passed a constant,
 * or stopped passing anything, every other combined-footing test would still pass - they set the cover on the engine
 * themselves - while the app designed on whatever the constant was. These two assert the wiring instead of the engine.
 */
class CombinedFootingCoverWiringTest {

    private fun design(coverMm: Double?) = ECPFooting().also { it.coverMm = coverMm }.designCombinedFooting(
        fcu = 25.0,
        fy = 400.0,
        axialLoad1 = 1500.0,
        axialLoad2 = 2000.0,
        distanceBetweenColumns = 5000.0,
        soilBearingCapacity = 200.0,
        footingDepth = 600.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnWidth = 400.0,
        columnDepth = 400.0,
        col2Width = 400.0,
        col2Depth = 400.0
    ,
            serviceLoad1Kn = (1500.0) / 1.5, serviceLoad2Kn = (2000.0) / 1.5)

    @Test
    fun theAppCannotDesignACombinedFootingWithoutACover() {
        val e = assertThrows(IllegalArgumentException::class.java) { design(null) }
        assertTrue(
            "the refusal must name the cover, so a caller knows what is missing: ${e.message}",
            e.message!!.contains("cover", ignoreCase = true)
        )
    }

    @Test
    fun theCoverTheAppPassesIsTheOneTheDesignIsMeasuredFrom() {
        val thin = design(40.0)
        val thick = design(75.0)

        // Every effective depth, spacing and bar length in the combined design is measured from the cover, so a
        // call site that handed the engine a constant would return the same row for both of these.
        assertNotEquals(
            "the app's cover did not reach the design: 40 mm and 75 mm produced the same bottom row",
            thick.reinforcement.spacing,
            thin.reinforcement.spacing,
            1e-9
        )

        // And the number is the engine's own, not merely a different one: the app path and a direct call at the same
        // cover have to land on the same layout. This is the assertion that fails if the call site starts passing
        // something other than getMinCover().
        val direct = ECPCombinedFooting().apply { coverMm = 40.0 }.design(
            p1 = 1500.0,
            p2 = 2000.0,
            col1Width = 400.0,
            col1Depth = 400.0,
            col2Width = 400.0,
            col2Depth = 400.0,
            distanceBetweenColumns = 5000.0,
            soilBearingCapacity = 200.0,
            footingThickness = 600.0,
            fcu = 25.0,
            fy = 400.0,
            // The engine takes the two service loads instead of a factor to divide them back out by. This case is
            // DEAD_LIVE at the ECP 1.5, the same factor the old argument passed, so the service loads are the same
            // numbers the engine used to recover and nothing in the assertion below moves.
            p1Service = 1500.0 / LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.ECP),
            p2Service = 2000.0 / LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.ECP)
        )
        assertEquals(
            "the app's bottom row spacing is not the layout the engine computes at the cover the app resolved",
            direct.longBottomBarSpacing,
            thin.reinforcement.spacing,
            1e-9
        )
    }
}
