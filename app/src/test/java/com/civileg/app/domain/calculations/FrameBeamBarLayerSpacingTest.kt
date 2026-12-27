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
 * A beam's bar layer is laid out by the clause, not by a count cap.
 *
 * ECP 203-2025 7-3-3-1 item b asks a CLEAR distance between two adjacent bars in a layer: the
 * greater of the largest single-bar diameter, the equivalent bundle diameter and 1.5 x the nominal maximum
 * aggregate. This path has no aggregate input, so the design assumes 20 mm and says so on the result, which
 * makes the clear distance 1.5 x 20 = 30 mm for every bar size this path tries (12 to 25 mm).
 *
 * The width test is therefore a geometric precondition, not a cap on the count: n bars of diameter dia with
 * that clear distance need n x dia + (n - 1) x 30 <= b - 2 x cover. Nothing in the code limits how many bars a
 * layer may hold, so a wide section that holds nine gets nine; the old code refused anything above eight with
 * no clause behind it.
 *
 * The numbers below are the clause's arithmetic and the engine's own bar areas, not a reading of what the
 * engine currently returns: 25 mm bars carry 490.9 mm2 each, and the provided area must be exactly the count
 * times that area.
 */
class FrameBeamBarLayerSpacingTest {

    private val bar25Area = 490.9

    private fun beam(width: Double): FrameMember = FrameMember(
        id = 7, nodeI = 1, nodeJ = 2,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam,
        concreteSection = ConcreteSectionProps(width = width, depth = 700.0, fcu = 30.0, fy = 400.0, cover = 40.0),
        name = "B7"
    )

    /** A moment that needs ten 25 mm bars: more than the old count cap allowed, and inside the width the clause leaves. */
    private fun forces(): MemberEndForces = MemberEndForces(memberId = 7, mi_z = 900.0, mj_z = -900.0, fi_y = 300.0)

    @Test
    fun `a wide section issues the nine or more bars the clause's clear distance allows`() {
        val r = ConcreteFrameDesign.designSingleMember(beam(700.0), forces(), null, DesignCode.ECP)
        // 700 - 2 x 40 = 620 mm of width inside the cover. Ten 25 mm bars need 10 x 25 + 9 x 30 = 520 mm of it,
        // so ten fit with 100 mm to spare and the layer is not what limits this section. The old code refused any
        // count above eight, so this section issued nothing at all.
        assertTrue("ten 25 mm bars need 520 mm of the 620 mm inside the cover", 10 * 25.0 + 9 * 30.0 <= 700.0 - 2 * 40.0)
        assertTrue("the section must issue a layout, and more than eight bars: ${r.numBarsBot}", r.numBarsBot >= 9)
        assertEquals("the count the layer holds", 10, r.numBarsBot)
        assertEquals("the provided area is the count times the bar area", r.numBarsBot * bar25Area, r.asBot, 1e-6)
        assertEquals("the bar size the layer is laid out in", 25.0, r.barDia, 1e-6)
    }

    @Test
    fun `the result states the clause and the aggregate it assumed`() {
        val notes = ConcreteFrameDesign.designSingleMember(beam(700.0), forces(), null, DesignCode.ECP).codeNotes.joinToString(" | ")
        assertTrue("the clear distance cites its clause: $notes", notes.contains("7-3-3-1"))
        assertTrue("the assumed aggregate is printed where the spacing is: $notes",
            notes.contains("20 mm nominal maximum aggregate assumed"))
    }

    @Test
    fun `a section that cannot hold the steel still refuses`() {
        // 250 - 2 x 40 = 170 mm inside the cover. Nine 25 mm bars need 465 mm, and the smaller sizes need more
        // bars than 170 mm holds at the same clear distance, so this section has no one-layer arrangement and the
        // refusal path is the one that must answer.
        val r = ConcreteFrameDesign.designSingleMember(beam(250.0), forces(), null, DesignCode.ECP)
        assertEquals("no layout is issued", 0.0, r.asBot, 1e-6)
        assertEquals("and no count is issued", 0, r.numBarsBot)
        assertTrue("the refusal names the reason: ${r.warnings}", r.warnings.any { it.contains("No arrangement") })
    }
}
