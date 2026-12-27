// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The formwork row measures the member it is written for, or says it cannot.
 *
 * The case that matters is the one that used to print a number: a saved design with no dimensions.
 * The project BOQ answered that with a per-type factor on the stored concrete volume, so the column
 * in [columnFacesAreTheFourFaces] printed 1671 m2 of formwork for four faces measuring 3.6 m2, and a
 * slab with no panel dimensions printed 6.67 m2 whatever its size. Every test below asserts a
 * measurement from dimensions or a stated absence, so none of them can pass on a fabricated area.
 */
class FormworkTakeoffTest {

    private fun areaOf(quantity: FormworkTakeoff.Quantity): Double {
        assertTrue("expected a measured area, got $quantity", quantity is FormworkTakeoff.Quantity.Measured)
        return (quantity as FormworkTakeoff.Quantity.Measured).areaM2
    }

    private fun assertNotAvailable(quantity: FormworkTakeoff.Quantity) {
        assertTrue("expected NOT AVAILABLE, got $quantity", quantity is FormworkTakeoff.Quantity.NotAvailable)
        assertEquals(
            FormworkTakeoff.NO_DIMENSIONS,
            (quantity as FormworkTakeoff.Quantity.NotAvailable).reason
        )
    }

    @Test
    fun aColumnsLengthIsRecoveredFromItsOwnVolumeAndSection() {
        // The engine's column volume is b d L. 0.36 m3 over 300 x 300 mm is 4000 mm, and the four faces follow from it:
        // 2 (300 + 300) x 4000 = 4.8 m2. This is what lets a saved column, which carries no height, be measured at all.
        assertEquals(4000.0, FormworkTakeoff.columnLengthFromItsOwnVolume(0.36, 300.0, 300.0), 1e-9)
        assertEquals(4.8, areaOf(FormworkTakeoff.columnFaces(300.0, 300.0,
            FormworkTakeoff.columnLengthFromItsOwnVolume(0.36, 300.0, 300.0))), 1e-9)
        // Nothing to invert: no volume or no section means no length, and no area follows from it.
        assertEquals(0.0, FormworkTakeoff.columnLengthFromItsOwnVolume(0.0, 300.0, 300.0), 0.0)
        assertEquals(0.0, FormworkTakeoff.columnLengthFromItsOwnVolume(0.36, 0.0, 300.0), 0.0)
        assertEquals(0.0, FormworkTakeoff.columnLengthFromItsOwnVolume(0.36, 300.0, 0.0), 0.0)
        assertNotAvailable(FormworkTakeoff.columnFaces(300.0, 300.0,
            FormworkTakeoff.columnLengthFromItsOwnVolume(0.0, 300.0, 300.0)))
    }

    @Test
    fun columnFacesAreTheFourFaces() {
        // 300 x 300 mm over 3000 mm: 2 (0.3 + 0.3) x 3.0 = 3.6 m2. The measured path this replaces
        // divided the height by 1000 and the product by 1e6, and answered 0.0036 m2 for the same column.
        assertEquals(3.6, areaOf(FormworkTakeoff.columnFaces(300.0, 300.0, 3000.0)), 1e-9)
    }

    @Test
    fun beamSidesAndSoffitAreTwoSidesPlusTheSoffit() {
        // 250 x 600 mm over 5.0 m: (2 x 0.6 + 0.25) x 5.0 = 7.25 m2.
        assertEquals(7.25, areaOf(FormworkTakeoff.beamSidesAndSoffit(250.0, 600.0, 5.0)), 1e-9)
    }

    @Test
    fun footingSidesAndBottomAreFourSidesPlusTheBase() {
        // 2000 x 2000 x 500 mm: 2 (2.0 + 2.0) x 0.5 + 2.0 x 2.0 = 4.0 + 4.0 = 8.0 m2.
        assertEquals(8.0, areaOf(FormworkTakeoff.footingSidesAndBottom(2000.0, 2000.0, 500.0)), 1e-9)
    }

    @Test
    fun slabSoffitIsThePanel() {
        assertEquals(20.0, areaOf(FormworkTakeoff.slabSoffit(5.0, 4.0)), 1e-9)
    }

    @Test
    fun aMemberMissingOneDimensionIsNotMeasured() {
        // One zero in each shape: the row states the absence instead of measuring the rest.
        assertNotAvailable(FormworkTakeoff.slabSoffit(5.0, 0.0))
        assertNotAvailable(FormworkTakeoff.columnFaces(300.0, 0.0, 3000.0))
        assertNotAvailable(FormworkTakeoff.columnFaces(300.0, 300.0, 0.0))
        assertNotAvailable(FormworkTakeoff.beamSidesAndSoffit(250.0, 600.0, 0.0))
        assertNotAvailable(FormworkTakeoff.footingSidesAndBottom(2000.0, 2000.0, 0.0))
    }

    @Test
    fun noShapeMeasuresAnythingFromAnEmptyDesign() {
        assertNotAvailable(FormworkTakeoff.slabSoffit(0.0, 0.0))
        assertNotAvailable(FormworkTakeoff.columnFaces(0.0, 0.0, 0.0))
        assertNotAvailable(FormworkTakeoff.beamSidesAndSoffit(0.0, 0.0, 0.0))
        assertNotAvailable(FormworkTakeoff.footingSidesAndBottom(0.0, 0.0, 0.0))
    }

    @Test
    fun aColumnIsNotMeasuredAsAVolumeFactor() {
        // The deleted fallback was 4 V^(2/3) x 1000 with V = 0.27 m3, which is 1671 m2 for this column.
        // The measured four faces are 3.6 m2, and the two answers cannot both be right.
        val measured = areaOf(FormworkTakeoff.columnFaces(300.0, 300.0, 3000.0))
        assertTrue("a column's formwork cannot exceed a square metre per 10 mm of its own perimeter-height",
            measured < 100.0)
        assertEquals(3.6, measured, 1e-9)
    }
}
