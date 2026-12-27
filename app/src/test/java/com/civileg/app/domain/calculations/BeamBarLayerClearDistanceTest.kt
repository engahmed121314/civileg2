// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The clear distance between two adjacent bars in one layer is ECP 203 7-3-3-1 item b, and this pins it to
 * max(bar diameter, 1.5 x the nominal maximum aggregate) - 30 mm at the 20 mm aggregate this path assumes.
 *
 * The clause prints three gaps, and the two figures in the same chapter say which pair each one measures. For single
 * bars, figure 7-2-(a) puts b on every horizontal gap between adjacent bars along a face, a on the vertical gap
 * between the corner bar and the bar above it, and c on the cover. For bundles, figure 7-2-(b) puts a between two
 * bundles and b between bundle rows. A beam layer is single bars in one row, so b is its bar-to-bar distance; a is a
 * gap between layers and c is the cover the design already uses. Neither a nor c applies to this case, and this test
 * does not use them.
 *
 * Honest limit of that reading: in figure 7-2-(a) the rotated vertical labels are small in the copy held, and which of
 * a and b sits on the middle vertical gap between two single bars is not certain at that resolution. It does not
 * change this case - both readings keep b on the horizontal gaps, which is what a beam layer is.
 *
 * The two cases below bracket the distance from both sides on one 700 x 700 section, 40 mm cover, so 620 mm of width
 * inside the cover:
 *  - eleven 25 mm bars need 11 x 25 + 10 x 30 = 575 mm at 30 mm clear and would need 625 mm at 35 mm clear, so a
 *    moment that needs eleven bars is issued only if the distance is 30 mm or less;
 *  - twelve 25 mm bars need 12 x 25 + 11 x 30 = 630 mm at 30 mm clear and would need 575 mm at the old flat 25 mm,
 *    so a moment that needs twelve is refused only if the distance is more than 25 mm.
 * Together they leave 30 mm as the only value that passes both, which is 1.5 x the 20 mm aggregate.
 */
class BeamBarLayerClearDistanceTest {

    private fun beam(): FrameMember = FrameMember(
        id = 9, nodeI = 1, nodeJ = 2,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam,
        concreteSection = ConcreteSectionProps(width = 700.0, depth = 700.0, fcu = 30.0, fy = 400.0, cover = 40.0),
        name = "B9"
    )

    private fun design(momentKnM: Double) = ConcreteFrameDesign.designSingleMember(
        beam(), MemberEndForces(memberId = 9, mi_z = momentKnM, mj_z = -momentKnM, fi_y = 300.0), null, DesignCode.ECP
    )

    @Test
    fun `eleven bars are issued, so the clear distance is not more than 30 mm`() {
        val r = design(1020.0)
        assertEquals("the layer is 25 mm bars", 25.0, r.barDia, 0.0)
        assertEquals("eleven of them", 11, r.numBarsBot)
        assertEquals("provided area is the count times 490.9", 11 * 490.9, r.asBot, 1e-6)
        // 11 x 25 + 10 x 35 = 625 > 620: at a 35 mm clear distance this section would have refused instead.
        assertTrue("eleven bars at a 35 mm clear distance do not fit the 620 mm", 11 * 25.0 + 10 * 35.0 > 620.0)
    }

    @Test
    fun `twelve bars are refused, so the clear distance is more than 25 mm`() {
        val r = design(1040.0)
        assertEquals("no layout is issued", 0.0, r.asBot, 1e-6)
        assertEquals("and no count", 0, r.numBarsBot)
        // 12 x 25 + 11 x 25 = 575 <= 620: at the old flat 25 mm this section would have issued twelve bars.
        assertTrue("twelve bars at a 25 mm clear distance would fit the 620 mm", 12 * 25.0 + 11 * 25.0 <= 620.0)
        assertTrue("the refusal names its reason: ${r.warnings}", r.warnings.any { it.contains("No arrangement") })
    }
}
