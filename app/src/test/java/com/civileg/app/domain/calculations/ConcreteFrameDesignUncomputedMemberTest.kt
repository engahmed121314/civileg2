package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A member nothing was computed for is not a member that passed.
 *
 * The beam route reads its three forces through envelope -> diagram -> end forces, and that chain ends in 0.0, so a member
 * with no envelope, no diagram and no forces used to be designed against M = 0, V = 0, N = 0: minimum steel, utilisations
 * of 0.0, and 0.0 <= 1.0 twice, which the card printed as a pass.
 *
 * The guard has to be on this member's forces and not on the force list being empty: the list being non-empty is exactly
 * what made the case invisible, so the third test below is the one that pins it.
 */
class ConcreteFrameDesignUncomputedMemberTest {

    private val design = ConcreteFrameDesign()

    private fun beam(id: Int) = FrameMember(
        id = id,
        nodeI = 1,
        nodeJ = 2,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam,
        concreteSection = ConcreteSectionProps(width = 250.0, depth = 500.0, fcu = 25.0, fy = 400.0, cover = 50.0),
        name = "B$id"
    )

    private fun forces(id: Int) = MemberEndForces(memberId = id, mi_z = 150.0, mj_z = -120.0, fi_y = 200.0)

    @Test
    fun `a member with no forces gets no verdict and says why`() {
        val r = design.designSingleMember(beam(1), null, null, DesignCode.ECP, null)
        assertFalse("a member designed at M = V = N = 0 was reported safe", r.isSafe)
        assertFalse("nothing was computed, so nothing may be reported as assessed", r.assessed)
        assertNotNull("the card has to say why there is no result", r.reason)
        assertTrue(r.reason!!, r.reason!!.contains("no forces"))
    }

    @Test
    fun `the same member with its forces is assessed and carries a number`() {
        val r = design.designSingleMember(beam(1), forces(1), null, DesignCode.ECP, null)
        assertTrue(r.assessed)
        assertNull(r.reason)
        assertTrue("the design did not read the member's own moment", r.maxMoment > 0.0)
    }

    @Test
    fun `a full force list for another member does not rescue this one`() {
        val results = design.designAllConcreteMembers(
            members = listOf(beam(1), beam(2)),
            memberForces = listOf(forces(2)),
            memberDiagrams = emptyList(),
            code = DesignCode.ECP
        )
        val one = results.first { it.memberId == 1 }
        val two = results.first { it.memberId == 2 }
        assertFalse("member 1 had no forces of its own but still printed a verdict", one.isSafe)
        assertFalse(one.assessed)
        assertTrue("member 2 does have forces and must still be designed", two.assessed)
        assertTrue(two.maxMoment > 0.0)
    }
}
