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

    /**
     * The sample on every line is what makes a sticky header one place.
     *
     * A node that stays put while the page scrolls under it reports its own top plus the scroll offset, so the same
     * label is written at a different top in every sample. On concrete_mix the declared ACI 211.1 notice was recorded
     * at seven tops and the page prints it once. Counting distinct places in the file reads that as seven; counting
     * the places within a sample reads it as one, which is what a reader sees.
     */
    @Test
    fun oneTextInSevenSamplesIsOnePlace() {
        val dump = listOf(0, 880, 1770, 2650, 3530, 4420, 5820).joinToString("\n") { offset ->
            "snap=$offset top=${5660 - offset} left=40 Members: 8"
        }
        assertEquals(1, PageDumpRows.countAtPositions(dump, wanted))
    }

    /**
     * Two rows that are on the page in every sample are two places, not one per sample.
     *
     * The pair moves with the scroll between samples, so the file holds four coordinates for two rows. The count is
     * the places in one sample, and it is two.
     */
    @Test
    fun twoPlacesInEverySampleAreTwo() {
        val dump = "snap=0 top=412 left=96 Members: 8\nsnap=0 top=812 left=96 Members: 8\n" +
            "snap=1 top=512 left=96 Members: 8\nsnap=1 top=912 left=96 Members: 8"
        assertEquals(2, PageDumpRows.countAtPositions(dump, wanted))
    }

    /** The count is the most places in any one sample, not the sum over samples: three on the page reads as three. */
    @Test
    fun theCountIsTheLargestSampleAndNotTheSum() {
        val dump = "snap=0 top=412 left=96 Members: 8\nsnap=0 top=812 left=96 Members: 8\n" +
            "snap=0 top=1112 left=96 Members: 8\n" +
            "snap=1 top=512 left=96 Members: 8\nsnap=1 top=912 left=96 Members: 8"
        assertEquals(3, PageDumpRows.countAtPositions(dump, wanted))
    }

    /**
     * A container's coordinate is not a place in any sample, and the node's own coordinate beside it still is.
     *
     * The merged text of a container is dumped at one point carrying the texts it holds, which is the shape that made
     * a pairing land anywhere. The sentinel rule drops it whether or not the line carries a sample.
     */
    @Test
    fun aContainerCoordinateInASampleIsNotAPlace() {
        val dump = "snap=0 top=0 left=0 Members: 8\nsnap=0 top=0 left=0 Loads: 12\nsnap=0 top=0 left=0 Spans: 6\n" +
            "snap=0 top=5660 left=40 Members: 8"
        assertEquals(1, PageDumpRows.countAtPositions(dump, wanted))
    }

    /** A sighting whose node reported no bounds has no place; the dump keeps it and marks it for the reader. */
    @Test
    fun anEntryWithNoBoundsIsNotAPlace() {
        val dump = "bounds=missing Members: 8"
        assertEquals(0, PageDumpRows.countAtPositions(dump, wanted))
    }
}
