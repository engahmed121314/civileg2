package com.civileg.app.domain.drawing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The palette's own rules, asserted rather than commented.
 *
 * The ACI table is reproduced here as the eight rows the palette uses, so the test fails if a colour's index and RGB
 * stop agreeing with the table - a renderer that draws the index and one that draws the RGB would then print two
 * different colours for one mark.
 */
class SheetBarColourTest {
    /** The eight indices the palette uses, with the RGB the AutoCAD Color Index fixes for them. */
    private val aci = mapOf(
        1 to Triple(255, 0, 0),
        2 to Triple(255, 255, 0),
        3 to Triple(0, 255, 0),
        4 to Triple(0, 255, 255),
        5 to Triple(0, 0, 255),
        6 to Triple(255, 0, 255),
        30 to Triple(255, 127, 0),
        110 to Triple(0, 255, 127)
    )

    /** Index aliases: the head of each hue group repeats the base hue, so these pairs print identically. */
    private val aliases = listOf(1 to 10, 2 to 50, 3 to 90, 4 to 130, 5 to 170, 6 to 210)

    @Test fun `every colour is the RGB its index fixes in the table`() {
        for (c in SheetBarColour.ALL) {
            val want = aci[c.index] ?: error("index ${c.index} is not one the test carries")
            assertEquals("${c.name} red", want.first, c.red)
            assertEquals("${c.name} green", want.second, c.green)
            assertEquals("${c.name} blue", want.third, c.blue)
        }
    }

    @Test fun `no two colours print the same`() {
        val all = SheetBarColour.ALL
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i]; val b = all[j]
            assertTrue("${a.name} and ${b.name} are the same colour", a.red != b.red || a.green != b.green || a.blue != b.blue)
        }
    }

    @Test fun `the list carries no aliased pair`() {
        val indices = SheetBarColour.ALL.map { it.index }.toSet()
        for ((base, alias) in aliases) {
            assertTrue("indices $base and $alias print identically and both are in the palette",
                !(base in indices && alias in indices))
        }
    }

    @Test fun `cool is bottom and warm is top, and both lead with the office convention`() {
        assertEquals("cyan", SheetBarColour.forMark(0, top = false).name)
        assertEquals("magenta", SheetBarColour.forMark(0, top = true).name)
        assertEquals("green", SheetBarColour.forMark(1, top = false).name)
        assertEquals("red", SheetBarColour.forMark(1, top = true).name)
    }

    @Test fun `a fifth mark on one face wraps rather than inventing a colour`() {
        assertEquals(SheetBarColour.forMark(0, top = false), SheetBarColour.forMark(4, top = false))
    }
}
