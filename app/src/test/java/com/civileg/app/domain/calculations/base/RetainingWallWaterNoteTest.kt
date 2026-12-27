package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sheet says where the water was, and says nothing on a dry wall.
 *
 * The sheet drew the water line and appended the water's part of the thrust without ever stating the depth, so a reader
 * had to scale a line off the drawing to know what the wall was designed for.
 */
class RetainingWallWaterNoteTest {

    @Test
    fun aWetWallGetsTheDepthInWords() {
        val note = RetainingWallWaterNote.of(2.0, 4.0)!!
        assertTrue("the depth is stated: " + note, note.contains("2.00 m"))
        assertTrue("and it says what it affects: " + note, note.contains("thrust"))
    }

    @Test
    fun aDryWallGetsNothingAtAll() {
        // H + 1.0 is the derived default for a dry wall: below the base, so there is no water in the design.
        assertNull("a depth past the base is a dry wall", RetainingWallWaterNote.of(5.0, 4.0))
        assertNull("and so is a depth of zero", RetainingWallWaterNote.of(0.0, 4.0))
    }
}
