package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.ShearCheckResult
import kotlin.math.max

/**
 * The governing one-way shear section of an isolated footing, as the row the page prints.
 *
 * All three codes compute one-way shear at the critical section on both directions and fold the result into isSafe,
 * but until now the number reached the page only as a warning string: a footing that failed it showed a red warning
 * line under a card of green rows and no row said which check failed. The row carries the governing direction - the
 * one with the larger utilisation - and passes only when both directions pass.
 *
 * [criticalSectionMm] is the section's distance from the column face in the terms the code uses: d/2 for ECP 203
 * 6-7-2-3-2 and the ACI/SBC one-way footings, and the same d/2 section both engines take their Vu from.
 */
data class GoverningOneWayShear(
    val check: ShearCheckResult,
    /** "X" or "Y": the direction the reported numbers belong to. */
    val direction: String
)

fun governingOneWayShear(
    vuX: Double,
    vcX: Double,
    vuY: Double,
    vcY: Double,
    criticalSectionMm: Double,
    failureNote: String
): GoverningOneWayShear {
    val ux = if (vcX > 0.0) vuX / vcX else Double.POSITIVE_INFINITY
    val uy = if (vcY > 0.0) vuY / vcY else Double.POSITIVE_INFINITY
    val governsX = ux >= uy
    val vu = if (governsX) vuX else vuY
    val vc = if (governsX) vcX else vcY
    val safe = vuX <= vcX && vuY <= vcY
    val check = ShearCheckResult(
        appliedShear = vu,
        shearCapacity = vc,
        isSafe = safe,
        utilizationRatio = max(ux, uy),
        criticalSection = criticalSectionMm,
        warnings = if (safe) emptyList()
        else listOf("$failureNote: V_u = ${"%.1f".format(vu)} kN > V_c = ${"%.1f".format(vc)} kN - increase the thickness")
    )
    return GoverningOneWayShear(check, if (governsX) "X" else "Y")
}
