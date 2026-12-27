package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the plan's loads tab reads, and what editing one of its numbers touches.
 *
 * The failures this guards: a beam shown as one combined kN/m instead of the service dead and live pair its page
 * applies factors to; a number split per element so two beams of one type could be designed from different loads; and a
 * load edit that moves a quantity, which would make a cost change look like it came from a load.
 */
class PlanLoadsTest {

    private fun plan(): PlanState = PlanState(
        grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
        storeys = listOf(Storey(1, 3000.0, 600.0)),
        beamTypes = listOf(BeamTypeDef("BT1", "BT1", 250.0, 600.0, 15.0, 10.0, 25.0, 400.0, DesignCode.ECP)),
        raftTypes = listOf(RaftTypeDef("RT1", "RT1", 12000.0, 9000.0, 600.0, 150.0, 25.0, 360.0, DesignCode.ECP)),
        hordiTypes = listOf(HordiTypeDef("HT1", "HT1", 4000.0, 150.0, 500.0, 250.0, 50.0, 10.0, 40.0, 30.0, 400.0, DesignCode.ECP)),
        columnTypes = listOf(ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)),
        footingTypes = listOf(FootingTypeDef("FT1", "FT1", 1600.0, 1100.0, 150.0, 300.0, 600.0, 30.0, 400.0, DesignCode.ECP))
    )

    @Test
    fun `a beam's loads are the service dead and the service live, apart`() {
        val s = plan().place(PlanElementKind.BEAM_X, "BT1", 0, 0)
        val beam = s.typeLoads().single()

        assertEquals(LoadFamily.BEAM, beam.family)
        assertEquals("BT1", beam.typeId)
        // Two numbers, not one: the beam page applies its code's factors to each of them itself.
        assertEquals(2, beam.values.size)
        assertEquals(15.0, beam.valueOf(LoadField.BEAM_DEAD)!!, 0.0)
        assertEquals(10.0, beam.valueOf(LoadField.BEAM_LIVE)!!, 0.0)
        assertEquals(LoadNature.SERVICE_DEAD, LoadField.BEAM_DEAD.nature)
        assertEquals(LoadNature.SERVICE_LIVE, LoadField.BEAM_LIVE.nature)
        assertEquals("kN/m", LoadField.BEAM_DEAD.unit)
    }

    @Test
    fun `two beams of one type share one pair of loads, and one edit moves both`() {
        val s = plan()
            .place(PlanElementKind.BEAM_X, "BT1", 0, 0)
            .place(PlanElementKind.BEAM_Y, "BT1", 0, 0)
        val group = s.typeLoads().single()
        assertEquals(2, group.placedCount)

        val edited = s.withBeamLoads("BT1", deadKnPerM = 22.0, liveKnPerM = 9.0)
        // One group, one number: there is nowhere for the two beams to disagree, because the load lives on the type.
        val after = edited.typeLoads().single()
        assertEquals(2, after.placedCount)
        assertEquals(22.0, after.valueOf(LoadField.BEAM_DEAD)!!, 0.0)
        assertEquals(9.0, after.valueOf(LoadField.BEAM_LIVE)!!, 0.0)
        assertEquals(22.0, edited.beamType("BT1")!!.deadLoadKnPerM, 0.0)
    }

    @Test
    fun `a load edit moves no quantity and no drawing`() {
        val s = plan()
            .place(PlanElementKind.BEAM_X, "BT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
        val edited = s.withBeamLoads("BT1", 40.0, 25.0)
            .withColumnLoad("CT1", 2400.0)
            .withFootingLoads("FT1", 2200.0, 1500.0)

        // The quantities are computed from the geometry and the design call, so the inputs they read must be the very
        // same: the grid, the elements, the storeys and the rooms.
        assertEquals(s.grid, edited.grid)
        assertEquals(s.elements, edited.elements)
        assertEquals(s.storeys, edited.storeys)
        assertEquals(s.nextId, edited.nextId)
        // And the board is drawn from the same state: the block is where it was, with the same dimensions.
        val before = PlanDrawing.of(s, emptyMap(), emptyMap(), emptySet())
        val after = PlanDrawing.of(edited, emptyMap(), emptyMap(), emptySet())
        assertEquals(before.elements.size, after.elements.size)
        before.elements.zip(after.elements).forEach { (a, b) ->
            assertEquals(a.mark, b.mark)
            assertEquals(a.kind, b.kind)
            assertEquals(a.centreXMm, b.centreXMm, 0.0)
            assertEquals(a.centreYMm, b.centreYMm, 0.0)
        }
    }

    @Test
    fun `a column carries the factored number its page takes, and a footing both of its numbers`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 0)
        val groups = s.typeLoads()

        val column = groups.single { it.family == LoadFamily.COLUMN }
        assertEquals(listOf(LoadField.COLUMN_PU), column.values.map { it.field })
        assertEquals(1200.0, column.valueOf(LoadField.COLUMN_PU)!!, 0.0)
        // The column page takes one factored load, so the plan does not pretend to hold a service pair for it.
        assertEquals(LoadNature.FACTORED, LoadField.COLUMN_PU.nature)

        val footing = groups.single { it.family == LoadFamily.FOOTING }
        assertEquals(listOf(LoadField.FOOTING_P, LoadField.FOOTING_SERVICE), footing.values.map { it.field })
        assertEquals(1600.0, footing.valueOf(LoadField.FOOTING_P)!!, 0.0)
        assertEquals(1100.0, footing.valueOf(LoadField.FOOTING_SERVICE)!!, 0.0)
    }

    @Test
    fun `a hordi's moment and shear are design forces, not loads`() {
        val s = plan().place(PlanElementKind.HORDI, "HT1", 0, 0)
        val hordi = s.typeLoads().single()

        assertEquals(LoadFamily.HORDI, hordi.family)
        assertEquals(10.0, hordi.valueOf(LoadField.HORDI_MOMENT)!!, 0.0)
        assertEquals(40.0, hordi.valueOf(LoadField.HORDI_SHEAR)!!, 0.0)
        assertEquals(LoadNature.DESIGN_FORCE, LoadField.HORDI_MOMENT.nature)
        assertEquals("kN.m", LoadField.HORDI_MOMENT.unit)
        assertEquals("kN", LoadField.HORDI_SHEAR.unit)
    }

    @Test
    fun `a raft is not a load group, and a type with nothing placed is not listed`() {
        val empty = plan()
        assertTrue(empty.typeLoads().isEmpty())

        val raftOnly = empty.place(PlanElementKind.RAFT, "RT1", 0, 0)
        // A raft's type carries a bearing capacity, which is not a load the plan can show in this tab.
        assertTrue(raftOnly.typeLoads().isEmpty())

        val oneBeam = empty.place(PlanElementKind.BEAM_X, "BT1", 0, 0)
        // BT1 is placed, so it is listed; the raft, column, footing and hordi types the plan carries are not.
        assertEquals(1, oneBeam.typeLoads().size)
        assertNotNull(oneBeam.typeLoads().single().valueOf(LoadField.BEAM_DEAD))
        assertNull(oneBeam.typeLoads().single().valueOf(LoadField.COLUMN_PU))
    }

    @Test
    fun `an edit of a type the plan does not carry changes nothing`() {
        val s = plan().place(PlanElementKind.BEAM_X, "BT1", 0, 0)
        val edited = s.withBeamLoads("BT9", 1.0, 2.0)

        assertEquals(s, edited)
        assertEquals(15.0, edited.typeLoads().single().valueOf(LoadField.BEAM_DEAD)!!, 0.0)
    }
}
