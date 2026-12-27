// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 chapter 18 member limits. Every expected number is read off the clause, not off the object:
 * 18.6.2.1 (ln >= 4d, bw >= lesser of 0.3h and 250 mm, projection <= lesser of c2 and 0.75c1),
 * 18.7.2.1 (shortest side >= 300 mm, shortest/perpendicular >= 0.4), 18.7.4.1 (0.01 to 0.06 Ag).
 */
class SbcCh18MemberLimitsTest {

    // Coordinates are metres: FrameMember.getLength returns metres, and the engine converts to mm before comparing.
    private fun node(id: Int, x: Double, y: Double) = FrameNode(id, x, y)
    private fun column(id: Int, ni: Int, nj: Int, b: Double, h: Double) = FrameMember(
        id = id, nodeI = ni, nodeJ = nj, materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Column, concreteSection = ConcreteSectionProps(b, h)
    )
    private fun beam(id: Int, ni: Int, nj: Int, b: Double, h: Double) = FrameMember(
        id = id, nodeI = ni, nodeJ = nj, materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam, concreteSection = ConcreteSectionProps(b, h)
    )
    private fun design(memberId: Int, columnSteel: Double) = ConcreteMemberDesignResult(
        memberId = memberId, memberName = "C$memberId", memberType = FrameMemberType.Column,
        section = ConcreteSectionProps(400.0, 400.0), maxMoment = 0.0, maxShear = 0.0, axialForce = 0.0,
        column = FrameColumnDesign(memberId = memberId, asProvidedMm2 = columnSteel)
    )

    @Test
    fun `a frame outside the SFRS is not checked and says which clause that comes from`() {
        val r = SbcCh18MemberLimits.check(
            nodes = listOf(node(1, 0.0, 0.0), node(2, 0.0, 3.0)),
            members = listOf(column(1, 1, 2, 400.0, 400.0)),
            designs = listOf(design(1, 2400.0)),
            isPartOfSfrs = false, seismicSystemCode = "C4"
        )
        assertFalse(r.assessed)
        assertTrue(r.rows.isEmpty())
        assertTrue(r.reason.contains("18.7.1.1"))
    }

    @Test
    fun `an SFRS frame that is not a special moment frame is not checked and names the system`() {
        val r = SbcCh18MemberLimits.check(
            nodes = listOf(node(1, 0.0, 0.0), node(2, 0.0, 3.0)),
            members = listOf(column(1, 1, 2, 400.0, 400.0)),
            designs = listOf(design(1, 2400.0)),
            isPartOfSfrs = true, seismicSystemCode = "C5"
        )
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("C5"))
        assertTrue(r.reason.contains("C4"))
    }

    @Test
    fun `a compliant 400 square column with 1_5 percent steel passes every column limit`() {
        val r = SbcCh18MemberLimits.check(
            nodes = listOf(node(1, 0.0, 0.0), node(2, 0.0, 3.0)),
            members = listOf(column(1, 1, 2, 400.0, 400.0)),
            designs = listOf(design(1, 2400.0)),
            isPartOfSfrs = true, seismicSystemCode = "C4"
        )
        assertTrue(r.assessed)
        assertEquals(4, r.rows.size)
        assertTrue(r.allPass)
        // 2400 / 160000 = 0.015
        assertEquals(0.015, r.rows.first { it.clause == "18.7.4.1" && it.atLeast }.value, 1e-9)
    }

    @Test
    fun `a frame with no concrete member is not checked and says there is nothing to check`() {
        val nodes = listOf(node(1, 0.0, 0.0), node(2, 0.0, 3.0))
        val members = listOf(
            FrameMember(
                id = 1, nodeI = 1, nodeJ = 2, materialType = FrameMaterialType.Steel,
                memberType = FrameMemberType.Column
            )
        )
        val r = SbcCh18MemberLimits.check(nodes, members, emptyList(), isPartOfSfrs = true, seismicSystemCode = "C4")
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("no concrete beam or column"))
        assertTrue(r.rows.isEmpty())
    }

    @Test
    fun `a 250 by 700 column fails the 300 mm limit and the 0_4 ratio`() {
        val r = SbcCh18MemberLimits.check(
            nodes = listOf(node(1, 0.0, 0.0), node(2, 0.0, 3.0)),
            members = listOf(column(1, 1, 2, 250.0, 700.0)),
            designs = listOf(design(1, 2400.0)),
            isPartOfSfrs = true, seismicSystemCode = "C4"
        )
        val shortSide = r.rows.first { it.clause == "18.7.2.1(a)" }
        assertEquals(250.0, shortSide.value, 1e-9)
        assertFalse(shortSide.passes)
        val ratio = r.rows.first { it.clause == "18.7.2.1(b)" }
        assertEquals(250.0 / 700.0, ratio.value, 1e-9)
        assertFalse(ratio.passes)
        assertFalse(r.allPass)
    }

    @Test
    fun `a column with no designed steel reports the steel limit as not formed rather than as a pass`() {
        val r = SbcCh18MemberLimits.check(
            nodes = listOf(node(1, 0.0, 0.0), node(2, 0.0, 3.0)),
            members = listOf(column(1, 1, 2, 400.0, 400.0)),
            designs = emptyList(),
            isPartOfSfrs = true, seismicSystemCode = "C4"
        )
        assertTrue(r.assessed)
        assertEquals(1, r.notFormed.size)
        assertTrue(r.notFormed.first().item.contains("18.7.4.1"))
        assertFalse(r.allPass)
    }

    @Test
    fun `a 150 mm wide beam fails the width limit of the lesser of 0_3h and 250`() {
        // h = 600 -> 0.3h = 180, so 180 governs; 150 is below it.
        val nodes = listOf(node(1, 0.0, 0.0), node(2, 5.0, 0.0), node(3, 0.0, 3.0), node(4, 5.0, 3.0))
        val members = listOf(
            beam(2, 1, 2, 150.0, 600.0),
            column(3, 1, 3, 400.0, 400.0),
            column(4, 2, 4, 400.0, 400.0)
        )
        val r = SbcCh18MemberLimits.check(nodes, members, emptyList(), isPartOfSfrs = true, seismicSystemCode = "C4")
        val width = r.rows.first { it.memberId == 2 && it.clause == "18.6.2.1(b)" }
        assertEquals(180.0, width.limit, 1e-9)
        assertEquals(150.0, width.value, 1e-9)
        assertFalse(width.passes)
    }

    @Test
    fun `a beam whose width projects 300 mm past a 300 mm column fails the projection limit`() {
        // c1 = c2 = 300: limit = min(300, 0.75*300 = 225) = 225; projection = (900 - 300)/2 = 300.
        val nodes = listOf(node(1, 0.0, 0.0), node(2, 5.0, 0.0), node(3, 0.0, 3.0), node(4, 5.0, 3.0))
        val members = listOf(
            beam(2, 1, 2, 900.0, 600.0),
            column(3, 1, 3, 300.0, 300.0),
            column(4, 2, 4, 300.0, 300.0)
        )
        val r = SbcCh18MemberLimits.check(nodes, members, emptyList(), isPartOfSfrs = true, seismicSystemCode = "C4")
        val proj = r.rows.first { it.memberId == 2 && it.clause == "18.6.2.1(c)" }
        assertEquals(300.0, proj.value, 1e-9)
        assertEquals(225.0, proj.limit, 1e-9)
        assertFalse(proj.passes)
    }

    @Test
    fun `a clear span below four times the effective depth fails`() {
        // 1000 mm span between 400 columns -> clear span 600; d = 600 - 50 - 10 = 540 -> 4d = 2160.
        val nodes = listOf(node(1, 0.0, 0.0), node(2, 1.0, 0.0), node(3, 0.0, 3.0), node(4, 1.0, 3.0))
        val members = listOf(
            beam(2, 1, 2, 300.0, 600.0),
            column(3, 1, 3, 400.0, 400.0),
            column(4, 2, 4, 400.0, 400.0)
        )
        val r = SbcCh18MemberLimits.check(nodes, members, emptyList(), isPartOfSfrs = true, seismicSystemCode = "C4")
        val span = r.rows.first { it.memberId == 2 && it.clause == "18.6.2.1(a)" }
        assertEquals(600.0, span.value, 1e-6)
        assertEquals(2160.0, span.limit, 1e-6)
        assertFalse(span.passes)
    }
}
