package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand numbers for the joint shear check of SBC 304 18.8.4.
 *
 * The frame is one joint with the steel and the column shear stated outright, so every expected value below is
 * derived from the clause and not from the engine:
 *  - fcu 30 gives f'c = 0.8 x 30 = 24 MPa, sqrt = 4.898979485566356.
 *  - A 400 x 400 column gives Aj = 160000 mm2; a 400 x 600 column gives 240000 mm2.
 *  - Vn = k sqrt(f'c) Aj with k = 1.7 / 1.2 / 1.0, and the design strength is 0.85 Vn (21.2.4.3).
 *  - The demand is 1.25 fy times the beam steel, less the column shear at the joint.
 */
class SbcCh18JointShearTest {

    private val sqrtFc24 = 4.898979485566356

    private fun column(memberId: Int, nodeI: Int, nodeJ: Int, width: Double, depth: Double, fcu: Double = 30.0) =
        FrameMember(
            id = memberId, nodeI = nodeI, nodeJ = nodeJ,
            materialType = FrameMaterialType.Concrete, memberType = FrameMemberType.Column,
            concreteSection = ConcreteSectionProps(width, depth, fcu, 420.0, 40.0)
        )

    private fun beam(memberId: Int, nodeI: Int, nodeJ: Int, width: Double = 300.0, depth: Double = 500.0) =
        FrameMember(
            id = memberId, nodeI = nodeI, nodeJ = nodeJ,
            materialType = FrameMaterialType.Concrete, memberType = FrameMemberType.Beam,
            concreteSection = ConcreteSectionProps(width, depth, 30.0, 420.0, 40.0)
        )

    private fun design(member: FrameMember, asTop: Double, asBot: Double): ConcreteMemberDesignResult {
        val s = member.concreteSection!!
        return ConcreteMemberDesignResult(
            memberId = member.id, memberName = "M${member.id}", memberType = member.memberType,
            section = s, maxMoment = 0.0, maxShear = 0.0, axialForce = 0.0,
            asTop = asTop, asBot = asBot
        )
    }

    /** A joint at node 2 with the column below it, two in-plane beams, and a column shear of [columnShearKn] at node 2. */
    private fun frame(
        columnWidth: Double = 400.0,
        columnDepth: Double = 400.0,
        beamWidth: Double = 300.0,
        asTop: Double = 800.0,
        asBot: Double = 800.0,
        columnShearKn: Double = 60.0,
        beamCount: Int = 2
    ): Pair<List<FrameNode>, List<FrameMember>> {
        val nodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed),
            FrameNode(2, 0.0, 3000.0),
            FrameNode(3, -3000.0, 3000.0),
            FrameNode(4, 3000.0, 3000.0)
        )
        val members = mutableListOf(column(1, 1, 2, columnWidth, columnDepth))
        members += beam(2, 3, 2, beamWidth)
        if (beamCount >= 2) members += beam(3, 2, 4, beamWidth)
        return nodes to members
    }

    private fun designsOf(members: List<FrameMember>, asTop: Double, asBot: Double): List<ConcreteMemberDesignResult> =
        members.map { m -> if (m.memberType == FrameMemberType.Column) design(m, 2000.0, 2000.0) else design(m, asTop, asBot) }

    private fun solve(columnId: Int, shearAtJ: Double, name: String = "1.4D+1.0E"): CombinationSolve =
        CombinationSolve(
            combination = name,
            memberEndForces = listOf(MemberEndForces(memberId = columnId, fi_x = 500.0, fi_y = shearAtJ, fj_x = 500.0, fj_y = shearAtJ))
        )

    @Test
    fun fourFaces_confinedByBothInPlaneBeamsAndTwoTransverse_matchesHandCalc() {
        val (nodes, members) = frame()
        val designs = designsOf(members, 800.0, 800.0)
        // Beam width 300 >= 0.75 x 400 = 300, so both in-plane faces are confined. A 300 wide transverse beam is
        // >= 0.75 x 400, so the other two faces are too: four faces, k = 1.7.
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designs,
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true,
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 2, widthMm = 300.0))
        )
        assertTrue(r.assessed)
        val row = r.rows.single { it.nodeId == 2 }
        assertEquals(4, row.confinedSides)
        assertEquals(1.7, row.strengthFactor, 1e-9)
        assertEquals(160000.0, row.jointAreaMm2, 1e-9)
        assertEquals(1.7 * sqrtFc24 * 160000.0 / 1000.0, row.nominalStrengthKn, 0.001)
        assertEquals(0.85 * 1.7 * sqrtFc24 * 160000.0 / 1000.0, row.capacityKn, 0.001)
        // Demand: 1.25 x 420 x (800 + 800) / 1000 = 840 kN, less the 60 kN column shear.
        assertEquals(780.0, row.demandKn, 0.001)
        assertEquals(1600.0, row.beamSteelMm2, 1e-9)
        assertEquals(780.0 / (0.85 * 1.7 * sqrtFc24 * 160000.0 / 1000.0), row.utilization, 1e-9)
        assertTrue(row.passes)
        assertEquals("1.4D+1.0E", row.governingCombination)
    }

    @Test
    fun threeFaces_usesTheLowerFactorAndStillPassesBarely() {
        val (nodes, members) = frame()
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 800.0, 800.0),
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true,
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 1, widthMm = 300.0))
        )
        val row = r.rows.single { it.nodeId == 2 }
        assertEquals(3, row.confinedSides)
        assertEquals(1.2, row.strengthFactor, 1e-9)
        assertEquals(0.85 * 1.2 * sqrtFc24 * 160000.0 / 1000.0, row.capacityKn, 0.001)
        assertEquals(0.9755933411820257, row.utilization, 1e-9)
        assertTrue(row.passes)
    }

    @Test
    fun noFaceConfined_fallsToTheOtherCaseAndFails() {
        // Beams 200 wide are below 0.75 x 400, and a 200 wide transverse beam is below 0.75 x 400 too.
        val (nodes, members) = frame(beamWidth = 200.0)
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 800.0, 800.0),
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true,
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 1, widthMm = 200.0))
        )
        val row = r.rows.single { it.nodeId == 2 }
        assertEquals(0, row.confinedSides)
        assertEquals(1.0, row.strengthFactor, 1e-9)
        assertEquals(0.85 * 1.0 * sqrtFc24 * 160000.0 / 1000.0, row.capacityKn, 0.001)
        assertEquals(1.1707120094184307, row.utilization, 1e-9)
        assertFalse(row.passes)
        assertTrue(row.consequence.contains("18.8.4"))
        assertTrue(row.consequence.contains("does not raise this strength"))
    }

    @Test
    fun rectangularColumn_jointAreaIsWidthTimesDepth() {
        val (nodes, members) = frame(columnWidth = 400.0, columnDepth = 600.0)
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 800.0, 800.0),
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true,
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 2, widthMm = 450.0))
        )
        val row = r.rows.single { it.nodeId == 2 }
        assertEquals(240000.0, row.jointAreaMm2, 1e-9)
        assertEquals(4, row.confinedSides)
        assertEquals(0.85 * 1.7 * sqrtFc24 * 240000.0 / 1000.0, row.capacityKn, 0.001)
    }

    @Test
    fun exteriorJoint_oneBeam_takesTheLargerFaceOfItsSteel() {
        val (nodes, members) = frame(asTop = 1200.0, asBot = 800.0, beamCount = 1)
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 1200.0, 800.0),
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true
        )
        val row = r.rows.single { it.nodeId == 2 }
        // 1.25 x 420 x 1200 / 1000 = 630 kN, less 60 kN of column shear.
        assertEquals(570.0, row.demandKn, 0.001)
        assertEquals(1200.0, row.beamSteelMm2, 1e-9)
    }

    @Test
    fun theGoverningCombinationIsTheOneWithTheLargestDemand() {
        val (nodes, members) = frame()
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 800.0, 800.0),
            solves = listOf(
                solve(1, 60.0, "1.2D+1.0E"),
                solve(1, 20.0, "0.9D+1.0E"),
                solve(1, 100.0, "1.4D")
            ),
            isPartOfSfrs = true,
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 2, widthMm = 300.0))
        )
        val row = r.rows.single { it.nodeId == 2 }
        // The least column shear gives the largest demand: 840 - 20 = 820 kN.
        assertEquals(820.0, row.demandKn, 0.001)
        assertEquals("0.9D+1.0E", row.governingCombination)
        assertEquals(20.0, row.columnShearKn, 1e-9)
    }

    @Test
    fun designStrengthIsTheJointPhiOfTheClause() {
        assertEquals(0.85, SbcCh18JointShear.PHI, 1e-12)
        // The row carries the factor and its clause, so the 0.85 cannot be read as the 0.75 of ordinary shear.
        val (nodes, members) = frame()
        val row = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 800.0, 800.0),
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true
        ).rows.single { it.nodeId == 2 }
        assertEquals(0.85, row.phi, 1e-12)
        assertEquals("SBC 304 21.2.4.3", row.phiClause)
        assertEquals("SBC 304 18.8.4", row.clause)
    }

    @Test
    fun notPartOfSfrs_isRefusedNotChecked() {
        val (nodes, members) = frame()
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 800.0, 800.0),
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = false
        )
        assertFalse(r.assessed)
        assertTrue(r.rows.isEmpty())
        assertTrue(r.reason.contains("18.8.1.1"))
    }

    @Test
    fun noSolve_isRefusedWithTheReason() {
        val (nodes, members) = frame()
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 800.0, 800.0),
            solves = emptyList(), isPartOfSfrs = true
        )
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("No load combination was solved"))
    }

    @Test
    fun aBeamWithNoSteel_isNamedNotGuessed() {
        val (nodes, members) = frame()
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 0.0, 0.0),
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true
        )
        assertFalse(r.assessed)
        assertTrue(r.reason.contains("no reinforcement entered"))
    }

    @Test
    fun aJointBetweenTwoColumnSections_takesTheNarrowerOne() {
        // The column below is 400 x 400 and the one above is 600 x 600. The joint cannot be wider than the narrower
        // column, so Aj stays 160000 and the strength is the one the 400 column gives.
        val nodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed),
            FrameNode(2, 0.0, 3000.0),
            FrameNode(5, 0.0, 6000.0),
            FrameNode(3, -3000.0, 3000.0),
            FrameNode(4, 3000.0, 3000.0)
        )
        val members = listOf(
            column(1, 1, 2, 400.0, 400.0),
            column(4, 2, 5, 600.0, 600.0),
            beam(2, 3, 2),
            beam(3, 2, 4)
        )
        val designs = members.map { m ->
            if (m.memberType == FrameMemberType.Column) design(m, 2000.0, 2000.0) else design(m, 800.0, 800.0)
        }
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designs,
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true,
            transverse = listOf(JointTransverseBeams(nodeId = 2, count = 2, widthMm = 300.0))
        )
        val row = r.rows.single { it.nodeId == 2 }
        assertEquals(160000.0, row.jointAreaMm2, 1e-9)
        assertEquals(0.85 * 1.7 * sqrtFc24 * 160000.0 / 1000.0, row.capacityKn, 0.001)
    }

    @Test
    fun narrowBeamIntoAWideColumn_capsTheEffectiveJointWidth() {
        // 18.8.4.3: an 800 wide column with 250 wide beams framing into it. The beam axis is at the column centre, so
        // twice the distance from the axis to the column side is 800 and does not bind; beam width plus joint depth
        // is 250 + 400 = 650, which does. Aj is 650 x 400 = 260000, not the column section area of 320000.
        val (nodes, members) = frame(columnWidth = 800.0, columnDepth = 400.0, beamWidth = 250.0)
        val r = SbcCh18JointShear.check(
            nodes = nodes, members = members, designs = designsOf(members, 800.0, 800.0),
            solves = listOf(solve(1, 60.0)), isPartOfSfrs = true
        )
        val row = r.rows.single { it.nodeId == 2 }
        // 250 is below 0.75 x 800, so no in-plane face is confined by its beam and k = 1.0.
        assertEquals(0, row.confinedSides)
        assertEquals(1.0, row.strengthFactor, 1e-9)
        assertEquals(260000.0, row.jointAreaMm2, 1e-9)
        assertEquals(0.85 * 1.0 * sqrtFc24 * 260000.0 / 1000.0, row.capacityKn, 0.001)
        assertTrue(row.notFormed.any { it.contains("650") && it.contains("800") })
    }
}
