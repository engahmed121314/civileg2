package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The starting layout is built from the raft the user entered and a spacing he states, and it is geometry only.
 *
 * One spacing serves both directions because the count in each direction follows from that direction's own
 * dimension, which is why this patch adds one input and not two. What the grid must never carry is a size or a
 * load: those are his to state, and a layout that arrives with loads in it is the defect the previous patch
 * removed from the page.
 */
class RaftStartingGridTest {

    @Test
    fun `a square raft at a stated spacing gives a centred grid`() {
        val grid = RaftFormParser.startingGrid("6000", "6000", "2000")!!
        assertEquals("three columns each way at 2000 on a 6000 raft", 9, grid.size)
        assertEquals(
            listOf("1500", "3000", "4500", "1500", "3000", "4500", "1500", "3000", "4500"),
            grid.map { it.x }
        )
        assertEquals(
            listOf("1500", "1500", "1500", "3000", "3000", "3000", "4500", "4500", "4500"),
            grid.map { it.y }
        )
    }

    @Test
    fun `a rectangular raft needs no second spacing, because each direction counts its own dimension`() {
        // 6000 / 2000 = 3 across, 3000 / 2000 = 1.5 which rounds to 2 up. One input, two counts.
        val grid = RaftFormParser.startingGrid("6000", "3000", "2000")!!
        assertEquals(6, grid.size)
        assertEquals(listOf("1500", "3000", "4500"), grid.map { it.x }.distinct())
        assertEquals(listOf("1000", "2000"), grid.map { it.y }.distinct())
    }

    @Test
    fun `the grid carries no size and no load`() {
        val grid = RaftFormParser.startingGrid("6000", "6000", "2000")!!
        assertTrue("a size the user did not enter must not arrive with the grid",
            grid.all { it.w.isBlank() && it.d.isBlank() })
        assertTrue("and neither must a load", grid.all { it.pu.isBlank() && it.ps.isBlank() })
    }

    @Test
    fun `a missing or unusable input generates nothing rather than a guess`() {
        assertNull(RaftFormParser.startingGrid("", "6000", "2000"))
        assertNull(RaftFormParser.startingGrid("6000", "", "2000"))
        assertNull(RaftFormParser.startingGrid("6000", "6000", ""))
        assertNull(RaftFormParser.startingGrid("6000", "6000", "0"))
        assertNull(RaftFormParser.startingGrid("6000", "6000", "abc"))
    }
}
