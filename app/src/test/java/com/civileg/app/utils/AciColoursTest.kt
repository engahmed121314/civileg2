package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A DXF names a colour by index, and the page that renders the drawing itself has to resolve it into the RGB a reader
 * sees, or a mark's colour in the file means nothing on the paper.
 *
 * The table is the standard one rather than a palette of this app's: which indices a sheet uses is the sheet's
 * decision. These tests pin the ends of the table - the nine named colours, the six greys, and the two values that name
 * no colour at all - and the property that matters for a sheet: two different indices must not resolve to one colour.
 */
class AciColoursTest {

    private fun rgb(i: Int) = AciColours.rgb(i)?.toList()

    @Test
    fun theNineNamedColoursResolveToWhatTheirNamesSay() {
        assertEquals(listOf(255, 0, 0), rgb(1))      // red
        assertEquals(listOf(255, 255, 0), rgb(2))    // yellow
        assertEquals(listOf(0, 255, 0), rgb(3))      // green
        assertEquals(listOf(0, 255, 255), rgb(4))    // cyan
        assertEquals(listOf(0, 0, 255), rgb(5))      // blue
        assertEquals(listOf(255, 0, 255), rgb(6))    // magenta
        assertEquals(listOf(255, 255, 255), rgb(7))  // white
        assertEquals(listOf(128, 128, 128), rgb(8))  // dark grey
        assertEquals(listOf(192, 192, 192), rgb(9))  // light grey
    }

    @Test
    fun byLayerByBlockAndOutOfRangeNameNoColour() {
        assertNull("0 is by block", AciColours.rgb(0))
        assertNull("256 is by layer", AciColours.rgb(256))
        assertNull("257 is past the table", AciColours.rgb(257))
        assertNull("-1 is not an index", AciColours.rgb(-1))
    }

    @Test
    fun theGreysRunFromDarkToLight() {
        val greys = (250..255).map { rgb(it)!! }
        greys.forEach { c -> assertTrue("a grey must be grey: $c", c[0] == c[1] && c[1] == c[2]) }
        assertEquals("250 is the darkest and 255 the lightest", greys.sortedBy { it[0] }, greys)
    }

    /**
     * A colour key is only a key if no two of its indices look the same, so the table has to be injective - and it
     * nearly is. Index 10 is the pure red at the head of the first hue group, and it resolves to exactly the red index
     * 1 names, and the same happens at the head of each hue group: 50 is 2's yellow, 90 is 3's green, 130 is 4's cyan,
     * 170 is 5's blue and 210 is 6's magenta. That is the table's own alias set, not an error here, and it is recorded
     * because a palette that gave one mark index 4 and another index 130 would print them the same colour while the
     * file said they differed.
     */
    @Test
    fun theTableIsInjectiveApartFromTheOneAliasItCarries() {
        val seen = HashMap<List<Int>, Int>()
        val aliases = ArrayList<String>()
        for (i in 1..255) {
            val c = rgb(i)!!
            val clash = seen.put(c, i)
            if (clash != null) aliases.add("$i=$clash")
        }
        assertEquals(
            "the indices that share a colour: the head of each hue group is the pure hue the first nine already name",
            listOf("10=1", "50=2", "90=3", "130=4", "170=5", "210=6"),
            aliases
        )
    }

    /** White on white paper is nothing: an index that would print as the page is drawn black instead. */
    @Test
    fun aColourThatWouldPrintAsThePageIsDrawnBlack() {
        assertEquals(listOf(0, 0, 0), AciColours.onPaper(7)?.toList())
        assertEquals(listOf(0, 255, 255), AciColours.onPaper(4)?.toList())
        assertNull(AciColours.onPaper(256))
    }
}
