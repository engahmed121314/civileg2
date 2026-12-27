// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * The frames sheet's reinforcement rows, in the one shape the sheet's glyph check accepts.
 *
 * tools/ci/check-sheet-glyphs.py fails a sheet on three counts, and the frames rows tripped two of them:
 *
 *  - callout  every text containing "@" must parse as count, diameter, spacing. The exporter wrote
 *             "Ties: T10 @ 180 mm" and "Stirrups: T8 @ 150 mm": an "@" with a label in front of it and no count.
 *  - present  a sheet that prints a diameter sign anywhere must print at least one text that parses as a callout.
 *             No frames row carries count, diameter and spacing together - the longitudinal row has a count and a
 *             diameter and no spacing, the tie row a diameter and a spacing and no count - so a frames sheet cannot
 *             honestly produce one. Printing the diameter sign here would therefore fail the check by its own
 *             second rule, which exists because a sign that drops out of "8\u00D812" leaves "812" reading as a number.
 *
 * So the rows use the app's own T notation, which this exporter already printed, and carry no "@" and no diameter
 * sign: nothing on the row can be lost silently, and the check has nothing to parse. The label is the exporter's own
 * text, printed before the row, so the row itself is only the bar callout.
 *
 * Counts are the result's own: no tie count is derived here, because the design result does not carry one and a
 * number this sheet invented would be a number with no rule behind it.
 */
object FrameSheetCallouts {

    /** Longitudinal bars: the result's bar count and diameter. No spacing, so no "@" and no sign. */
    fun longitudinal(count: Int, diaMm: Double): String = "${count}T${diaMm.toInt()}"

    /** Ties or stirrups: diameter and spacing. The result carries no tie count, so the row states none. */
    fun transverse(diaMm: Double, spacingMm: Double): String = "T${diaMm.toInt()} every ${spacingMm.toInt()} mm"
}
