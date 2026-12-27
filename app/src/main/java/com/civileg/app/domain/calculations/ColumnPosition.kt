// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import kotlin.math.max
import kotlin.math.min

/**
 * Where a column sits relative to the panel, slab or footing edge.
 *
 * One physical fact, one name. The column page asks the engineer for it; the flat slab page takes it from the
 * panel type it already has. Each code writes the same three positions with its own factor, and both factors live
 * here so nothing else in the app decides which position a column is in:
 *  - ECP 203-2025 Eq 4-46-a: alpha = 4 interior, 3 edge, 2 corner.
 *  - ACI 318M-14 / SBC 304-CR-18 22.6.5.3: alpha_s = 40 interior, 30 edge, 20 corner, read in the
 *    SBC 304-CR-18 file; 22.6.5.2 and Table 22.6.5.2 carry the vc formula those factors go into.
 */
enum class ColumnPosition(val ecpAlpha: Double, val aciAlphaS: Double) {
    INTERIOR(4.0, 40.0),
    EDGE(3.0, 30.0),
    CORNER(2.0, 20.0)
}

/**
 * The position input: where the column sits, and for an edge or corner column the clear distance in mm from the
 * column face to the free edge.
 *
 * There is no default position. A caller that has not asked the engineer where the column sits cannot pass one,
 * and a page never inherits a value the engineer did not set on that page.
 *
 * [edgeOffsetMm] is null when the position is [ColumnPosition.INTERIOR], and also when an edge or corner column's
 * distance was not entered. The second case is not silently treated as a full perimeter: the punching check
 * reports that it was not evaluated and why.
 */
data class ColumnPlacement(
    val position: ColumnPosition,
    val edgeOffsetMm: Double? = null
) {
    /** The distance to the free edge, or null when it is not needed or was not entered. */
    val offsetMm: Double?
        get() = if (position == ColumnPosition.INTERIOR) null else edgeOffsetMm?.takeIf { it > 0.0 }

    /** True when the position needs a free-edge distance that was not entered. */
    val missingOffset: Boolean
        get() = position != ColumnPosition.INTERIOR && offsetMm == null
}

/**
 * The critical punching perimeter at d/2 from the loaded area, cut where a free edge is nearer than d/2.
 *
 * d/2 from a face that stands [ColumnPlacement.edgeOffsetMm] from the free edge reaches past that edge when the
 * offset is below d/2, so the perimeter follows the free edge instead of a line outside the slab. With a the
 * shorter loaded-area side, b the longer one and e the clear distance to the free edge:
 *   edge   : bo = 2 a + b + 2 d + 2 e
 *   corner : bo = a + b + d + 2 e
 * Both meet the untruncated three-sided and two-sided perimeters at e = d/2 (edge 2 a + b + 3 d, corner
 * a + b + 2 d) and the full perimeter stands beyond that, where the d/2 outline no longer reaches the free edge.
 *
 * SBC 304-CR-18 22.6.4.1 states the basis: the critical section is located so that bo is a minimum, but need not be
 * closer than d/2 to an edge or corner. The truncated perimeters above are that minimum.
 *
 * Nothing in the page says which face the free edge faces, so the free edge is taken perpendicular to the SHORTER
 * side. That is the orientation that gives the smaller perimeter, and so the smaller capacity; the assumption is
 * printed with the row rather than left implicit.
 */
object PunchingPerimeter {

    fun truncated(
        fullPerimeterMm: Double,
        sideAMm: Double,
        sideBMm: Double,
        dMm: Double,
        placement: ColumnPlacement
    ): Double {
        val e = placement.offsetMm ?: return fullPerimeterMm
        if (placement.position == ColumnPosition.INTERIOR) return fullPerimeterMm
        if (!(dMm > 0.0) || e > dMm / 2.0) return fullPerimeterMm
        val a = min(sideAMm, sideBMm)
        val b = max(sideAMm, sideBMm)
        return when (placement.position) {
            ColumnPosition.INTERIOR -> fullPerimeterMm
            ColumnPosition.EDGE -> 2.0 * a + b + 2.0 * dMm + 2.0 * e
            ColumnPosition.CORNER -> a + b + dMm + 2.0 * e
        }
    }

    /** The sentence printed beside a truncated perimeter, or null when the full perimeter stands. */
    fun note(placement: ColumnPlacement, dMm: Double): String? {
        val e = placement.offsetMm ?: return null
        if (placement.position == ColumnPosition.INTERIOR || e > dMm / 2.0) return null
        return "The free edge is ${"%.0f".format(e)} mm from the column face, within d/2 = ${"%.0f".format(dMm / 2.0)} mm, " +
            "so the critical perimeter follows the free edge. The free edge is taken perpendicular to the shorter side, " +
            "which gives the smaller perimeter."
    }
}
