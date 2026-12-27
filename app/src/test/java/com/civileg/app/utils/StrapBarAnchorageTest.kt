package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hand arithmetic, written out, for the length a strap bar has at each pad face.
 *
 * Pad 1 is flush with the property line with its column on it, so the bar's length there is the pad's length less the
 * column depth less the cover. Pad 2 is centred on its column, so its length is half the pad's length less half the
 * column depth, less the cover. The shorter of the two governs, because the same bar has both ends.
 */
class StrapBarAnchorageTest {

    @Test fun padTwoGovernsWhenPadOneIsLong() {
        // pad 1: 2000 - 400 - 75 = 1525 mm. pad 2: (2400 - 600)/2 - 75 = 900 - 75 = 825 mm.
        val r = StrapBarAnchorage.atPadFaces(
            pad1LengthMm = 2000.0, col1DepthMm = 400.0,
            pad2LengthMm = 2400.0, col2DepthMm = 600.0, coverMm = 75.0
        )
        assertEquals(1525.0, r.atPad1Mm, 1e-9)
        assertEquals(825.0, r.atPad2Mm, 1e-9)
        assertEquals(825.0, r.availableMm, 1e-9)
        assertEquals("pad 2 face", r.governingFace)
    }

    @Test fun padOneGovernsWhenItIsTheShorterProjection() {
        // pad 1: 1500 - 500 - 75 = 925 mm. pad 2: (3000 - 400)/2 - 75 = 1300 - 75 = 1225 mm.
        val r = StrapBarAnchorage.atPadFaces(1500.0, 500.0, 3000.0, 400.0, 75.0)
        assertEquals(925.0, r.atPad1Mm, 1e-9)
        assertEquals(1225.0, r.atPad2Mm, 1e-9)
        assertEquals(925.0, r.availableMm, 1e-9)
        assertEquals("pad 1 face", r.governingFace)
    }

    @Test fun aTieNamesPadOneSoTheLabelDoesNotMoveWithTheArithmetic() {
        // pad 1: 1600 - 500 - 75 = 1025 mm. pad 2: (2600 - 400)/2 - 75 = 1100 - 75 = 1025 mm.
        val r = StrapBarAnchorage.atPadFaces(1600.0, 500.0, 2600.0, 400.0, 75.0)
        assertEquals(1025.0, r.atPad1Mm, 1e-9)
        assertEquals(1025.0, r.atPad2Mm, 1e-9)
        assertEquals(1025.0, r.availableMm, 1e-9)
        assertEquals("pad 1 face", r.governingFace)
    }

    @Test fun aPadAsDeepAsItsColumnLeavesNothingToDevelop() {
        // pad 1: 1200 - 1200 - 75 = -75 mm: the column face is the pad face, so there is no length there at all.
        val r = StrapBarAnchorage.atPadFaces(1200.0, 1200.0, 2000.0, 400.0, 75.0)
        assertEquals(-75.0, r.atPad1Mm, 1e-9)
        assertEquals("pad 1 face", r.governingFace)
    }
}
