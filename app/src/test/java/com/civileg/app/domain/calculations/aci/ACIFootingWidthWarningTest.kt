// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan width of an ACI combined footing is set by the bearing area, and the result says when that width is
 * narrower than the column plus the effective depth, because then the punching section at d/2 (ACI 318M-14 22.6.4.1)
 * falls outside the footing on both sides and the punching row the engine prints is not the section the footing has.
 *
 * The width is not widened to make that go away. Column plus effective depth is not a code value in ACI 318, ECP 203
 * or SBC 304, and a footing resized past its bearing check would be a different footing from the one the hand checks
 * describe.
 */
class ACIFootingWidthWarningTest {

    private fun design(axial1: Double, axial2: Double, columnWidth: Double, col2Width: Double, depth: Double = 600.0) =
        ACIFooting().designCombinedFooting(
            fcu = 30.0, fy = 420.0,
            axialLoad1 = axial1, axialLoad2 = axial2,
            distanceBetweenColumns = 3000.0,
            soilBearingCapacity = 400.0,
            footingDepth = depth,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = columnWidth, columnDepth = 400.0,
            col2Width = col2Width, col2Depth = 400.0
        , axial1 / 1.4, axial2 / 1.4)

    @Test
    fun `a width the bearing area sets below the column plus the effective depth is reported, not widened`() {
        // Two 200 kN columns on 400 kPa: the bearing area asks for about 200 mm of width for an 800 mm column.
        val res = design(200.0, 200.0, 800.0, 800.0)
        // d = 600 - 75 - 10 = 515, so the column plus the effective depth is 1315 and the section sits 257 mm out.
        assertTrue("the width stays what bearing asks for", res.requiredWidth < 800.0)
        val note = res.warnings.firstOrNull { it.contains("less than the column plus the effective depth") }
        assertTrue("no width warning in ${res.warnings}", note != null)
        assertTrue(note!!.contains("1315"))
        assertTrue(note.contains("d/2 = 258"))
    }

    @Test
    fun `a footing the bearing area sizes wider than its column carries no such warning`() {
        val res = design(1200.0, 1200.0, 400.0, 400.0)
        assertEquals(0, res.warnings.count { it.contains("less than the column plus the effective depth") })
    }
}
