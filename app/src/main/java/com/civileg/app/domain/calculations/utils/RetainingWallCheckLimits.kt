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
