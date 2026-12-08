package com.civileg.app.domain.frameview

import com.civileg.app.domain.entities.ConcreteMemberDesignResult
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DiagramPoint
import com.civileg.app.domain.entities.FrameAnalysisResult
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberDiagram
import com.civileg.app.domain.entities.NodeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The canvas may only paint what the analysis computed. These tests pin that: the member value is the extreme of that
 * member's own diagram, the legend is the range of those diagrams, and a view with nothing computed carries a reason instead
 * of a zero.
 */
class FrameResultViewsTest {

    private fun solved(
        diagrams: List<MemberDiagram> = emptyList(),
        nodes: List<NodeResult> = emptyList(),
        concrete: List<ConcreteMemberDesignResult> = emptyList()
    ) = FrameAnalysisResult(
        nodeResults = nodes,
        memberDiagrams = diagrams,
        concreteDesignResults = concrete,
        isSolved = true
    )

    private fun diagram(id: Int, moments: List<Pair<Double, Double>>) = MemberDiagram(
        memberId = id,
        momentDiagram = moments.map { DiagramPoint(it.first, it.second) },
        maxMoment = moments.maxOfOrNull { kotlin.math.abs(it.second) } ?: 0.0
    )

    @Test
    fun `no solved analysis is a reason, not an empty ramp`() {
        val view = FrameResultViews.build(null, FrameViewType.BMD)
        assertFalse(view.drawable)
        assertNull(view.scale)
        assertTrue(view.memberValues.isEmpty())
        assertTrue(view.unavailableReason!!.contains("no solved analysis"))

        val unsolved = FrameResultViews.build(FrameAnalysisResult(isSolved = false), FrameViewType.BMD)
        assertFalse(unsolved.drawable)
    }

    @Test
    fun `each member carries the extreme of its own diagram and the legend spans all of them`() {
        val result = solved(
            diagrams = listOf(
                diagram(1, listOf(0.0 to 0.0, 2.0 to -40.0, 4.0 to 12.0)),
                diagram(2, listOf(0.0 to 5.0, 3.0 to 55.0))
            )
        )
        val view = FrameResultViews.build(result, FrameViewType.BMD)

        assertTrue(view.drawable)
        assertEquals(2, view.memberValues.size)
        val m1 = view.memberValues.first { it.memberId == 1 }
        assertEquals(-40.0, m1.value, 1e-9)
        assertEquals(0.5, m1.positionFraction, 1e-9)
        val m2 = view.memberValues.first { it.memberId == 2 }
        assertEquals(55.0, m2.value, 1e-9)
        assertEquals(1.0, m2.positionFraction, 1e-9)

        // The legend is the computed range: -40 to 55, in five bands, in the view's unit.
        val scale = view.scale!!
        assertEquals(-40.0, scale.min, 1e-9)
        assertEquals(55.0, scale.max, 1e-9)
        assertEquals("kN.m", scale.unit)
        assertEquals(FrameResultViews.BAND_COUNT, scale.bands.size)
        assertEquals(-40.0, scale.bands.first().from, 1e-9)
        assertEquals(55.0, scale.bands.last().to, 1e-9)
    }

    @Test
    fun `a member with no computed points is skipped rather than labelled zero`() {
        val result = solved(
            diagrams = listOf(
                diagram(1, listOf(0.0 to 0.0, 1.0 to 9.0)),
                MemberDiagram(memberId = 2)
            )
        )
        val view = FrameResultViews.build(result, FrameViewType.BMD)
        assertEquals(listOf(1), view.memberValues.map { it.memberId })
        assertEquals(9.0, view.memberValues.single().value, 1e-9)
    }

    @Test
    fun `members skipped by the active view are named, not counted`() {
        val result = solved(
            diagrams = listOf(
                diagram(1, listOf(0.0 to 0.0, 1.0 to 9.0)),
                MemberDiagram(memberId = 2),
                MemberDiagram(memberId = 3)
            )
        )
        val view = FrameResultViews.build(result, FrameViewType.BMD)
        assertTrue(view.drawable)
        assertEquals(listOf(2, 3), view.notDrawn)
        assertTrue(FrameResultCsv.of(view).contains("not_drawn,member 2: no BMD points in this solve"))
    }

    @Test
    fun `a view that draws every member has nothing to report`() {
        val result = solved(diagrams = listOf(diagram(1, listOf(0.0 to 0.0, 1.0 to 9.0))))
        assertTrue(FrameResultViews.build(result, FrameViewType.BMD).notDrawn.isEmpty())
    }

    @Test
    fun `a view with no computed points for any member says so`() {
        val view = FrameResultViews.build(solved(diagrams = listOf(MemberDiagram(memberId = 1))), FrameViewType.AXIAL)
        assertFalse(view.drawable)
        assertTrue(view.unavailableReason!!.contains("no AXIAL points"))
    }

    @Test
    fun `reactions are the nodes that carry one`() {
        val result = solved(
            nodes = listOf(
                NodeResult(nodeId = 1, reactionFx = 0.0, reactionFy = 40.0),
                NodeResult(nodeId = 2),
                NodeResult(nodeId = 3, reactionFx = 12.0, reactionFy = 0.0)
            )
        )
        val view = FrameResultViews.build(result, FrameViewType.REACT)
        assertTrue(view.drawable)
        assertEquals(listOf(1, 3), view.reactions.map { it.nodeId })
        assertEquals(40.0, view.reactions.first().fy, 1e-9)
    }

    @Test
    fun `deformation is the nodal displacement, with its own computed scale`() {
        val result = solved(
            nodes = listOf(
                NodeResult(nodeId = 1, dx = 0.0, dy = 0.0),
                NodeResult(nodeId = 2, dx = 3.0, dy = 4.0)
            )
        )
        val view = FrameResultViews.build(result, FrameViewType.DEFORM)
        assertTrue(view.drawable)
        assertEquals(1, view.nodeValues.size)
        assertEquals(5.0, view.nodeValues.single().magnitude, 1e-9)
        assertEquals(5.0, view.scale!!.max, 1e-9)
    }

    @Test
    fun `check carries the design result's own utilisation and no verdict where there is none`() {
        val beam = ConcreteMemberDesignResult(
            memberId = 1,
            memberName = "B1",
            memberType = FrameMemberType.Beam,
            section = ConcreteSectionProps(250.0, 500.0, 30.0, 420.0, 50.0),
            maxMoment = 100.0,
            maxShear = 60.0,
            axialForce = 0.0,
            momentUtilization = 0.87,
            shearUtilization = 0.42,
            isSafe = true
        )
        val view = FrameResultViews.build(solved(concrete = listOf(beam)), FrameViewType.CHECK)
        assertTrue(view.drawable)
        assertEquals(0.87, view.utilisations.single().utilisation, 1e-9)
        assertTrue(view.utilisations.single().safe)
    }

    @Test
    fun `a member the engine did not design is named, not dropped from the table`() {
        val beam = ConcreteMemberDesignResult(
            memberId = 1,
            memberName = "B1",
            memberType = FrameMemberType.Beam,
            section = ConcreteSectionProps(250.0, 500.0, 30.0, 420.0, 50.0),
            maxMoment = 100.0,
            maxShear = 60.0,
            axialForce = 0.0,
            momentUtilization = 0.87,
            shearUtilization = 0.42,
            isSafe = true
        )
        val members = listOf(
            FrameMember(id = 1, nodeI = 1, nodeJ = 2, memberType = FrameMemberType.Beam),
            FrameMember(id = 2, nodeI = 2, nodeJ = 3, memberType = FrameMemberType.Column)
        )
        val view = FrameResultViews.build(solved(concrete = listOf(beam)), FrameViewType.CHECK, members = members)
        assertEquals(1, view.utilisations.size)
        assertEquals(1, view.notEvaluated.size)
        assertTrue(view.notEvaluated.single().contains("member 2"))
        assertTrue(view.notEvaluated.single().contains("Column"))
        assertTrue(view.notEvaluated.single().contains("no ratio"))
    }

    @Test
    fun `a fully designed model has nothing listed as not evaluated`() {
        val beam = ConcreteMemberDesignResult(
            memberId = 1,
            memberName = "B1",
            memberType = FrameMemberType.Beam,
            section = ConcreteSectionProps(250.0, 500.0, 30.0, 420.0, 50.0),
            maxMoment = 100.0,
            maxShear = 60.0,
            axialForce = 0.0,
            momentUtilization = 0.87,
            shearUtilization = 0.42,
            isSafe = true
        )
        val members = listOf(FrameMember(id = 1, nodeI = 1, nodeJ = 2, memberType = FrameMemberType.Beam))
        val view = FrameResultViews.build(solved(concrete = listOf(beam)), FrameViewType.CHECK, members = members)
        assertTrue(view.notEvaluated.isEmpty())
    }

    @Test
    fun `the csv carries the computed numbers and nothing else`() {
        val result = solved(
            diagrams = listOf(diagram(1, listOf(0.0 to 0.0, 2.0 to -40.0)))
        )
        val view = FrameResultViews.build(result, FrameViewType.BMD, combination = "COMB1")
        val csv = FrameResultCsv.of(view)
        val lines = csv.trim().split("\n")
        assertEquals("# frames BMD | case COMB1 | unit kN.m", lines[0])
        assertEquals("member,value,unit,position_fraction", lines[1])
        assertEquals("1,-40,kN.m,1", lines[2])
    }

    @Test
    fun `an unavailable view exports its reason instead of empty rows`() {
        val view = FrameResultViews.build(null, FrameViewType.SHEAR)
        val csv = FrameResultCsv.of(view)
        assertTrue(csv.contains("unavailable,no solved analysis"))
        assertFalse(csv.contains("member,value"))
    }

    @Test
    fun `an unassessed member exports its reason, not a blank verdict`() {
        val beam = ConcreteMemberDesignResult(
            memberId = 1,
            memberName = "B1",
            memberType = FrameMemberType.Beam,
            section = ConcreteSectionProps(250.0, 500.0, 30.0, 420.0, 50.0),
            maxMoment = 100.0,
            maxShear = 60.0,
            axialForce = 0.0,
            momentUtilization = 0.9,
            shearUtilization = 0.5,
            isSafe = true
        )
        val members = listOf(
            FrameMember(id = 1, nodeI = 1, nodeJ = 2, memberType = FrameMemberType.Beam),
            FrameMember(id = 2, nodeI = 2, nodeJ = 3, memberType = FrameMemberType.Column)
        )
        val csv = FrameResultCsv.of(FrameResultViews.build(solved(concrete = listOf(beam)), FrameViewType.CHECK, members = members))
        assertTrue(csv.contains("1,0.9,SAFE,"))
        assertTrue(csv.contains("not_evaluated"))
        assertTrue(csv.contains("member 2 (Column): no design result, no ratio"))
    }

    @Test
    fun `an empty design is a reason, not a green check`() {
        val view = FrameResultViews.build(solved(), FrameViewType.CHECK)
        assertFalse(view.drawable)
        assertTrue(view.unavailableReason!!.contains("no member was designed"))
    }

    @Test
    fun `the loads view exists before a solve and claims no result`() {
        val view = FrameResultViews.build(null, FrameViewType.LOADS)
        assertTrue(view.drawable)
        assertNull(view.scale)
        assertNull(view.unavailableReason)
        assertTrue(view.memberValues.isEmpty())
        assertTrue(view.nodeValues.isEmpty())
        assertTrue(view.reactions.isEmpty())
        assertTrue(view.utilisations.isEmpty())
    }

    @Test
    fun `the loads view keeps the case it is shown under`() {
        val view = FrameResultViews.build(null, FrameViewType.LOADS, combination = "1.4D")
        assertEquals("1.4D", view.combination)
        assertTrue(view.drawable)
    }

    @Test
    fun `the loads sheet says it has no result rows instead of exporting a bare header`() {
        val csv = FrameResultCsv.of(FrameResultViews.build(null, FrameViewType.LOADS))
        assertTrue(csv.startsWith("# frames LOADS"))
        assertTrue(csv.contains("\nnote,"))
    }

    @Test
    fun `the values table names the combination its numbers came from`() {
        val result = solved(diagrams = listOf(diagram(1, listOf(0.0 to 0.0, 1.0 to 9.0))))
        val view = FrameResultViews.build(result, FrameViewType.VALUES, combination = "1.4DL + 1.6LL (ECP)")

        assertTrue(view.drawable)
        assertEquals("1.4DL + 1.6LL (ECP)", view.combination)
        assertTrue(FrameResultCsv.of(view).startsWith("# frames VALUES | case 1.4DL + 1.6LL (ECP)"))
    }

    @Test
    fun `values rows are each member's own diagram extremes`() {
        val result = solved(diagrams = listOf(diagram(1, listOf(0.0 to 0.0, 0.5 to -12.0, 1.0 to 3.0))))

        val row = FrameResultViews.build(result, FrameViewType.VALUES).valueRows.single()

        assertEquals(1, row.memberId)
        assertEquals(-12.0, row.momentKnM, 1e-9)
        assertEquals(0.5, row.momentPositionFraction, 1e-9)
        assertTrue("a component the engine produced no points for is not a number", row.shearKn.isNaN())
    }

    @Test
    fun `a member with no diagram points is named in the values table, not shown as zero`() {
        val result = solved(
            diagrams = listOf(diagram(1, listOf(0.0 to 0.0, 1.0 to 9.0)), MemberDiagram(memberId = 2))
        )

        val view = FrameResultViews.build(result, FrameViewType.VALUES)

        assertEquals(listOf(1), view.valueRows.map { it.memberId })
        assertEquals(listOf(2), view.notDrawn)
        assertTrue(FrameResultCsv.of(view).contains("not_drawn,member 2"))
    }

    @Test
    fun `values with no diagrams says why instead of an empty table`() {
        val view = FrameResultViews.build(solved(), FrameViewType.VALUES)

        assertFalse(view.drawable)
        assertTrue(view.unavailableReason!!.contains("no member diagram points"))
    }
}
