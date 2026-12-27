// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.BeamDesignResult
import com.civileg.app.domain.entities.BarGroup
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 203-2025 clause 6-3-1-9 item 6: a beam deeper than 900 mm takes side shrinkage bars with area not
 * less than 8% of the tension steel area, spacing not more than 300 mm, and diameter not less than
 * sqrt(Sb x b / fy) with b the beam width capped at 500 mm.
 */
class Ecp2025SideBarDiameterTest {

    private fun beamResult(
        width: Double,
        depth: Double,
        fy: Double,
        asRequired: Double
    ) = BeamDesignResult(
        beamWidth = width,
        beamDepth = depth,
        span = 6.0,
        clearSpan = 5.5,
        effectiveDepth = depth - 90.0,
        fcu = 30.0,
        fy = fy,
        deadLoad = 25.0,
        liveLoad = 15.0,
        designCode = DesignCode.ECP,
        supportType = "SS",
        sectionType = "RECTANGULAR",
        bottomBarCount = 6,
        bottomBarDia = 20,
        topBarCount = 2,
        topBarDia = 12,
        stirrupDia = 10,
        stirrupSpacingSupport = 100.0,
        stirrupSpacingMidspan = 150.0,
        asRequired = asRequired
    )

    private fun sideBarGroup(depth: Double, width: Double, asRequired: Double): BarGroup? =
        BeamDrawingPackageBuilder.buildPackage(beamResult(width, depth, 500.0, asRequired))
            .groups
            .find { it.mark == "05" }

    @Test
    fun `a beam deeper than 900 mm meets the diameter equation`() {
        val asRequired = 2500.0
        val width = 600.0
        val group = sideBarGroup(depth = 1200.0, width = width, asRequired = asRequired)
        assertNotNull("a 1200 mm deep beam must carry side bars", group)
        group!!
        assertNotNull("the diameter equation needs the side bar spacing", group.spacingMm)
        val spacing = group.spacingMm!!
        val requiredDiameter = sqrt(spacing * minOf(width, 500.0) / 500.0)
        assertTrue(
            "phi ${group.diameterMm} mm is below sqrt(Sb x b / fy) = ${"%.2f".format(requiredDiameter)} mm",
            group.diameterMm >= requiredDiameter
        )
        assertTrue("side spacing $spacing mm exceeds 300 mm", spacing <= 300.0)
        assertTrue(
            "side area ${group.totalAreaMm2} mm2 is below 8% of $asRequired mm2",
            group.totalAreaMm2 >= 0.08 * asRequired
        )
    }
}
