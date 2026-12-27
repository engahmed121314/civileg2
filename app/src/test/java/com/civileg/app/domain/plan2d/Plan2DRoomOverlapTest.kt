// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two rooms cannot cover the same floor area, because a storey's area is the sum of its rooms.
 *
 * An overlap is a wrong number reaching every reader downstream: the storey's area, the bathrooms count, and any
 * price built on either. Nothing on the page could show it - both rooms are drawn, both areas are printed, and the
 * total simply reads high - so the overlap is refused where it would be created.
 *
 * Sharing an edge or a single corner node is what a plan is made of and is not an overlap: rooms are drawn on the
 * same grid lines and neighbouring rooms share them.
 */
class Plan2DRoomOverlapTest {

    private val grid = GridSpec(listOf(5000.0, 5000.0, 5000.0), listOf(4000.0, 4000.0, 4000.0))

    private fun plan(): PlanState = PlanState(grid = grid).addStorey(3000.0, 600.0)

    private fun n(i: Int, j: Int) = RoomNode(i, j)

    @Test
    fun `a second room over the same bay is refused, and the storey keeps one room`() {
        val once = plan().addRoom(RoomType.BEDROOM, listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))
        val twice = once.addRoom(RoomType.BATHROOM, listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))

        assertEquals(1, twice.rooms.size)
        assertEquals(RoomType.BEDROOM, twice.rooms.single().type)
    }

    @Test
    fun `a room half over another room is refused`() {
        val once = plan().addRoom(RoomType.LIVING, listOf(n(0, 0), n(2, 0), n(2, 1), n(0, 1)))
        val twice = once.addRoom(RoomType.KITCHEN, listOf(n(1, 0), n(3, 0), n(3, 1), n(1, 1)))

        assertEquals(1, twice.rooms.size)
    }

    @Test
    fun `rooms side by side that share an edge are both kept`() {
        val p = plan()
            .addRoom(RoomType.BEDROOM, listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))
            .addRoom(RoomType.BATHROOM, listOf(n(1, 0), n(2, 0), n(2, 1), n(1, 1)))

        assertEquals(2, p.rooms.size)
        // Two 5000 x 4000 bays, one room each: 20 m2 apiece, and the storey total is their sum.
        assertEquals(40.0, p.rooms.map { p.roomAreaM2(it) }.sum(), 1e-9)
    }

    @Test
    fun `rooms that touch only at one corner node are both kept`() {
        val p = plan()
            .addRoom(RoomType.BEDROOM, listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))
            .addRoom(RoomType.STORAGE, listOf(n(1, 1), n(2, 1), n(2, 2), n(1, 2)))

        assertEquals(2, p.rooms.size)
    }

    @Test
    fun `a room wholly inside another is refused`() {
        // The outer room covers bays 0-2 on both axes; the inner one sits on the middle node and has no edge crossing
        // the outer one's edges, so only the containment test can catch it.
        val once = plan().addRoom(RoomType.LIVING, listOf(n(0, 0), n(3, 0), n(3, 3), n(0, 3)))
        val twice = once.addRoom(RoomType.STORAGE, listOf(n(1, 1), n(2, 1), n(2, 2), n(1, 2)))

        assertEquals(1, twice.rooms.size)
    }

    @Test
    fun `an L-shaped room over a rectangle is refused`() {
        val rectangle = plan().addRoom(RoomType.LIVING, listOf(n(0, 0), n(2, 0), n(2, 1), n(0, 1)))
        // An L whose foot stands on the rectangle's first bay: it covers x 0-1, y 0-2, and the rectangle covers
        // x 0-2, y 0-1, so the two share the ground of the first bay.
        val ell = listOf(n(0, 0), n(1, 0), n(1, 2), n(3, 2), n(3, 3), n(0, 3))

        assertEquals(1, rectangle.addRoom(RoomType.OTHER, ell).rooms.size)
    }

    @Test
    fun `rooms on different storeys are not compared`() {
        val p = plan().addRoom(RoomType.BEDROOM, listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))
        val second = p.addStorey(3300.0, 600.0).selectStorey(p.storeys.first().id + 1)
        val withRoom = second.addRoom(RoomType.BEDROOM, listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))

        assertEquals(1, withRoom.storeys.first { it.id == p.storeys.first().id }.rooms.size)
        assertEquals(1, withRoom.storeys.first { it.id == p.storeys.first().id + 1 }.rooms.size)
    }

    @Test
    fun `the page can name the room it refused against`() {
        val p = plan().addRoom(RoomType.BEDROOM, listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))

        val clash = p.conflictingRoom(listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))
        assertEquals("the room already on that floor is the one named", RoomType.BEDROOM, clash?.type)
        assertEquals(p.rooms.single().id, clash?.id)
        assertEquals("a room on a free bay has nothing to clash with", null,
            p.conflictingRoom(listOf(n(1, 0), n(2, 0), n(2, 1), n(1, 1))))
    }

    @Test
    fun `a room whose corner left the grid is not claimed to overlap anything`() {
        val p = plan().addRoom(RoomType.BEDROOM, listOf(n(0, 0), n(2, 0), n(2, 1), n(0, 1)))
        val smaller = p.withGrid(GridSpec(listOf(5000.0), listOf(4000.0, 4000.0))).state
        val stranded = smaller.rooms.single()
        val other = Room(99, RoomType.STORAGE, listOf(n(0, 0), n(1, 0), n(1, 1), n(0, 1)))

        assertFalse("a room with no position on the grid cannot be measured for overlap",
            smaller.grid.roomsOverlap(stranded, other))
        assertTrue(smaller.roomsOffGrid.isNotEmpty())
    }
}
