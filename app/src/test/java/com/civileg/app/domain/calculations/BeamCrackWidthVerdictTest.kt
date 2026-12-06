package com.civileg.app.domain.calculations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam's crack-width verdict. A width that was never computed is not a pass: checkCrackWidth
 * returns a zero width against the allowable when there is no provided steel, and 0 <= allowable
 * read as safe before this function existed.
 */
class BeamCrackWidthVerdictTest {

    @Test
    fun computedWidthWithinTheLimitPasses() {
        assertTrue(BeamDesignEngine.crackWidthVerdict(0.22, 0.30, 1200.0))
    }

    @Test
    fun computedWidthOverTheLimitFails() {
        assertFalse(BeamDesignEngine.crackWidthVerdict(0.41, 0.30, 1200.0))
    }

    @Test
    fun zeroWidthWithNoProvidedSteelDoesNotPass() {
        // This is the defect: checkCrackWidth returns 0.0 against 0.3 when asProvided is zero,
        // and 0.0 <= 0.3 used to read as safe.
        assertFalse(BeamDesignEngine.crackWidthVerdict(0.0, 0.30, 0.0))
    }

    @Test
    fun zeroWidthWithProvidedSteelStillPasses() {
        // A beam under no moment has a genuinely zero crack width, and minimum steel keeps
        // asProvided positive, so this must not be turned into a failure.
        assertTrue(BeamDesignEngine.crackWidthVerdict(0.0, 0.30, 900.0))
    }
}
