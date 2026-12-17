package com.civileg.app.domain.drawing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Text blocks that stack from a cursor instead of being positioned at a y.
 *
 * The staircase report printed its Arabic block through the English verdict line because both blocks were placed at a
 * y chosen in advance. These cases hold the two properties that stop that: a block starts where the previous one ended,
 * and a block that does not fit is refused by name instead of printing over what is under it.
 */
class SheetTextStackTest {

    @Test
    fun `each block starts where the previous one ended`() {
        val stack = SheetTextStack(topMm = 100.0, bottomMm = 0.0)
        val a = stack.place("footer", listOf("BASIS", "SECOND"), lineHeightMm = 5.0, lineGapMm = 1.0) as SheetTextStack.Placement.Placed
        val b = stack.place("summary", listOf("PASS"), lineHeightMm = 5.0) as SheetTextStack.Placement.Placed

        assertEquals("the first block starts at the top", 100.0, a.block.topMm, 1e-9)
        assertEquals("two lines at 5 mm with a 1 mm gap", 11.0, a.block.heightMm, 1e-9)
        assertEquals("the second block starts where the first ended", a.block.bottomMm, b.block.topMm, 1e-9)
        assertTrue("no two blocks share a band: ${stack.overlaps()}", stack.overlaps().isEmpty())
    }

    @Test
    fun `a block that does not fit is refused by name and placed nowhere`() {
        // Room for three 10 mm lines: 30 mm. The fourth block needs 20 mm and there are 10 left.
        val stack = SheetTextStack(topMm = 30.0, bottomMm = 0.0)
        stack.place("basis", listOf("one"), lineHeightMm = 10.0)
        stack.place("checks", listOf("two"), lineHeightMm = 10.0)
        val last = stack.place("arabic", listOf("three", "four"), lineHeightMm = 10.0)

        assertTrue("the tall block must be refused: $last", last is SheetTextStack.Placement.Refused)
        val refused = last as SheetTextStack.Placement.Refused
        assertEquals("arabic", refused.name)
        assertTrue("the refusal names the block and the room: ${refused.reason}", refused.reason.contains("arabic"))
        assertTrue("the refusal says what is left: ${refused.reason}", refused.reason.contains("10.0"))
        assertEquals("a refused block is not placed", 2, stack.blocks().size)
        assertEquals("a refused block does not move the cursor", 10.0, stack.cursorMm(), 1e-9)
    }

    @Test
    fun `a smaller block still fits after a refusal`() {
        val stack = SheetTextStack(topMm = 30.0, bottomMm = 0.0)
        stack.place("basis", listOf("one"), lineHeightMm = 10.0)
        stack.place("checks", listOf("two"), lineHeightMm = 10.0)
        stack.place("arabic", listOf("three", "four"), lineHeightMm = 10.0)
        val fits = stack.place("summary", listOf("PASS"), lineHeightMm = 10.0)

        assertTrue("the one-line block still fits: $fits", fits is SheetTextStack.Placement.Placed)
        assertTrue(stack.overlaps().isEmpty())
    }

    @Test
    fun `a block taller than the whole stack is refused`() {
        val stack = SheetTextStack(topMm = 20.0, bottomMm = 0.0)
        val refused = stack.place("everything", List(5) { "line" }, lineHeightMm = 10.0)

        assertTrue(refused is SheetTextStack.Placement.Refused)
        assertTrue("nothing was placed: ${stack.blocks()}", stack.blocks().isEmpty())
    }
}
