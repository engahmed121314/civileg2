package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DeflectionCheckResult

/**
 * The one place a deflection verdict is derived.
 *
 * A verdict exists only for a check that ran. An object that reports assessed = false, or that carries
 * no calculated deflection, has no verdict and must render none: reading its isSafe turns a member
 * nobody checked into a failed one.
 *
 * @return TRUE when the check ran and passed, FALSE when it ran and failed, NULL when there is no
 *         verdict to print.
 */
fun deflectionVerdict(check: DeflectionCheckResult): Boolean? {
    if (!check.assessed) return null
    if (check.calculatedDeflection <= 0.0) return null
    return check.isSafe
}
