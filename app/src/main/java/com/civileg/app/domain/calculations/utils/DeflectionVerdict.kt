package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DeflectionCheckResult
import com.civileg.app.domain.entities.ShearCheckResult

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

/**
 * The one place a shear verdict is derived, for the same reason as [deflectionVerdict]: a shear check
 * that was not assessed carries no verdict, and its isSafe must not print as a failure or a pass.
 *
 * @return TRUE when the check ran and passed, FALSE when it ran and failed, NULL when there is no
 *         verdict to print.
 */
fun shearVerdict(check: ShearCheckResult): Boolean? =
    if (!check.assessed) null else check.isSafe
