package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The once-only guard counts places on the page, not sightings of them.
 *
 * The dump writes one line per sighting, and the walk sees an element once for every viewport it passes through.
 * Counting lines therefore answered a different question from the one the guard asks, and on the flat slab page it
 * read the members sentence as eight rows because it was sighted at eight offsets in two states. These cases are the
 * three shapes that produced it: the same element seen many times, a clipped copy beside its whole copy, and a page
 * that genuinely prints the row twice, which must still fail.
 */
class PageDumpRowsCountTest {

    private val wanted = listOf("Members: 8")

    /** One element, eight offsets, one place: the node's own coordinates do not move with the viewport. */
    @Test
    fun oneElementSeenAtEightOffsetsIsOnePlace() {
        val dump = (0 until 8).joinToString("\n") { "top=412 left=96 Members: 8" }
        assertEquals(1, PageDumpRows.countAtPositions(dump, wanted))
    }

    /** A clipped copy and the whole copy of one string are one place, not two: the cap is not part of the text. */
    @Test
    fun clippedCopyAndWholeCopyAreOnePlace() {
        val dump = "top=412 left=96 Members: 8\n" +
            "top=412 left=96 Members: 8 [+1 more]"
        assertEquals(1, PageDumpRows.countAtPositions(dump, wanted))
    }

    /** A page that prints the row twice has two places, and the guard must still fail on it. */
    @Test
    fun genuineSecondRowIsTwoPlaces() {
        val dump = "top=412 left=96 Members: 8\n" +
            "top=812 left=96 Members: 8"
        assertEquals(2, PageDumpRows.countAtPositions(dump, wanted))
    }

    /** A longer text that merely contains the literal is a different row, and is not a second sighting of this one. */
    @Test
    fun aLongerTextMentioningItIsNotASecondPlace() {
        val dump = "top=412 left=96 Members: 8\n" +
            "top=512 left=96 Members: 8 per panel, from the schedule"
        assertEquals(1, PageDumpRows.countAtPositions(dump, wanted))
    }

    /** A sighting whose node reported no bounds has no place; the dump keeps it and marks it for the reader. */
    @Test
    fun anEntryWithNoBoundsIsNotAPlace() {
        val dump = "bounds=missing Members: 8"
        assertEquals(0, PageDumpRows.countAtPositions(dump, wanted))
    }
}
