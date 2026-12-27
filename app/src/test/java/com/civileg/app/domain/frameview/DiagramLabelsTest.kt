// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.frameview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * A diagram peak carries its sign. The defect these pin: the canvas and the PDF annotated the peak with the absolute
 * value, so hogging and sagging of equal magnitude printed the same text.
 */
class DiagramLabelsTest {

    @Test
    fun `a hogging peak keeps its minus`() {
        assertEquals("-45.52 kN.m", DiagramLabels.peak(-45.52, "kN.m"))
    }

    @Test
    fun `a sagging peak carries no sign and the same magnitude`() {
        assertEquals("45.52 kN.m", DiagramLabels.peak(45.52, "kN.m"))
    }

    /** The defect itself: these two are the numbers a reader compares at a knee and a midspan. */
    @Test
    fun `equal magnitude opposite sign are different labels`() {
        assertNotEquals(DiagramLabels.peak(-45.52, "kN.m"), DiagramLabels.peak(45.52, "kN.m"))
    }

    @Test
    fun `a negative peak above a thousand keeps its sign and loses the decimals`() {
        assertEquals("-1234 kN.m", DiagramLabels.peak(-1234.4, "kN.m"))
    }

    @Test
    fun `noise prints as a bare zero with its unit`() {
        assertEquals("0 kN", DiagramLabels.peak(-0.0004, "kN"))
    }

    /** The PDF annotates with one decimal and no unit; the same function serves it. */
    @Test
    fun `the pdf shape drops the unit and takes one decimal`() {
        assertEquals("-45.5", DiagramLabels.peak(-45.52, "", 1))
    }

    @Test
    fun `a value that is not a number prints a dash and no unit`() {
        assertEquals("-", DiagramLabels.peak(Double.NaN, "kN"))
    }
}
