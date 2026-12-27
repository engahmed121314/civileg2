// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.beam.LinkSteelType
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 4-2-2-1-6 item أ: the minimum web steel is 0.4/fy, not less than 0.15 per cent for mild steel and 0.10 per
 * cent for high-strength ribbed steel. Both branches are pinned at literal products of the width, and the low-grade
 * case is pinned on both sides of the declaration so that an edit which drops the 0.4/fy term fails rather than
 * passes.
 */
class BeamShearMinimumFloorTest {

    private fun floor(fy: Double = 420.0, type: LinkSteelType = LinkSteelType.NOT_ENTERED): Double =
        BeamShearCodeReview.review(
            DesignCode.ECP, fcu = 30.0, fy = fy, width = 300.0, depth = 500.0, effectiveDepth = 450.0,
            demandKn = 126.75, diameterMm = 10.0, legs = 2, spacingMm = 200.0,
            linkSteelType = type
        ).checks.first { it.name == "Web steel per unit length" }.limit

    @Test
    fun `declared high-grade links take the 0_10 per cent floor`() {
        assertEquals(0.0010 * 300.0, floor(type = LinkSteelType.HIGH_GRADE_DEFORMED), 1e-6)
    }

    @Test
    fun `undeclared links keep the 0_15 per cent floor`() {
        assertEquals(0.0015 * 300.0, floor(type = LinkSteelType.MILD_PLAIN), 1e-6)
        // The undeclared type keeps the same floor as declared plain steel, and differs in what it says about it.
        assertEquals(0.0015 * 300.0, floor(type = LinkSteelType.NOT_ENTERED), 1e-6)
    }

    @Test
    fun `the 0_4 over fy term still governs at fy 240 on both sides of the declaration`() {
        // 0.4/240 = 0.001667 x 300 = 0.500 mm2/mm, above both table floors, so the table is a floor and not the rule.
        assertEquals(0.50, floor(fy = 240.0, type = LinkSteelType.HIGH_GRADE_DEFORMED), 1e-6)
        assertEquals(0.50, floor(fy = 240.0, type = LinkSteelType.MILD_PLAIN), 1e-6)
    }
}
