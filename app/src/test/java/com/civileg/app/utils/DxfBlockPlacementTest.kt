// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a block's contents are placed by.
 *
 * An INSERT and a DIMENSION both name a block with group code 2, and nothing else about them is alike. The parser read
 * 41 and 42 as x and y scale and 50 as rotation for both, so every dimension on the retaining wall's sheet was
 * multiplied by its own measured value: 42 = 450 on the toe dimension, 300, 750, 1500, 350, 2650, 3000 on the others.
 * The drawing's extents came out at y = -1,025,250, 118 times taller than it is wide, and the raster of 2000 x 226,716
 * that followed is what ran the export out of memory.
 */
class DxfBlockPlacementTest {

    private fun codes(vararg pairs: Pair<String, String>): (String) -> String? {
        val map = pairs.toMap()
        return { c -> map[c] }
    }

    @Test
    fun aDimensionIsPlacedAtUnitScaleWhateverItsMeasuredValueSays() {
        val p = DxfBlockPlacement.of("DIMENSION", codes(
            "10" to "225", "20" to "-120",   // definition point
            "41" to "450", "42" to "450",    // the measured value, not a scale
            "50" to "90"                     // the dimension's own rotation, already in the block
        ))
        assertEquals("a dimension needs no translation", 0.0, p.dx, 0.0)
        assertEquals("a dimension needs no translation", 0.0, p.dy, 0.0)
        assertEquals("41 is not an x scale on a dimension", 1.0, p.scaleX, 0.0)
        assertEquals("42 is the measured value, not a y scale", 1.0, p.scaleY, 0.0)
        assertEquals("50 is the dimension's rotation, already applied", 0.0, p.rotationDeg, 0.0)
    }

    @Test
    fun anInsertStillTakesItsPointScaleAndRotation() {
        val p = DxfBlockPlacement.of("INSERT", codes(
            "10" to "120", "20" to "45", "41" to "2", "42" to "3", "50" to "90"
        ))
        assertEquals(120.0, p.dx, 0.0)
        assertEquals(45.0, p.dy, 0.0)
        assertEquals(2.0, p.scaleX, 0.0)
        assertEquals(3.0, p.scaleY, 0.0)
        assertEquals(90.0, p.rotationDeg, 0.0)
    }

    @Test
    fun anInsertWithNoScaleCodesIsPlacedAsWritten() {
        val p = DxfBlockPlacement.of("INSERT", codes("10" to "0", "20" to "0"))
        assertEquals(1.0, p.scaleX, 0.0)
        assertEquals(1.0, p.scaleY, 0.0)
        assertEquals(0.0, p.rotationDeg, 0.0)
    }
}
