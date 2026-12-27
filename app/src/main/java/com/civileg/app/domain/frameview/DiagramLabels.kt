// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.frameview

import kotlin.math.abs

/**
 * The text a force diagram prints at its peak.
 *
 * This lives outside the canvas because the sign is the whole point of the number and the canvas could not be tested
 * here. The canvas and the PDF both used to annotate the peak with the absolute value, so a knee at -45.52 kN.m and a
 * midspan at +45.52 kN.m printed the same string - on a symmetric frame, character for character the same string. The
 * picture still put the diagram on the correct side of the member; only the number lost the sign.
 *
 * The magnitude format is the one the canvas already used, kept as it was so nothing but the sign changes: no decimals
 * above a thousand, none for a value small enough to be noise, [decimals] below that.
 */
object DiagramLabels {

    fun peak(value: Double, unit: String, decimals: Int = 2): String {
        if (!value.isFinite()) return "-"
        val magnitude = when {
            abs(value) < 0.001 -> "0"
            abs(value) >= 1000.0 -> "%.0f".format(value)
            else -> "%.${decimals}f".format(value)
        }
        return if (unit.isBlank()) magnitude else "$magnitude $unit"
    }
}
