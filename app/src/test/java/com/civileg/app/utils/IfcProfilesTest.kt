// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The numbers the IFC writer may put in a model: the design's own, or none.
 *
 * IfcWriter needs an Android Context and cannot be instantiated in a JVM test, so the decisions it makes are here,
 * taking primitives, and the writer calls them.
 */
class IfcProfilesTest {

    @Test
    fun `a twelve millimetre bar is written as a six millimetre radius, not a twelve millimetre one`() {
        // IFCCIRCLEPROFILEDEF's dimension is a Radius. The writer passed the diameter straight through, so a Ø12 bar
        // reached the model as Ø24 - a wrong size, not a missing one.
        val diameter = IfcProfiles.barDiameterMm(doubleArrayOf(12.0))!!
        assertEquals(12.0, diameter, 1e-9)
        assertEquals(6.0, IfcProfiles.circleRadiusMm(diameter), 1e-9)
    }

    @Test
    fun `a bar whose profile states no diameter is refused instead of becoming twelve millimetres`() {
        assertNull(IfcProfiles.barDiameterMm(null))
        assertNull(IfcProfiles.barDiameterMm(doubleArrayOf()))
        assertNull(IfcProfiles.barDiameterMm(doubleArrayOf(0.0)))
        assertNull(IfcProfiles.barDiameterMm(doubleArrayOf(-12.0)))
        assertNull(IfcProfiles.barDiameterMm(doubleArrayOf(Double.NaN)))
        assertNull(IfcProfiles.barDiameterMm(doubleArrayOf(Double.POSITIVE_INFINITY)))
    }

    @Test
    fun `a profile with the dimensions its entity needs is written`() {
        assertTrue(IfcProfiles.statesDimensions(doubleArrayOf(300.0, 500.0), 2))
        assertTrue(IfcProfiles.statesDimensions(doubleArrayOf(12.0), 1))
        assertTrue(IfcProfiles.statesDimensions(doubleArrayOf(400.0, 200.0, 8.0, 13.0), 4))
    }

    @Test
    fun `a profile without them is refused rather than completed with a rectangle nothing designed`() {
        // The writer used to substitute a 300 x 500 rectangle for any element with no profile.
        assertFalse(IfcProfiles.statesDimensions(null, 2))
        assertFalse(IfcProfiles.statesDimensions(doubleArrayOf(), 2))
        assertFalse(IfcProfiles.statesDimensions(doubleArrayOf(300.0), 2))
        assertFalse(IfcProfiles.statesDimensions(doubleArrayOf(300.0, Double.NaN), 2))
    }
}
