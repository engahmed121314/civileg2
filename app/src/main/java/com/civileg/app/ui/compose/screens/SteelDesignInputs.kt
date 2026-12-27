// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

// The steel design page's warehouse fields, parsed once. Kept out of the Compose file so it can be tested without a UI.
//
// The page used to parse these twice: the validity line trimmed each field, the Calculate button did not. A field with
// a stray space therefore satisfied the check, enabled the button, and then made the tap return from the handler with
// nothing said - a dead tap on a form that looked fine.

/** The eight numbers a warehouse design needs, once they have all parsed. */
internal class WarehouseFields(
    val span: Double,
    val totalLength: Double,
    val eaveHeight: Double,
    val roofSlopeDeg: Double,
    val baySpacing: Double,
    val deadLoad: Double,
    val claddingWeight: Double,
    val liveLoad: Double
)

/**
 * Every field trimmed and read once, with the rules the page's validity line already applied: all eight required
 * fields numeric, the four dimensions positive, wind speed and soil bearing optional but numeric (and the soil bearing
 * positive) when entered. Returns null when any of that fails, so the caller has one answer rather than two.
 */
internal fun parseWarehouseFields(
    span: String,
    spacing: String,
    eaveHeight: String,
    totalLength: String,
    roofSlope: String,
    deadLoad: String,
    claddingWeight: String,
    liveLoad: String,
    windSpeed: String,
    soilBearing: String
): WarehouseFields? {
    fun num(raw: String): Double? = raw.trim().toDoubleOrNull()

    val s = num(span) ?: return null
    val sp = num(spacing) ?: return null
    val h = num(eaveHeight) ?: return null
    val l = num(totalLength) ?: return null
    val sl = num(roofSlope) ?: return null
    val dl = num(deadLoad) ?: return null
    val cw = num(claddingWeight) ?: return null
    val ll = num(liveLoad) ?: return null

    if (s <= 0.0 || sp <= 0.0 || h <= 0.0 || l <= 0.0) return null
    if (windSpeed.isNotBlank() && num(windSpeed) == null) return null
    if (soilBearing.isNotBlank() && (num(soilBearing) ?: 0.0) <= 0.0) return null

    return WarehouseFields(
        span = s, totalLength = l, eaveHeight = h, roofSlopeDeg = sl,
        baySpacing = sp, deadLoad = dl, claddingWeight = cw, liveLoad = ll
    )
}
