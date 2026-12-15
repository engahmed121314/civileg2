package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.CombinedFootingPlanWidth
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan width of a combined footing is set by the bearing area AND by the column it carries.
 *
 * The case below is the one that separates them: two 200 kN columns on 400 kPa soil need 0.71 m2, which over a 3.7 m
 * footing is 200 mm of width - for an 800 mm column. The bearing area alone therefore produced a footing narrower than
 * the column standing on it: the transverse cantilever (B - c) / 2 comes out at -300 mm a side, and the punching
 * critical section at d / 2 = 257 mm from the column face lies 557 mm outside the footing edge on each side, clipped
 * by both free edges, which none of the three codes tabulates and no combined engine here assesses.
 *
 * With d = 600 - 75 - 10 = 515 mm the width floor is 800 + 515 = 1315 mm, rounded up to the engines' 50 mm step, so
 * every code must return at least 1350 mm and say which requirement set it.
 */
class CombinedFootingPlanWidthTest {

    private val fcu = 30.0
    private val fy = 420.0
    private val depth = 600.0
    private val columnPlusDepth = 800.0 + (depth - 75.0 - 10.0) // 1315 mm

    @Test
    fun `aci combined footing is at least the column plus the effective depth wide`() {
        val res = ACIFooting().designCombinedFooting(
            fcu = fcu, fy = fy,
            axialLoad1 = 200.0, axialLoad2 = 200.0,
            distanceBetweenColumns = 3000.0,
            soilBearingCapacity = 400.0,
            footingDepth = depth,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = 800.0, columnDepth = 400.0,
            col2Width = 800.0, col2Depth = 400.0
        )
        // 200 mm from the bearing area before this change: narrower than the column it carries.
        assertEquals(1350.0, res.requiredWidth, 1e-6)
        assertTrue(res.warnings.any { it.contains("set by the column, not by the bearing area") })
        assertTrue(res.warnings.any { it.contains("1315") })
    }

    @Test
    fun `sbc combined footing is at least the column plus the effective depth wide`() {
        val res = SBCFooting().designCombinedFooting(
            fcu = fcu, fy = fy,
            axialLoad1 = 200.0, axialLoad2 = 200.0,
            distanceBetweenColumns = 3000.0,
            soilBearingCapacity = 400.0,
            footingDepth = depth,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = 800.0, columnDepth = 400.0,
            col2Width = 800.0, col2Depth = 400.0
        )
        assertTrue(
            "width ${res.requiredWidth} mm is below the ${columnPlusDepth} mm floor",
            res.requiredWidth >= columnPlusDepth - 1e-6
        )
        assertEquals(0.0, res.requiredWidth % CombinedFootingPlanWidth.STEP_MM, 1e-6)
        assertTrue(res.warnings.any { it.contains("set by the column, not by the bearing area") })
    }

    @Test
    fun `ecp combined footing is at least the column plus the effective depth wide`() {
        // ECPFooting is the app's own combined entry point: it delegates to ECPCombinedFooting and maps its record,
        // so this also proves the note reaches the result the page reads.
        val res = ECPFooting().designCombinedFooting(
            fcu = fcu, fy = fy,
            axialLoad1 = 200.0, axialLoad2 = 200.0,
            distanceBetweenColumns = 3000.0,
            soilBearingCapacity = 400.0,
            footingDepth = depth,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = 800.0, columnDepth = 400.0,
            col2Width = 800.0, col2Depth = 400.0
        )
        assertTrue(
            "width ${res.requiredWidth} mm is below the ${columnPlusDepth} mm floor",
            res.requiredWidth >= columnPlusDepth - 1e-6
        )
        assertEquals(0.0, res.requiredWidth % CombinedFootingPlanWidth.STEP_MM, 1e-6)
        assertTrue(res.warnings.any { it.contains("set by the column, not by the bearing area") })
    }

    @Test
    fun `a footing the bearing area sizes wider than its column keeps the bearing width and adds no note`() {
        val res = ACIFooting().designCombinedFooting(
            fcu = fcu, fy = fy,
            axialLoad1 = 1200.0, axialLoad2 = 1200.0,
            distanceBetweenColumns = 4000.0,
            soilBearingCapacity = 200.0,
            footingDepth = depth,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = 400.0, columnDepth = 400.0,
            col2Width = 400.0, col2Depth = 400.0
        )
        // The column-plus-depth floor is 915 mm here; the bearing area asks for far more, so nothing moved.
        assertTrue(res.requiredWidth > columnPlusDepth)
        assertFalse(res.warnings.any { it.contains("set by the column, not by the bearing area") })
        assertTrue(res.soilPressure <= 200.0)
    }

    @Test
    fun `the width floor is the wider column plus the effective depth, rounded up to the sizing step`() {
        val governed = CombinedFootingPlanWidth.size(bearingWidthMm = 200.0, widestColumnMm = 800.0, effectiveDepthMm = 515.0)
        assertEquals(1350.0, governed.widthMm, 1e-6)
        assertEquals(1315.0, governed.columnPlusDepthMm, 1e-6)
        assertTrue(governed.governedByColumnPlusDepth)

        val bearing = CombinedFootingPlanWidth.size(bearingWidthMm = 2900.0, widestColumnMm = 400.0, effectiveDepthMm = 515.0)
        assertEquals(2900.0, bearing.widthMm, 1e-6)
        assertFalse(bearing.governedByColumnPlusDepth)
    }
}
