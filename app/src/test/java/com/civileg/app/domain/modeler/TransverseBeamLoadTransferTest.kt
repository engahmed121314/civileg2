package com.civileg.app.domain.modeler

import com.civileg.app.domain.calculations.FrameAnalysisEngine
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.modeler.TransverseBeamLoadTransfer.Issue
import com.civileg.app.domain.modeler.TransverseBeamLoadTransfer.Result
import org.junit.Assert.*
import org.junit.Test

class TransverseBeamLoadTransferTest {
    private val nodes = listOf(FrameNode(1, 0.0, 3.0, SupportType.Pin), FrameNode(2, 8.0, 3.0, SupportType.Roller))
    private val member = FrameMember(10, 1, 2, concreteSection = ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0))
    private val beam = TransverseSecondaryBeam(
        id = 1, memberId = 10, positionM = 2.0, baySpacingM = 6.0, slabWidthM = 4.0,
        widthMm = 250.0, netDepthMm = 400.0, deadSlabKNm2 = 5.0, liveSlabKNm2 = 2.5,
        distribution = SecondarySlabDistribution.OneWay, slabSides = SecondarySlabSides.Edge
    )

    private fun resolve(beam: TransverseSecondaryBeam, code: DesignCode = DesignCode.ECP) =
        TransverseBeamLoadTransfer.resolve(beam, nodes, listOf(member), code)

    @Test fun `one way matches the edge and interior hand loads without factoring twice`() {
        // gamma*b*t = 2.5 kN/m and wu = 1.4*5 + 1.6*2.5 = 11 kN/m2.
        // Reference w1 = 1.4*2.5 + 11*4/2 = 25.5; w2 = 1.4*2.5 + 11*4 = 47.5. Multiply each by 6 m.
        val edge = resolve(beam) as Result.Resolved
        val interior = resolve(beam.copy(slabSides = SecondarySlabSides.Interior)) as Result.Resolved
        assertEquals(2.5, edge.selfWeightKNm, 1e-10)
        assertEquals(75.0, edge.deadReactionKN, 1e-10)
        assertEquals(30.0, edge.liveReactionKN, 1e-10)
        assertEquals(153.0, 1.4 * edge.deadReactionKN + 1.6 * edge.liveReactionKN, 1e-10)
        assertEquals(285.0, 1.4 * interior.deadReactionKN + 1.6 * interior.liveReactionKN, 1e-10)
        assertEquals(listOf("DL", "LL"), edge.memberLoads.map { it.loadCase })
        assertTrue(edge.memberLoads.all { it.memberId == 10 && it.position == 2.0 && it.loadType == MemberLoadType.PointLoad })
    }

    @Test fun `print rows endpoints and interpolation are exact to the tabulated precision`() {
        val table = listOf(
            Triple(1.0, .667, .500), Triple(1.1, .725, .554), Triple(1.2, .769, .582),
            Triple(1.3, .803, .615), Triple(1.4, .830, .642), Triple(1.5, .853, .667),
            Triple(1.6, .870, .688), Triple(1.7, .885, .706), Triple(1.8, .897, .722),
            Triple(1.9, .908, .737), Triple(2.0, .917, .750)
        )
        table.forEach { (ratio, alpha, beta) ->
            assertEquals(TransverseBeamLoadTransfer.Coefficients(alpha, beta), TransverseBeamLoadTransfer.ecpCoefficients(ratio))
        }
        val middle = checkNotNull(TransverseBeamLoadTransfer.ecpCoefficients(1.45))
        assertEquals(.8415, middle.alpha, 1e-10)
        assertEquals(.6545, middle.beta, 1e-10)
        for (outside in listOf(.9999, 2.0001, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull(TransverseBeamLoadTransfer.ecpCoefficients(outside))
        }
    }

    @Test fun `resolved ECP geometry sends beta to the solver and keeps alpha on the beam`() {
        val twice = beam.copy(distribution = SecondarySlabDistribution.TwoWayEcp)
        val result = resolve(twice) as Result.Resolved // L/(2x) = 6/4 = 1.5, x = 2 m.
        assertEquals(11.03, result.deadBendingKNm, 1e-10) // 2.5 + .853*5*2
        assertEquals(55.02, result.deadReactionKN, 1e-10) // (2.5 + .667*5*2) * 6
        assertEquals(20.01, result.liveReactionKN, 1e-10)
        assertEquals(55.02, result.memberLoads.first().value, 1e-10)
        assertEquals(75.03, result.drawingLoad.value, 1e-10)
        assertEquals(Result.Rejected(Issue.TableRange), resolve(twice.copy(slabWidthM = 2.0)))
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            assertEquals(Result.Rejected(Issue.EcpOnly), resolve(twice, code))
            assertEquals(75.0, (resolve(beam, code) as Result.Resolved).deadReactionKN, 1e-10)
        }
    }

    @Test fun `refuse missing geometry loads and signs instead of zeroing or projecting`() {
        val nested = listOf(
            beam.copy(memberId = 99) to Issue.Member,
            beam.copy(positionM = null) to Issue.Position,
            beam.copy(positionM = 8.001) to Issue.Position,
            beam.copy(baySpacingM = 0.0) to Issue.Spacing,
            beam.copy(slabWidthM = Double.POSITIVE_INFINITY) to Issue.SlabWidth,
            beam.copy(netDepthMm = -1.0) to Issue.Section,
            beam.copy(deadSlabKNm2 = null) to Issue.DeadSlab,
            beam.copy(liveSlabKNm2 = -1.0) to Issue.LiveSlab,
            beam.copy(distribution = null) to Issue.Distribution,
            beam.copy(slabSides = null) to Issue.SlabSides
        )
        nested.forEach { (input, issue) -> assertEquals(Result.Rejected(issue), resolve(input)) }
        val sloped = nodes.map { if (it.id == 2) it.copy(y = 3.1) else it }
        assertEquals(Result.Rejected(Issue.Member), TransverseBeamLoadTransfer.resolve(beam, sloped, listOf(member), DesignCode.ECP))
        assertEquals("DL", (resolve(beam.copy(liveSlabKNm2 = 0.0)) as Result.Resolved).memberLoads.single().loadCase)
    }

    @Test fun `existing solver retains off center position and downward direction for both member orientations`() {
        val settings = FrameAnalysisSettings(designCode = DesignCode.ECP)
        for (receiver in listOf(member, member.copy(nodeI = 2, nodeJ = 1))) {
            val input = if (receiver.nodeI == 1) beam else beam.copy(positionM = 6.0)
            val weights = TransverseBeamLoadTransfer.resolve(input, nodes, listOf(receiver), DesignCode.ECP) as Result.Resolved
            val solve = FrameAnalysisEngine.solveFrame(nodes, listOf(receiver), emptyList(), weights.memberLoads, settings)
            assertTrue(solve.errorMessage, solve.isSolved)
            val gravity = solve.forCombination(settings.loadCombinations.first().name)
            // a = 2 m from left and b = 6 m from right on an 8 m beam. Total service R = 105 kN, ULS R = 153 kN.
            assertEquals(78.75, solve.nodeResults.first { it.nodeId == 1 }.reactionFy, 1e-6)
            assertEquals(26.25, solve.nodeResults.first { it.nodeId == 2 }.reactionFy, 1e-6)
            assertEquals(114.75, gravity.nodeResults.first { it.nodeId == 1 }.reactionFy, 1e-6)
            assertEquals(38.25, gravity.nodeResults.first { it.nodeId == 2 }.reactionFy, 1e-6)
        }
    }

    @Test fun `clipboard gives copied connected objects new identifiers without moving the load along the member`() {
        val captured = ModelerClipboard.capture(nodes, listOf(member), emptyList(), emptyList(), emptyList(),
            emptySet(), setOf(member.id), listOf(beam, beam.copy(id = 2, memberId = 99)))
        val pasted = ModelerClipboard.paste(captured, nodes, listOf(member), emptyList(), 1.0, listOf(beam))
        assertEquals(beam.copy(id = 2, memberId = pasted.members.single().id), pasted.secondaryBeams.single())
    }
}
