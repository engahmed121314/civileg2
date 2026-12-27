package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a placed element of each kind is anchored to, and what the plan counts.
 *
 * A beam, a hordi panel and a raft have no position in the plan the way a column has one on a node, so the failure
 * this guards is a model that lets them sit where they cannot exist: a beam on a line it does not reach, a panel over
 * a bay that is not there, a second raft over the first. Each assertion is a position rule, not a formula.
 */
class PlanPlacementTest {

    private fun plan(): PlanState = PlanState(
        grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
        storeys = listOf(Storey(1, 3000.0, 600.0)),
        beamTypes = listOf(BeamTypeDef("BT1", "BT1", 250.0, 600.0, 15.0, 10.0, 25.0, 400.0, DesignCode.ECP)),
        raftTypes = listOf(RaftTypeDef("RT1", "RT1", 12000.0, 9000.0, 600.0, 150.0, 25.0, 360.0, DesignCode.ECP)),
        hordiTypes = listOf(HordiTypeDef("HT1", "HT1", 4000.0, 150.0, 500.0, 250.0, 50.0, 10.0, 10.0, 30.0, 400.0, DesignCode.ECP)),
        columnTypes = listOf(ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP))
    )

    @Test
    fun `a beam runs from its node to the next one, and cannot start on the last line`() {
        val s = plan()
        val placed = s.place(PlanElementKind.BEAM_X, "BT1", 0, 1)

        assertEquals(1, placed.countOf(PlanElementKind.BEAM_X))
        // 5.00 m from the node it starts on to the node it ends on: the segment is the span.
        assertEquals(5000.0, placed.beamLengthMm(placed.elements.single()), 0.0)
        // The last X line has no node beyond it, so a beam cannot start there.
        assertSame(s, s.place(PlanElementKind.BEAM_X, "BT1", 2, 0))
        // A beam along Y needs the node below it.
        assertEquals(4000.0, s.place(PlanElementKind.BEAM_Y, "BT1", 0, 0)
            .let { st -> st.beamLengthMm(st.elements.single()) }, 0.0)
        assertSame(s, s.place(PlanElementKind.BEAM_Y, "BT1", 0, 2))
    }

    @Test
    fun `a hordi panel covers a bay, and a bay needs both of its far lines`() {
        val s = plan()
        val placed = s.place(PlanElementKind.HORDI, "HT1", 1, 1)

        assertEquals(1, placed.countOf(PlanElementKind.HORDI))
        assertEquals(20.0, placed.bayAreaM2(1, 1), 0.0)
        // The last X line and the last Y line start no bay.
        assertSame(s, s.place(PlanElementKind.HORDI, "HT1", 2, 0))
        assertSame(s, s.place(PlanElementKind.HORDI, "HT1", 0, 2))
    }

    @Test
    fun `one raft covers the plot and a second is refused`() {
        val s = plan()
        val placed = s.place(PlanElementKind.RAFT, "RT1", 0, 0)

        assertEquals(1, placed.countOf(PlanElementKind.RAFT))
        // Two 5.00 m bays by two 4.00 m bays: 10.00 m by 8.00 m.
        assertEquals(80.0, placed.plotAreaM2, 0.0)
        assertEquals(36.0, placed.plotPerimeterM, 0.0)
        assertSame("a second raft would double every raft quantity", placed, placed.place(PlanElementKind.RAFT, "RT1", 1, 1))
    }

    @Test
    fun `a type the plan does not carry is not placed`() {
        val s = plan()
        assertSame(s, s.place(PlanElementKind.BEAM_X, "NOPE", 0, 0))
        assertSame(s, s.place(PlanElementKind.RAFT, "BT1", 0, 0))
        assertSame(s, s.place(PlanElementKind.HORDI, "RT1", 0, 0))
    }

    @Test
    fun `marks carry the kind, so two kinds never print the same one`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.BEAM_X, "BT1", 0, 0)
            .place(PlanElementKind.BEAM_Y, "BT1", 1, 0)
            .place(PlanElementKind.HORDI, "HT1", 0, 1)
            .place(PlanElementKind.RAFT, "RT1", 0, 0)

        val marks = s.elements.map { s.markOf(it) }
        assertEquals(listOf("C1", "BX1", "BY1", "H1", "R1"), marks)
        assertEquals(marks.distinct().size, marks.size)
    }

    @Test
    fun `the counter counts what the plan holds, by kind`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 1, 0)
            .place(PlanElementKind.BEAM_X, "BT1", 0, 0)

        assertEquals(
            listOf(ElementCount(PlanElementKind.COLUMN, 2), ElementCount(PlanElementKind.BEAM_X, 1)),
            s.counts()
        )
        assertEquals(0, s.countOf(PlanElementKind.RAFT))
        assertTrue("a plan with nothing placed counts nothing", PlanState().counts().isEmpty())
    }

    @Test
    fun `a smaller grid drops the elements that no longer fit`() {
        val s = plan()
            .place(PlanElementKind.BEAM_X, "BT1", 1, 0)   // needs the X line 2 to run to
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)

        val change = s.withGrid(GridSpec(listOf(5000.0), listOf(4000.0, 4000.0)))

        assertEquals(listOf("BX1"), change.removedMarks)
        assertEquals(1, change.state.countOf(PlanElementKind.COLUMN))
        assertEquals(0, change.state.countOf(PlanElementKind.BEAM_X))
    }

    @Test
    fun `a block remembers the design saved for it, and loses it when the block goes`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.BEAM_X, "BT1", 0, 0)

        val linked = s.linkDesign(1, 77L)

        assertEquals(mapOf(1 to 77L), linked.elementDesigns)
        // A link to an element that is not there would attach a design to whatever takes that id next.
        assertSame(linked, linked.linkDesign(999, 88L))
        assertEquals(emptyMap<Int, Long>(), linked.remove(1).elementDesigns)
    }

    @Test
    fun `an element is found where it was placed, so a tap can open or remove it`() {
        val s = plan().place(PlanElementKind.HORDI, "HT1", 0, 0)
        assertNotNull(s.elementAt(PlanElementKind.HORDI, 0, 0))
        assertNull(s.elementAt(PlanElementKind.HORDI, 1, 1))
        assertNull(s.elementAt(PlanElementKind.BEAM_X, 0, 0))
    }
}
