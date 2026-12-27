// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.BeamDesignResult
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

class BeamDrawingPackageBuilderTest {

    @Test
    fun `test standard beam drawing package layout invariants G1 to G4`() {
        val result = BeamDesignResult(
            beamWidth = 300.0,
            beamDepth = 500.0,
            span = 4.0,
            clearSpan = 3.6,
            effectiveDepth = 450.0,
            fcu = 30.0,
            fy = 400.0,
            deadLoad = 15.0,
            liveLoad = 10.0,
            designCode = DesignCode.ECP,
            supportType = "SS",
            sectionType = "RECTANGULAR",
            bottomBarCount = 4,
            bottomBarDia = 16,
            topBarCount = 2,
            topBarDia = 12,
            stirrupDia = 8,
            stirrupSpacingSupport = 100.0,
            stirrupSpacingMidspan = 150.0,
            asRequired = 650.0
        )

        val layout = BeamDrawingPackageBuilder.buildPackage(result, memberMark = "B101")

        assertTrue("G1 failed", layout.validateG1())
        assertEquals(3, layout.cuts.size)
        assertEquals("1-1", layout.cuts[0].id)
        assertEquals("2-2", layout.cuts[1].id)
        assertEquals("3-3", layout.cuts[2].id)

        assertTrue("G2 failed", layout.validateG2())
        assertTrue("G3 failed: cuts=${layout.cuts.map { "${it.id}: prov=${it.providedAsMm2} req=${it.requiredAsMm2}" }}", layout.validateG3())
        assertTrue("G4 failed: total=${layout.totals.totalWeightKg} sum=${layout.schedule.sumOf { it.totalWeightKg }}", layout.validateG4())

        assertEquals(40.0, layout.coverMm, 0.01)
        assertFalse(layout.groups.any { it.mark == "05" })
    }

    @Test
    fun `test deep beam drawing package includes skin reinforcement`() {
        val deepResult = BeamDesignResult(
            beamWidth = 300.0,
            beamDepth = 750.0,
            span = 6.0,
            clearSpan = 5.5,
            effectiveDepth = 700.0,
            fcu = 35.0,
            fy = 400.0,
            deadLoad = 25.0,
            liveLoad = 15.0,
            designCode = DesignCode.ACI,
            supportType = "SS",
            sectionType = "RECTANGULAR",
            bottomBarCount = 6,
            bottomBarDia = 20,
            topBarCount = 2,
            topBarDia = 12,
            stirrupDia = 10,
            stirrupSpacingSupport = 100.0,
            stirrupSpacingMidspan = 150.0,
            asRequired = 1400.0
        )

        val layout = BeamDrawingPackageBuilder.buildPackage(deepResult, memberMark = "B201")

        assertTrue("G1 failed", layout.validateG1())
        assertTrue("G2 failed", layout.validateG2())
        assertTrue("G3 failed", layout.validateG3())

        // ECP 203 clause 6-3-1-9 item 5, beam deeper than 600 mm: side area not less than 8% of the tension steel
        // area (0.08 x 1400 = 112 mm2) and spacing not more than 300 mm.
        // Side face height 750 - 2 x 40 = 670 mm; bars per face = 670 / 300 rounded up less one, at least 2 -> 2,
        // so 4 bars at 670 / 3 = 223.3 mm spacing (<= 300). The smallest catalog bar that meets 112 mm2 with
        // 4 bars is 8 mm (4 x 50.27 = 201.1 mm2). Depth 750 mm is below the 900 mm of item 6, so the diameter
        // equation does not apply here.
        val skinGroup = layout.groups.find { it.mark == "05" }
        assertNotNull(skinGroup)
        val skin = skinGroup!!
        assertEquals(8, skin.diameterMm)
        assertEquals(4, skin.count)
        assertEquals(223.3, skin.spacingMm ?: 0.0, 0.1)
        assertTrue("side area ${skin.totalAreaMm2} mm2 below 8% of 1400 mm2", skin.totalAreaMm2 >= 0.08 * 1400.0)
        assertTrue(layout.details.any { it.id == "D3" })
    }

    @Test
    fun `test buildDrawingScene creates valid primitives and title block`() {
        val result = BeamDesignResult(
            beamWidth = 300.0,
            beamDepth = 600.0,
            span = 5.0,
            clearSpan = 4.6,
            effectiveDepth = 550.0,
            fcu = 30.0,
            fy = 400.0,
            deadLoad = 20.0,
            liveLoad = 10.0,
            designCode = DesignCode.SBC,
            supportType = "SS",
            sectionType = "RECTANGULAR"
        )

        val layout = BeamDrawingPackageBuilder.buildPackage(result, memberMark = "B301")
        val scene = BeamDrawingPackageBuilder.buildDrawingScene(layout)

        assertTrue(scene.primitiveCount() > 0)
        assertTrue(scene.layerNames().contains("0_OUTLINE"))
        assertTrue(scene.layerNames().contains("0_CENTERLINE"))
        assertTrue(scene.layerNames().contains("0_TITLE_BLOCK"))
    }
}
