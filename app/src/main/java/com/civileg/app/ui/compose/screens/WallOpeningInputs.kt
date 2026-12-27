// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

// Input validation for the wall opening page, kept out of the Compose file so it can be tested without a UI: a field
// either produces a number or names itself, and the numbers the Calculate button hands over are the same parse that
// produced the messages.

// Input validation
// ═══════════════════════════════════════════════════════════════════════

/**
 * A field either produces a number or names itself.
 *
 * [WallOpeningValidation.values] is what the Calculate button hands to the view model. It is the same parse that
 * produced the errors, so the button can never find a field the page called valid and fail to read it - the two used
 * to be separate parses, and a field with a stray space passed the check and then made the tap do nothing at all.
 */
internal enum class Field {
    WALL_HEIGHT, WALL_THICKNESS, WALL_LENGTH,
    OPENING_WIDTH, OPENING_HEIGHT, OPENING_FROM_BASE,
    FCU, FY, LOAD_ABOVE, OFFSET_LEFT, COVER
}

internal data class WallOpeningValidation(
    val errors: Map<Field, String>,
    val isValid: Boolean,
    /** Every field that parsed, including zero for the two that may legitimately be zero. */
    val values: Map<Field, Double>
)

internal fun validateWallOpeningInputs(
    wallHeightMm: String,
    wallThicknessMm: String,
    openingWidthMm: String,
    openingHeightMm: String,
    openingFromBaseMm: String,
    wallLengthMm: String,
    fcu: String,
    fy: String,
    loadAboveOpeningKNm: String,
    openingOffsetLeftMm: String,
    coverMm: String,
    numberMessage: String,
    positiveMessage: String,
    openingWidthMessage: String,
    openingHeightMessage: String
): WallOpeningValidation {
    val errors = LinkedHashMap<Field, String>()
    val values = LinkedHashMap<Field, Double>()

    fun requirePositive(field: Field, raw: String): Double? {
        val value = raw.trim().toDoubleOrNull()
        if (value == null) {
            errors[field] = numberMessage
            return null
        }
        if (value <= 0.0) {
            errors[field] = positiveMessage
            return null
        }
        values[field] = value
        return value
    }

    val wallHeight = requirePositive(Field.WALL_HEIGHT, wallHeightMm)
    requirePositive(Field.WALL_THICKNESS, wallThicknessMm)
    val wallLength = requirePositive(Field.WALL_LENGTH, wallLengthMm)
    val openingWidth = requirePositive(Field.OPENING_WIDTH, openingWidthMm)
    val openingHeight = requirePositive(Field.OPENING_HEIGHT, openingHeightMm)
    requirePositive(Field.FCU, fcu)
    requirePositive(Field.FY, fy)

    // Offset from base may legitimately be zero (opening sitting on the wall base).
    val openingFromBase = openingFromBaseMm.trim().toDoubleOrNull()
    if (openingFromBase == null) {
        errors[Field.OPENING_FROM_BASE] = numberMessage
    } else if (openingFromBase < 0.0) {
        errors[Field.OPENING_FROM_BASE] = positiveMessage
    } else {
        values[Field.OPENING_FROM_BASE] = openingFromBase
    }

    val loadAbove = loadAboveOpeningKNm.trim().toDoubleOrNull()
    if (loadAbove == null) {
        errors[Field.LOAD_ABOVE] = numberMessage
    } else if (loadAbove < 0.0) {
        errors[Field.LOAD_ABOVE] = positiveMessage
    } else {
        values[Field.LOAD_ABOVE] = loadAbove
    }

    // Offset from the left wall end: optional (blank = centered), must keep the opening inside the wall.
    val offsetRaw = openingOffsetLeftMm.trim()
    if (offsetRaw.isNotEmpty()) {
        val offsetLeft = offsetRaw.toDoubleOrNull()
        if (offsetLeft == null) {
            errors[Field.OFFSET_LEFT] = numberMessage
        } else if (offsetLeft < 0.0) {
            errors[Field.OFFSET_LEFT] = positiveMessage
        } else if (openingWidth != null && wallLength != null && offsetLeft + openingWidth > wallLength) {
            errors[Field.OFFSET_LEFT] = openingWidthMessage
        } else {
            values[Field.OFFSET_LEFT] = offsetLeft
        }
    }
    requirePositive(Field.COVER, coverMm)

    if (openingWidth != null && wallLength != null && openingWidth >= wallLength) {
        errors[Field.OPENING_WIDTH] = openingWidthMessage
    }
    if (openingHeight != null && wallHeight != null && openingFromBase != null &&
        openingHeight + openingFromBase > wallHeight
    ) {
        errors[Field.OPENING_HEIGHT] = openingHeightMessage
    }

    return WallOpeningValidation(errors = errors, isValid = errors.isEmpty(), values = values)
}
