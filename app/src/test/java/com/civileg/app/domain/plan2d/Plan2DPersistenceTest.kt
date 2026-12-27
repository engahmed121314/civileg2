// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan has to come back from the database as the plan that was saved, including the one value that
 * cannot be recomputed from the elements that survive: the next element id. These are round-trip checks on
 * the pure mapping; the Room layer is tested separately and is not exercised here.
 */
class Plan2DPersistenceTest {

    private val columnType = ColumnTypeDef("CT1", "COL 300x600", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val footingType = FootingTypeDef("FT1", "FTG 2200", 800.0, 600.0, 150.0, 300.0, 600.0, 25.0, 400.0, DesignCode.ECP)

    private val base = PlanState(
        grid = GridSpec(listOf(5000.0, 4000.0), listOf(3000.0)),
        columnTypes = listOf(columnType),
        footingTypes = listOf(footingType)
    )

    private fun roundTrip(state: PlanState): PlanState =
        Plan2DPersistence.stateOf(Plan2DPersistence.snapshotOf(state))

    @Test
    fun aPlanSurvivesARoundTrip() {
        val placed = base
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 2, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 1)
        val back = roundTrip(placed)

        assertEquals(placed.grid.xSpansMm, back.grid.xSpansMm)
        assertEquals(placed.grid.ySpansMm, back.grid.ySpansMm)
        assertEquals(listOf("COL 300x600"), back.columnTypes.map { it.name })
        assertEquals(listOf("FTG 2200"), back.footingTypes.map { it.name })
        assertEquals(placed.elements, back.elements)
        assertEquals(placed.elements.map { placed.markOf(it) }, back.elements.map { back.markOf(it) })
        assertEquals(placed.nextId, back.nextId)
    }

    @Test
    fun theStoredMarksAreTheMarksTheAppShows() {
        val placed = base
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.FOOTING, "FT1", 0, 1)
            .place(PlanElementKind.COLUMN, "CT1", 2, 0)
        val snapshot = Plan2DPersistence.snapshotOf(placed)
        val marks = Plan2DPersistence.markNumbersOf(snapshot)

        assertEquals(listOf(1, 1, 2), marks)
        assertEquals(
            placed.elements.map { placed.markOf(it) },
            marks.mapIndexed { i, n -> (if (placed.elements[i].kind == PlanElementKind.COLUMN) "C" else "F") + n }
        )
    }

    @Test
    fun aDeletedNodeCanBeRefilledAndMarksStayConsecutive() {
        val three = base
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 1, 0)
            .place(PlanElementKind.COLUMN, "CT1", 2, 0)
        val back = roundTrip(three.remove(three.elements[1].id))

        // A mark is a position among its kind, so removing the middle column closes the gap.
        assertEquals(listOf("C1", "C2"), back.elements.map { back.markOf(it) })
        val refilled = back.place(PlanElementKind.COLUMN, "CT1", 1, 0)
        assertEquals(listOf("C1", "C2", "C3"), refilled.elements.map { refilled.markOf(it) })
    }

    @Test
    fun anElementIdIsNotReusedAfterARoundTrip() {
        val one = base.place(PlanElementKind.COLUMN, "CT1", 0, 0)
        val usedId = one.elements[0].id
        val emptied = roundTrip(one.remove(usedId))
        val again = emptied.place(PlanElementKind.COLUMN, "CT1", 0, 0)
        assertNotEquals("a reloaded plan must not reuse an element id", usedId, again.elements[0].id)
        assertEquals(one.nextId, again.elements[0].id)
    }

    @Test
    fun aStoredNextIdBehindItsElementsIsCorrected() {
        val placed = base.place(PlanElementKind.COLUMN, "CT1", 0, 0).place(PlanElementKind.COLUMN, "CT1", 1, 0)
        val damaged = Plan2DPersistence.snapshotOf(placed).copy(nextId = 1)
        val back = Plan2DPersistence.stateOf(damaged)

        assertEquals(placed.elements.maxOf { it.id } + 1, back.nextId)
        val again = back.place(PlanElementKind.COLUMN, "CT1", 2, 0)
        assertEquals("a damaged next id must not hand out an id already in use",
            placed.elements.map { it.id } + back.nextId, again.elements.map { it.id })
    }

    @Test
    fun anEmptyPlanRoundTripsToTheDefaultPlan() {
        val back = roundTrip(PlanState())
        assertEquals(PlanState().grid.xSpansMm, back.grid.xSpansMm)
        assertEquals(PlanState().grid.ySpansMm, back.grid.ySpansMm)
        assertTrue(back.elements.isEmpty())
        assertEquals(1, back.nextId)
    }
    private val beamType = BeamTypeDef("BT1", "B 250x600", 250.0, 600.0, 5.0, 15.0, 10.0, 25.0, 400.0, DesignCode.ECP)
    private val slabType = SlabTypeDef("ST1", "SLAB 150", 4.0, 5.0, 150.0, 2.5, 3.0, 25.0, 360.0, DesignCode.ECP)
    private val raftType = RaftTypeDef("RT1", "RAFT 600", 6000.0, 6000.0, 600.0, 150.0, 25.0, 360.0, DesignCode.ECP)
    private val hordiType =
        HordiTypeDef("HT1", "HORDI 250", 4000.0, 150.0, 500.0, 250.0, 50.0, 10.0, 10.0, 30.0, 400.0, DesignCode.ECP)

    @Test
    fun theBeamSlabRaftAndHordiTypesSurviveARoundTrip() {
        val withTypes = base.copy(
            beamTypes = listOf(beamType),
            slabTypes = listOf(slabType),
            raftTypes = listOf(raftType),
            hordiTypes = listOf(hordiType)
        )
        val back = roundTrip(withTypes)

        assertEquals(listOf(beamType), back.beamTypes)
        assertEquals(listOf(slabType), back.slabTypes)
        assertEquals(listOf(raftType), back.raftTypes)
        assertEquals(listOf(hordiType), back.hordiTypes)
        // The lookups the pages and the quantities will use, so a type is found by the id the element carries.
        assertEquals("B 250x600", back.beamType("BT1")?.name)
        assertEquals("SLAB 150", back.slabType("ST1")?.name)
        assertEquals("RAFT 600", back.raftType("RT1")?.name)
        assertEquals("HORDI 250", back.hordiType("HT1")?.name)
    }

    @Test
    fun aPlanSavedBeforeThoseTypesExistedComesBackEmptyRatherThanBroken() {
        val back = roundTrip(base)

        assertTrue(back.beamTypes.isEmpty())
        assertTrue(back.slabTypes.isEmpty())
        assertTrue(back.raftTypes.isEmpty())
        assertTrue(back.hordiTypes.isEmpty())
    }

}
