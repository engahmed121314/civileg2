// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/**
 * The bearing capacity the check table was given: the limit on the row the engine compared qmax against.
 *
 * The page has no input for this number, so every drawing that prints an allowable must read it from the row rather
 * than carry a literal of its own - otherwise the sheet goes on saying 200 kPa after the capacity becomes the
 * engineer's. Null when the result carries no Bearing row: a drawing then prints the pressure without a verdict
 * instead of inventing a capacity.
 */
val CalculatorEngine.RetainingWallResult.allowableBearingKpa: Double?
    get() = safetyChecks.firstOrNull { it.name == "Bearing" }?.limit

/**
 * The factor of safety the overturning row was held to. The drawing grades the same factor the table prints, so it
 * reads the limit off the row rather than carrying one of its own: a sheet that grades at 1.5 over a row whose limit
 * is 2.00 prints OK on a wall the table calls a failure. Null when the result carries no such row.
 */
val CalculatorEngine.RetainingWallResult.overturningLimit: Double?
    get() = safetyChecks.firstOrNull { it.name == "OT FS" }?.limit

/** The sliding row's limit, on the same terms as [overturningLimit]. */
val CalculatorEngine.RetainingWallResult.slidingLimit: Double?
    get() = safetyChecks.firstOrNull { it.name == "Sliding FS" }?.limit
