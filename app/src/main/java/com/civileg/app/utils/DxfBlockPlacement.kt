// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * Where a block's contents go when an entity places them.
 *
 * Two entity types place a block and they do not mean the same thing by the same group codes:
 *
 * - An INSERT carries an insertion point (10/20), x and y scales (41/42) and a rotation (50), and its block is written
 *   in the block's own coordinates.
 * - A DIMENSION names a block that is already written in the sheet's coordinates. Its 41 is not a scale and its 42 is
 *   the measured value, which for the retaining wall's sheet was 450, 300, 750, 1500, 350, 2650 and 3000 - the lengths
 *   being dimensioned. Read as a y-scale, as it was, each dimension's block was multiplied by its own measurement and
 *   the drawing's extents ran to y = -1,025,250: 118 times taller than it is wide, a raster of 2000 x 226,716, and the
 *   out-of-memory that killed the report. The 50 on a dimension is the dimension's own rotation, and its block is
 *   already turned, so applying it would turn it twice.
 *
 * A placement is therefore decided here, once, from the entity's type and its codes, and both the parser and its test
 * read the same decision.
 */
object DxfBlockPlacement {

    data class Placement(val dx: Double, val dy: Double, val scaleX: Double, val scaleY: Double, val rotationDeg: Double)

    /** The placement for [type] (INSERT or DIMENSION) whose group codes are [code]. */
    fun of(type: String, code: (String) -> String?): Placement {
        if (type == "DIMENSION") return Placement(0.0, 0.0, 1.0, 1.0, 0.0)
        return Placement(
            dx = code("10")?.toDoubleOrNull() ?: 0.0,
            dy = code("20")?.toDoubleOrNull() ?: 0.0,
            scaleX = code("41")?.toDoubleOrNull() ?: 1.0,
            scaleY = code("42")?.toDoubleOrNull() ?: 1.0,
            rotationDeg = code("50")?.toDoubleOrNull() ?: 0.0
        )
    }
}
