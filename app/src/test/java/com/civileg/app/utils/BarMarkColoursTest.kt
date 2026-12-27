// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BarMarkColoursTest {

    @Test
    fun `the office pair survives - bottom cyan, top magenta`() {
        val marks = BarMarkColours.assign(listOf("B1", "B2", "T1", "T2"), topMarks = setOf("T1", "T2"))
        assertEquals("the first bottom mark is the office's cyan", BarMarkColours.BOTTOM[0], marks["B1"])
        assertEquals("the first top mark is the office's magenta", BarMarkColours.TOP[0], marks["T1"])
        assertEquals("the second bottom mark is the next cool colour", BarMarkColours.BOTTOM[1], marks["B2"])
        assertEquals("the second top mark is the next warm colour", BarMarkColours.TOP[1], marks["T2"])
    }

    @Test
    fun `the two halves share no colour, so a bottom bar and a top bar never read alike`() {
        assertTrue(
            "a colour in both halves would make a bottom mark and a top mark the same colour: " +
                BarMarkColours.BOTTOM.intersect(BarMarkColours.TOP.toSet()),
            BarMarkColours.BOTTOM.intersect(BarMarkColours.TOP.toSet()).isEmpty()
        )
    }

    @Test
    fun `every mark on one sheet gets its own colour until a half runs out`() {
        val bottom = (1..BarMarkColours.BOTTOM.size).map { "B$it" }
        val assigned = BarMarkColours.assign(bottom)
        assertEquals("one colour per mark", bottom.size, assigned.size)
        assertEquals("no two bottom marks share a colour", bottom.size, assigned.values.toSet().size)
        assertTrue("and every one of them comes from the cool half", BarMarkColours.BOTTOM.containsAll(assigned.values))
    }

    @Test
    fun `the same sheet always gets the same colours`() {
        val marks = listOf("B1", "B2", "T1", "B3")
        val first = BarMarkColours.assign(marks, topMarks = setOf("T1"))
        val second = BarMarkColours.assign(marks, topMarks = setOf("T1"))
        assertEquals("an export and the schedule beside it must agree, so the assignment cannot vary", first, second)
    }

    @Test
    fun `a mark listed twice keeps one colour and does not use a second slot`() {
        val assigned = BarMarkColours.assign(listOf("B1", "B1", "B2"))
        assertEquals(2, assigned.size)
        assertEquals(BarMarkColours.BOTTOM[0], assigned["B1"])
        assertEquals("B2 takes the second slot, not the third", BarMarkColours.BOTTOM[1], assigned["B2"])
    }

    @Test
    fun `a blank entry is not a mark`() {
        val assigned = BarMarkColours.assign(listOf("", "   ", "B1"))
        assertEquals(setOf("B1"), assigned.keys)
        assertEquals(BarMarkColours.BOTTOM[0], assigned["B1"])
    }

    @Test
    fun `a ninth mark repeats the palette rather than inventing a colour`() {
        val marks = (1..BarMarkColours.BOTTOM.size + 1).map { "B$it" }
        val assigned = BarMarkColours.assign(marks)
        assertEquals(BarMarkColours.BOTTOM[0], assigned["B${BarMarkColours.BOTTOM.size + 1}"])
        assertTrue(
            "a repeated colour still has to be one of the half's own",
            BarMarkColours.BOTTOM.contains(assigned["B${BarMarkColours.BOTTOM.size + 1}"])
        )
    }

    @Test
    fun `a top mark is never given a cool colour`() {
        val assigned = BarMarkColours.assign(listOf("T1", "B1", "T2"), topMarks = setOf("T1", "T2"))
        assertTrue(BarMarkColours.TOP.contains(assigned["T1"]))
        assertTrue(BarMarkColours.TOP.contains(assigned["T2"]))
        assertTrue(BarMarkColours.BOTTOM.contains(assigned["B1"]))
        assertNotEquals(assigned["T1"], assigned["B1"])
    }
}
