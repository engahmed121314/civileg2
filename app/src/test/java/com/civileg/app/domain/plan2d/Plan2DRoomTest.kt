// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

/**
 * Rooms: their corners are grid nodes, their area is computed from the spans the engineer entered, and they
 * belong to a storey.
 *
 * Nothing here stores an area. A room whose corner leaves the grid keeps existing but carries no area and is not
 * drawn, because a corner off the axes has no position and an area for it would be a guess.
 */
class Plan2DRoomTest {

    private val grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0))

    private fun plan(vararg storeys: Storey): PlanState = PlanState(
        grid = grid,
        storeys = storeys.toList(),
        activeStoreyId = storeys.firstOrNull()?.id
    )

    private fun rect(a: RoomNode, b: RoomNode) = listOf(a, RoomNode(b.i, a.j), b, RoomNode(a.i, b.j))

    @Test
    fun `a room's area comes from the grid spans`() {
        // Two bays by two bays of 5.00 m and 4.00 m: 10.00 m by 8.00 m.
        val s = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.LIVING, rect(RoomNode(0, 0), RoomNode(2, 2)))

        assertEquals(1, s.rooms.size)
        assertEquals(80.0, s.roomAreaM2(s.rooms[0]), 1e-9)
    }

    @Test
    fun `an L-shaped room's area is the shape, not its bounding box`() {
        val corners = listOf(
            RoomNode(0, 0), RoomNode(1, 0), RoomNode(1, 1),
            RoomNode(2, 1), RoomNode(2, 2), RoomNode(0, 2)
        )
        val s = plan(Storey(1, 3000.0, 600.0)).addRoom(RoomType.BEDROOM, corners)
        // The 10.00 x 8.00 outline minus the 5.00 x 4.00 corner it does not cover.
        assertEquals(60.0, s.roomAreaM2(s.rooms[0]), 1e-9)
    }

    @Test
    fun `the same room read the other way round has the same area`() {
        val clockwise = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.KITCHEN, listOf(RoomNode(0, 0), RoomNode(2, 0), RoomNode(2, 2), RoomNode(0, 2)))
        val anticlockwise = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.KITCHEN, listOf(RoomNode(0, 2), RoomNode(2, 2), RoomNode(2, 0), RoomNode(0, 0)))
        assertEquals(80.0, clockwise.roomAreaM2(clockwise.rooms[0]), 1e-9)
        assertEquals(80.0, anticlockwise.roomAreaM2(anticlockwise.rooms[0]), 1e-9)
    }

    @Test
    fun `a room needs three corners`() {
        val s = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.BEDROOM, listOf(RoomNode(0, 0), RoomNode(1, 1)))
        assertTrue(s.rooms.isEmpty())
    }

    @Test
    fun `a corner repeated is not a shape`() {
        val s = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.BEDROOM, listOf(RoomNode(0, 0), RoomNode(1, 0), RoomNode(1, 0), RoomNode(0, 1)))
        assertTrue(s.rooms.isEmpty())
    }

    @Test
    fun `a corner off the grid is refused`() {
        val s = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.BEDROOM, listOf(RoomNode(0, 0), RoomNode(1, 0), RoomNode(9, 1)))
        assertTrue(s.rooms.isEmpty())
    }

    @Test
    fun `a room cannot be added without a storey to sit on`() {
        val s = PlanState(grid = grid)
            .addRoom(RoomType.BEDROOM, rect(RoomNode(0, 0), RoomNode(1, 1)))
        assertTrue(s.storeys.isEmpty())
        assertTrue(s.rooms.isEmpty())
    }

    @Test
    fun `rooms belong to the storey they were drawn on`() {
        var s = plan(Storey(1, 3000.0, 600.0), Storey(2, 3000.0, 600.0))
            .addRoom(RoomType.BEDROOM, rect(RoomNode(0, 0), RoomNode(1, 1)))
            .addRoom(RoomType.BATHROOM, rect(RoomNode(1, 1), RoomNode(2, 2)))
        assertEquals(2, s.rooms.size)

        s = s.selectStorey(2)
        assertTrue(s.rooms.isEmpty())

        s = s.addRoom(RoomType.LIVING, rect(RoomNode(0, 0), RoomNode(2, 2)))
        assertEquals(1, s.rooms.size)
        assertEquals(RoomType.LIVING, s.rooms[0].type)
        // The first storey keeps its two.
        assertEquals(2, s.storey(1)!!.rooms.size)
    }

    @Test
    fun `a removed room leaves the others`() {
        var s = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.BEDROOM, rect(RoomNode(0, 0), RoomNode(1, 1)))
            .addRoom(RoomType.KITCHEN, rect(RoomNode(1, 1), RoomNode(2, 2)))
        val first = s.rooms[0].id
        s = s.removeRoom(first)
        assertEquals(1, s.rooms.size)
        assertEquals(RoomType.KITCHEN, s.rooms[0].type)
    }

    @Test
    fun `a room whose corner leaves the grid keeps existing but carries no area and is not drawn`() {
        val s = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.BATHROOM, rect(RoomNode(0, 0), RoomNode(2, 2)))
            // A grid the engineer retypes smaller: the corner on line 2 no longer exists.
        val smaller = s.copy(grid = GridSpec(listOf(5000.0), listOf(4000.0)))

        assertEquals(1, smaller.rooms.size)
        assertEquals(0.0, smaller.roomAreaM2(smaller.rooms[0]), 0.0)
        assertTrue(smaller.roomsOnGrid.isEmpty())
        assertEquals(1, smaller.roomsOffGrid.size)
        assertTrue(PlanDrawing.of(smaller, emptyMap(), emptyMap()).rooms.isEmpty())
    }

    @Test
    fun `a stranded room is named by its number and its type, and the rooms still on the grid are not`() {
        val s = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.BEDROOM, rect(RoomNode(0, 0), RoomNode(1, 1)))
            .addRoom(RoomType.BATHROOM, rect(RoomNode(1, 1), RoomNode(2, 2)))
        // The engineer retypes the grid one bay shorter: the bathroom corner on line 2 is gone, the bedroom stays.
        // It has to be a grid the plan is not already on: copying the plan's own two-bay grid back onto it shrinks
        // nothing, and a test that shrinks nothing asserts about a plan it never changed.
        val smaller = s.copy(grid = GridSpec(listOf(5000.0), listOf(4000.0, 4000.0)))
        assertNotEquals(s.grid.xSpansMm.size, smaller.grid.xSpansMm.size)

        val stranded = smaller.strandedRooms()

        // Named by the number it carries on its storey and the type he gave it, so the page can point at one room
        // rather than report a count. A row that printed an area for it would be printing a number nobody measured.
        assertEquals(1, stranded.size)
        assertEquals(2, stranded[0].first)
        assertEquals(RoomType.BATHROOM, stranded[0].second.type)
        assertFalse(smaller.isOnGrid(stranded[0].second))
        assertTrue(smaller.isOnGrid(smaller.rooms[0]))
        assertTrue(smaller.strandedRooms().none { it.second.type == RoomType.BEDROOM })
    }

    @Test
    fun `the drawing carries the room polygon and its label`() {
        val s = plan(Storey(1, 3000.0, 600.0))
            .addRoom(RoomType.BATHROOM, rect(RoomNode(0, 0), RoomNode(1, 1)))
        val drawing = PlanDrawing.of(s, emptyMap(), emptyMap())

        assertEquals(1, drawing.rooms.size)
        assertEquals(4, drawing.rooms[0].pointsMm.size)
        assertEquals(20.0, drawing.rooms[0].areaM2, 1e-9)
        assertTrue(drawing.rooms[0].label.contains("BATHROOM"))
        assertTrue(drawing.rooms[0].label.contains("20.00"))
    }

    @Test
    fun `the quantities carry the areas and the bathrooms of every storey that exists`() {
        val q = PlanQuantities(CalculatorEngine(mockk(relaxed = true)))
        val s = plan(Storey(1, 3000.0, 600.0), Storey(2, 3600.0, 600.0))
            .addRoom(RoomType.BATHROOM, rect(RoomNode(0, 0), RoomNode(1, 1)))
            .addRoom(RoomType.BEDROOM, rect(RoomNode(1, 0), RoomNode(2, 1)))
        val onSecond = s.selectStorey(2).addRoom(RoomType.LIVING, rect(RoomNode(0, 0), RoomNode(2, 2)))

        val t = q.compute(onSecond)
        assertEquals(2, t.storeys.size)
        // Storey 1: 20 m2 bathroom + 20 m2 bedroom.
        assertEquals(40.0, t.storeys[0].areaM2, 1e-9)
        assertEquals(1, t.storeys[0].bathrooms)
        // Storey 2: the whole 10.00 x 8.00 living room.
        assertEquals(80.0, t.storeys[1].areaM2, 1e-9)
        assertEquals(0, t.storeys[1].bathrooms)
    }

    @Test
    fun `a storey with no structural depth still reports its areas while its column row is short`() {
        // The area is geometry from his spans, so it prints; the structural depth only gates the column design, and
        // the column row names the storey that stopped it. One blocked figure, one real one, both stated.
        val q = PlanQuantities(CalculatorEngine(mockk(relaxed = true)))
        val col = ColumnTypeDef("CT1", "COL 300x600", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
        val s = PlanState(
            grid = grid,
            storeys = listOf(Storey(1, 3000.0, null)),
            activeStoreyId = 1,
            columnTypes = listOf(col)
        ).addRoom(RoomType.BATHROOM, rect(RoomNode(0, 0), RoomNode(1, 1)))
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)

        val t = q.compute(s)
        // The room's area is there.
        assertEquals(20.0, t.storeys[0].areaM2, 1e-9)
        assertEquals(1, t.storeys[0].bathrooms)
        // The column's steel is not, and the row names the storey.
        val row = t.elements.single { it.kind == PlanElementKind.COLUMN }
        assertEquals(0.0, row.bbsSteelKg, 0.0)
        assertTrue(row.reason!!.contains("storey 1"))
        // Its volumes are still there: the section over the storey height.
        assertEquals(0.54, row.concreteM3, 1e-9)
    }

    @Test
    fun `a plan with no storey carries no areas`() {
        val q = PlanQuantities(CalculatorEngine(mockk(relaxed = true)))
        val t = q.compute(PlanState(grid = grid))
        assertTrue(t.storeys.isEmpty())
    }
}
