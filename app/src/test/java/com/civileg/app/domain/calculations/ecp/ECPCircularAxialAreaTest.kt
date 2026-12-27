// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 4-12-a forms Ac from the concrete area of the section. For a circular section that area is pi D^2 / 4,
 * not D x D, and both uses of the equation - the capacity it gives and the steel it demands - take their area from it.
 *
 * These are hand numbers, not engine numbers: the arithmetic is in each case, so a reader can repeat it.
 */
class ECPCircularAxialAreaTest {

    private val column = ECPColumn(40.0)

    @Test
    fun `a circular section's axial capacity is formed on its own area, not on D x D`() {
        val r = column.calculateReinforcement(30.0, 420.0, 600.0, 600.0, 1000.0, 0.0, 0.0, LoadCombination.DEAD_LIVE, true)
        assertEquals("ten 20 mm bars is the steel the hand number below uses", 3141.59, r.astProvided, 0.5)
        // Hand: Ac = pi x 300^2 = 282 743.34 mm2; As = 3 141.59; Ac - As = 279 601.75.
        //       0.35 x 30 x 279 601.75 = 2 935 818 N; 0.67 x 420 x 3 141.59 = 884 043 N; total 3 819 861 N = 3819.86 kN.
        //       1000 / 3819.86 = 0.26179.
        // On D x D the capacity would be 4631.1 kN and this ratio 0.2159 - the number this test exists to keep out.
        assertEquals(0.26179, r.utilizationRatio, 0.0005)
    }

    @Test
    fun `the axial steel Eq 4-12-a demands is formed on the same area`() {
        val r = column.calculateReinforcement(30.0, 420.0, 300.0, 300.0, 1000.0, 0.0, 0.0, LoadCombination.DEAD_LIVE, true)
        // Hand: Ac = pi x 150^2 = 70 685.83 mm2; 0.35 x 30 x 70 685.83 = 742 201 N. Each mm2 of steel adds
        //       0.67 x 420 - 0.35 x 30 = 270.9 N, so As = (1 000 000 - 742 201) / 270.9 = 951.64 mm2.
        // On D x D the demand would be 203 mm2, and the column would be built with a fifth of the steel it needs.
        assertEquals(951.64, r.astRequired, 1.0)
        assertTrue(
            "the axial demand is reported as the governing one: ${r.codeNotes}",
            r.codeNotes.any { it.contains("axial load needs As") }
        )
    }

    @Test
    fun `a rectangular section's axial capacity does not move`() {
        // The fix must not touch the rectangular path: axialDepthMm is the depth there, so the capacity is the one the
        // equation gave before it. Hand: Ac = 600 x 600 = 360 000; As = 3 216.99 (sixteen 16 mm bars); Ac - As = 356 783.01;
        //       0.35 x 30 x 356 783.01 = 3 746 222 N; 0.67 x 420 x 3 216.99 = 905 261 N; total 4 651 483 N = 4651.48 kN;
        //       1000 / 4651.48 = 0.21498.
        val r = column.calculateReinforcement(30.0, 420.0, 600.0, 600.0, 1000.0, 0.0, 0.0, LoadCombination.DEAD_LIVE, false)
        assertEquals(3216.99, r.astProvided, 0.5)
        assertEquals(0.21498, r.utilizationRatio, 0.0005)
    }
}
