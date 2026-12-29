package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A member typed Brace is refused, not designed as a beam.
 *
 * The route sent every non-Column member down the beam design, so a diagonal got a flexural steel area and a
 * moment-and-shear verdict - a "safe" about the two actions a brace does not govern by, while its axial force was
 * carried to the result and used by nothing. What a brace needs is a slenderness ratio about its own axis, a
 * compression capacity at its effective length, and a connection assumption; the model carries the member's two ends
 * and nothing about the restraint at them, so the effective length has no source and a capacity built on a guessed one
 * would print.
 *
 * These cases pin the absence rather than the prose: no verdict, no steel, no ratios, and a sentence that is there.
 */
class ConcreteFrameDesignBraceRefusalTest {

    private fun brace(id: Int = 3) = FrameMember(
        id = id,
        nodeI = 1,
        nodeJ = 4,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Brace,
        concreteSection = ConcreteSectionProps(width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0, cover = 50.0),
        name = "BR$id"
    )

    private fun forces(id: Int = 3) = MemberEndForces(memberId = id, mi_z = 40.0, mj_z = -35.0, fi_x = -600.0, fi_y = 25.0)

    private fun designOne(member: FrameMember) = ConcreteFrameDesign.designAllConcreteMembers(
        members = listOf(member),
        memberForces = listOf(forces(member.id)),
        memberDiagrams = emptyList(),
        code = DesignCode.ECP
    ).single()

    @Test
    fun `a brace comes back not designed, with no steel and no verdict`() {
        val r = designOne(brace())
        assertNotNull("the member says why it was not designed: ${r.notDesignedReason}", r.notDesignedReason)
        assertTrue("and the sentence is not blank", r.notDesignedReason!!.isNotBlank())
        assertTrue("no verdict is fabricated", !r.isSafe)
        assertEquals("no flexural steel is sized", 0.0, r.asRequired, 0.0)
        assertEquals("and none is provided", 0.0, r.asProvided, 0.0)
        assertEquals("no bars are chosen", 0.0, r.barDia, 0.0)
        assertEquals("no stirrups are chosen", 0.0, r.stirrupDia, 0.0)
        assertEquals("no moment ratio is formed", 0.0, r.momentUtilization, 0.0)
        assertEquals("no shear ratio is formed", 0.0, r.shearUtilization, 0.0)
    }

    @Test
    fun `the sentence names the three things this app does not form`() {
        val reason = designOne(brace()).notDesignedReason!!
        // Pinned as three facts, not as prose: the three things a brace check needs are named, in the order they are
        // missing, and the sentence is a refusal rather than a promise.
        assertTrue("names the slenderness ratio: $reason", reason.contains("slenderness ratio", ignoreCase = true))
        assertTrue("names the compression capacity: $reason", reason.contains("compression capacity", ignoreCase = true))
        assertTrue("names the connection assumption: $reason", reason.contains("connection assumption", ignoreCase = true))
        assertTrue("and refuses rather than promising: $reason", reason.contains("not designed here", ignoreCase = true))
        // Both halves present, and no more than that: a half that goes missing when someone rewrites the note is the
        // failure this catches. It does not judge the Arabic - that is a reading - and it does not count clauses.
        assertTrue("the sentence carries its Arabic half too: $reason",
            reason.any { it in '\u0600'..'\u06FF' })
    }

    @Test
    fun `a beam on the same frame still takes the beam route`() {
        val beam = FrameMember(
            id = 4, nodeI = 1, nodeJ = 2,
            materialType = FrameMaterialType.Concrete,
            memberType = FrameMemberType.Beam,
            concreteSection = ConcreteSectionProps(width = 250.0, depth = 500.0, fcu = 25.0, fy = 400.0, cover = 50.0),
            name = "B4"
        )
        val r = ConcreteFrameDesign.designAllConcreteMembers(
            members = listOf(beam),
            memberForces = listOf(MemberEndForces(memberId = 4, mi_z = 150.0, mj_z = -120.0, fi_y = 200.0)),
            memberDiagrams = emptyList(),
            code = DesignCode.ECP
        ).single()
        assertNull("a beam is designed, not refused", r.notDesignedReason)
        assertTrue("and it is sized", r.asRequired > 0.0)
    }
}
