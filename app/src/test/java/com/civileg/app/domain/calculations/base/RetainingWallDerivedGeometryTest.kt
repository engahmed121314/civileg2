// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dimensions the wall page chooses for itself, and the sentence that says so.
 *
 * The page asks for a height and six soil and material values. Every dimension the design runs on comes from the height:
 * a 3 m wall is designed on a 1.50 m base with a 0.30 m stem base, a 0.25 m stem top, a 0.35 m base, a 0.45 m toe, a
 * 0.75 m heel and a water table 1.00 m below its top. None of those is entered, so each one carries a sentence saying
 * the app derived it.
 */
class RetainingWallDerivedGeometryTest {

    @Test
    fun aThreeMetreWallGetsTheProportionsTheAppHasAlwaysUsed() {
        val g = RetainingWallDerivedGeometry.forHeight(3.0)
        assertEquals(1.50, g.baseWidthM, 1e-9)
        assertEquals(0.30, g.stemBaseThicknessM, 1e-9)
        assertEquals(0.25, g.stemTopThicknessM, 1e-9)
        assertEquals(0.35, g.baseThicknessM, 1e-9)
        assertEquals(0.45, g.toeLengthM, 1e-9)
        assertEquals(0.75, g.heelLengthM, 1e-9)
        assertEquals(4.00, g.waterTableDepthM, 1e-9)
    }

    @Test
    fun theProportionsFollowTheHeightAboveItsFloors() {
        val g = RetainingWallDerivedGeometry.forHeight(6.0)
        assertEquals("0.5 x 6", 3.0, g.baseWidthM, 1e-9)
        assertEquals("0.1 x 6", 0.60, g.stemBaseThicknessM, 1e-9)
        assertEquals("0.1 x 6", 0.60, g.baseThicknessM, 1e-9)
        assertEquals("0.3 x B", 0.90, g.toeLengthM, 1e-9)
        assertEquals("B - toe - stem base", 1.50, g.heelLengthM, 1e-9)
        assertEquals("H + 1.0", 7.0, g.waterTableDepthM, 1e-9)
    }

    @Test
    fun everyDimensionCarriesASentenceInBothLanguages() {
        val g = RetainingWallDerivedGeometry.forHeight(3.0)
        assertEquals(RetainingWallDerivedGeometry.Key.values().size, g.derived.size)
        assertEquals(g.derived.size, g.notesEn.size)
        assertEquals(g.derived.size, g.notesAr.size)
        for (d in g.derived) {
            assertTrue("${d.key} has no English sentence", d.noteEn.isNotBlank())
            assertTrue("${d.key} has no Arabic sentence", d.noteAr.isNotBlank())
            assertTrue("${d.key} does not say the app derived it: ${d.noteEn}",
                d.noteEn.contains("not an entered value"))
            assertTrue("${d.key} does not say it in Arabic: ${d.noteAr}", d.noteAr.contains("مُدخلة"))
        }
    }

    @Test
    fun noDimensionCanReachThePageWithoutItsSentence() {
        val g = RetainingWallDerivedGeometry.forHeight(3.0)
        // Every value the page reads is one of the sentences' own numbers: there is no second copy to drop.
        val sentences = g.notesEn.joinToString("\n")
        for (d in g.derived) {
            val printed = String.format(java.util.Locale.US, "%.2f", d.valueM)
            assertTrue("the value $printed of ${d.key} appears in no sentence", sentences.contains(printed))
        }
        assertEquals("one sentence per dimension, no more", g.derived.size, g.notesEn.size)
    }

    @Test
    fun theHeelClosesTheBaseWidth() {
        for (h in listOf(2.0, 3.0, 4.0, 6.0, 9.0)) {
            val g = RetainingWallDerivedGeometry.forHeight(h)
            assertEquals("toe + stem base + heel must be the base width at H=$h",
                g.baseWidthM, g.toeLengthM + g.stemBaseThicknessM + g.heelLengthM, 1e-9)
        }
    }
}
