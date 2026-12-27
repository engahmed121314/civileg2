// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing's screen result carries the bar rows the design selected.
 *
 * `CalculatorEngine.calculateFooting`'s combined branch rebuilt those rows from the result: a preferred diameter and a
 * preferred spacing when the engine gave none, a floor of 5 bars, `ceil((dimension - 100) / spacing)` with a hardcoded
 * 100 mm as twice a 50 mm cover on a page whose cover may be 75, and the longitudinal diameter standing in for a
 * missing transverse one. It also disagreed with the page's own drawing path, which counted
 * `ceil(width / spacing)` - so the screen and the sheet could print different counts for one design.
 *
 * It now reads the same rows the sheet does, through CombinedFootingSheetBars, and the counts below are the engines'
 * own. Each assertion is on the engine's number, so a floor, a substitute or a re-derivation shows up here.
 */
class CombinedFootingScreenBarsTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun combined(code: DesignCode) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = 1200.0, fcu = 30.0, fy = 420.0, soil = 200.0, colB = 400.0, colT = 400.0,
        code = code, p2 = 1200.0, distance = 4000.0, combinedThickness = 600.0,
        // ECP reads its cover from the print, so the page path states it: 75 mm, the combined engine's own constant
        // until this row. SBC and ACI keep their own table's default.
        coverMm = if (code == DesignCode.ECP) 75.0 else null,
        // The combined path refuses a design with no service load, and the factor is the code's own averaged one.
        serviceLoad1Kn = 1200.0 / (if (code == DesignCode.ECP) 1.5 else if (code == DesignCode.ACI) 1.4 else 1.55),
        serviceLoad2Kn = 1200.0 / (if (code == DesignCode.ECP) 1.5 else if (code == DesignCode.ACI) 1.4 else 1.55)
    )

    @Test
    fun `the aci combined rows are the design's own counts and diameters`() {
        val r = combined(DesignCode.ACI)
        // The design states its rows through the mapped result; the screen must carry exactly those.
        val rows = com.civileg.app.domain.calculations.utils.CombinedFootingSheetBars.forDesign(
            com.civileg.app.domain.calculations.CalculationFactory
                .getCombinedFootingDesign(DesignCode.ACI)
                .designCombinedFooting(
                    fcu = 30.0, fy = 420.0, axialLoad1 = 1200.0, axialLoad2 = 1200.0,
                    distanceBetweenColumns = 4000.0, soilBearingCapacity = 200.0, footingDepth = 600.0,
                    loadCombination = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE,
                    columnWidth = 400.0, columnDepth = 400.0, col2Width = 400.0, col2Depth = 400.0,
                    // The service loads the divide used to recover, so this test's expectations do not move.
                    serviceLoad1Kn = 1200.0 / 1.5, serviceLoad2Kn = 1200.0 / 1.5
                )
        )
        assertEquals(rows.longitudinal.count, r.barsX)
        assertEquals(rows.longitudinal.diaMm.toInt(), r.barDiameter)
        assertEquals(rows.transverse.count, r.barsY)
        assertEquals(rows.transverse.diaMm.toInt(), r.transverseBottom?.diameter)
        assertTrue("the design places bars in both rows", r.barsX > 0 && r.barsY > 0)
    }

    @Test
    fun `the ecp combined transverse row keeps the engine's own count`() {
        val r = combined(DesignCode.ECP)
        // The specialised engine carries no default cover: state the 75 mm the combined path's numbers were
        // produced with, the same value the other combined sites state.
        val ecp = CalculationFactory.getECPCombinedFootingSpecialized().also { it.coverMm = 75.0 }.design(
            p1 = 1200.0, p2 = 1200.0,
            col1Width = 400.0, col1Depth = 400.0, col2Width = 400.0, col2Depth = 400.0,
            distanceBetweenColumns = 4000.0, soilBearingCapacity = 200.0,
            footingThickness = 600.0, fcu = 30.0, fy = 420.0
        ,
            p1Service = (1200.0) / 1.5, p2Service = (1200.0) / 1.5)
        // The transverse row is spread along the length, so the count that row implies is the engine's own number.
        assertEquals(ecp.transBottomBarCount, r.barsY)
        assertEquals(ecp.transBottomBarDia, r.transverseBottom?.diameter)
        assertEquals(ecp.longBottomBarCount, r.barsX)
        assertEquals(ecp.longBottomBarDia, r.barDiameter)
    }
}
