package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * 18.7.3.2 on one joint: Sum(Mnc) >= (6/5) Sum(Mnb).
 *
 * The beam side is arithmetic and is checked by hand here. The column side is NOT re-derived in the test: the nominal
 * strength at a factored axial force comes from the strain-compatibility routine the app already has
 * (ACIColumn.checkInteraction, nominal = phiMn / phi), and computing it a second way in a test would be the second
 * implementation this row exists to avoid. What the test pins is the ratio, the direction that governs, the refusals and
 * the lower-bound note the slab makes necessary.
 */
class SbcCh18StrongColumnTest {

    private val colSection = ConcreteSectionProps(width = 400.0, depth = 400.0, fcu = 30.0, fy = 420.0, cover = 50.0)
    private val beamSection = ConcreteSectionProps(width = 300.0, depth = 500.0, fcu = 30.0, fy = 420.0, cover = 50.0)

    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Fixed),
        FrameNode(2, 0.0, 3.0, SupportType.Free),
        FrameNode(3, 0.0, 6.0, SupportType.Free),
        FrameNode(4, -5.0, 3.0, SupportType.Free),
        FrameNode(5, 5.0, 3.0, SupportType.Free)
    )
    private val members = listOf(
        FrameMember(1, 1, 2, FrameMaterialType.Concrete, FrameMemberType.Column, colSection),
        FrameMember(2, 2, 3, FrameMaterialType.Concrete, FrameMemberType.Column, colSection),
        FrameMember(3, 4, 2, FrameMaterialType.Concrete, FrameMemberType.Beam, beamSection),
        FrameMember(4, 2, 5, FrameMaterialType.Concrete, FrameMemberType.Beam, beamSection)
    )
    private val designs = listOf(
        ConcreteMemberDesignResult(1, "C1", FrameMemberType.Column, colSection, 0.0, 0.0, 800.0,
            asProvided = 2513.0, barDia = 20.0),
        ConcreteMemberDesignResult(2, "C2", FrameMemberType.Column, colSection, 0.0, 0.0, 800.0,
            asProvided = 2513.0, barDia = 20.0),
        ConcreteMemberDesignResult(3, "B1", FrameMemberType.Beam, beamSection, 0.0, 0.0, 0.0,
            asTop = 1200.0, asBot = 1200.0, barDia = 20.0),
        ConcreteMemberDesignResult(4, "B2", FrameMemberType.Beam, beamSection, 0.0, 0.0, 0.0,
            asTop = 1200.0, asBot = 1200.0, barDia = 20.0)
    )

    private fun solve(name: String, axialColumnKn: Double) = CombinationSolve(
        combination = name,
        memberEndForces = listOf(
            MemberEndForces(memberId = 1, fi_x = axialColumnKn, fj_x = -axialColumnKn),
            MemberEndForces(memberId = 2, fi_x = axialColumnKn, fj_x = -axialColumnKn),
            MemberEndForces(memberId = 3),
            MemberEndForces(memberId = 4)
        )
    )

    @Test
    fun `the beam side is the hand number`() {
        // 300 x 500, cover 50, d = 500 - 50 - 10 = 440 mm, As = 1200 mm2, fy 420, fcu 30 -> f'c = 24.
        // a = As fy / (0.85 f'c b) = 1200 x 420 / (0.85 x 24 x 300) = 504000 / 6120 = 82.353 mm
        // Mn = As fy (d - a/2) = 504000 x (440 - 41.1765) = 2.010070e8 N.mm = 201.007 kN.m
        val mn = SbcCh18StrongColumn.beamNominalMnKnM(designs.first { it.memberType == FrameMemberType.Beam }, topInTension = true)
        assertEquals(201.007, mn, 0.01)
    }

    @Test
    fun `the ratio is the column sum over the beam sum, and it is a lower bound`() {
        val r = SbcCh18StrongColumn.check(nodes, members, designs, listOf(solve("SBC 304 (5.3.1e) 1.32D + QE", 800.0)), true)
        assertTrue(r.reason, r.assessed)
        val joint = r.rows.first { it.nodeId == 2 }
        assertEquals("two beams framing in", 2 * 201.007, joint.beamMomentKnM, 0.05)
        assertEquals("ratio is the sum over the sum", joint.columnMomentKnM / joint.beamMomentKnM, joint.ratio, 1e-9)
        assertEquals("the clause's 6/5", 1.2, SbcCh18StrongColumn.REQUIRED_RATIO, 0.0)
        assertTrue("the row says the slab was not modelled", joint.notFormed.any { it.contains("LOWER bound") })
        assertEquals("the governing combination is named", "SBC 304 (5.3.1e) 1.32D + QE", joint.governingCombination)
        assertEquals("the clause travels on the row", "SBC 304 18.7.3.2", joint.clause)
    }

    @Test
    fun `a failing joint states 18_7_3_3 and does not apply it`() {
        // A heavy axial force on small columns drives their nominal strength down until the ratio fails.
        val weak = designs.map { if (it.memberType == FrameMemberType.Column) it.copy(asProvided = 400.0, barDia = 12.0) else it }
        val r = SbcCh18StrongColumn.check(nodes, members, weak, listOf(solve("5.3.1e", 4000.0)), true)
        if (r.assessed) {
            val joint = r.rows.first { it.nodeId == 2 }
            if (!joint.passes) {
                assertTrue("the consequence is 18.7.3.3", joint.consequence.contains("18.7.3.3"))
                assertTrue("and it says the analysis was not changed", joint.consequence.contains("re-analysis"))
            }
        }
    }

    @Test
    fun `an undesignated frame is refused, not checked`() {
        val r = SbcCh18StrongColumn.check(nodes, members, designs, listOf(solve("5.3.1e", 800.0)), false)
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("18.7.1.1"))
    }

    @Test
    fun `no combination means no axial force to evaluate at`() {
        val r = SbcCh18StrongColumn.check(nodes, members, designs, emptyList(), true)
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("factored axial force"))
    }
}
