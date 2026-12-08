package com.civileg.app.domain.calculations.base

import kotlin.math.abs
import kotlin.math.max

/**
 * The stair geometry the entered inputs actually give, in one place for the three engines.
 *
 * The going is never clamped into the compliant band. The clamp made the "Going limit" row a check that could only
 * pass on the auto path and on the riser-count path, and it printed a stair whose treads x going was not the entered
 * span: 16 treads of 250 mm is 4000 mm of run against a 3000 mm span, and 9 treads of 300 mm is 2700 mm against
 * 4000 mm, with every geometry row passing. The row now reports the going the geometry gives, so a flight that does
 * not fit the entered run fails; and the analysis uses the larger of the entered span and the run the adopted going
 * makes, so the design never analyses less than the drawing shows.
 *
 * The comfort target (2R + G) still chooses the riser count on the auto path. It is a target, not a clamp.
 */
object StairGeometry {

    /** The going the entered span gives when the riser count fixes the treads: run / treads, never clamped. */
    fun goingFromSpanMm(spanM: Double, treads: Int): Double = if (treads > 0) spanM * 1000.0 / treads else 0.0

    /** The run the adopted going makes, mm. */
    fun adoptedRunMm(treads: Int, goingMm: Double): Double = treads * goingMm

    /** The span the analysis must use, in metres: the larger of the entered span and the adopted run. */
    fun analysisSpanM(enteredSpanM: Double, adoptedRunMm: Double): Double = max(enteredSpanM, adoptedRunMm / 1000.0)

    /** True when the adopted run is not the entered span (5 mm tolerance, so rounding never prints a note). */
    fun runDiffersFromSpan(adoptedRunMm: Double, enteredSpanM: Double): Boolean =
        abs(adoptedRunMm / 1000.0 - enteredSpanM) > 0.005

    /** The page says when the going it reports is derived from the span rather than entered. */
    fun goingDerivedNote(goingMm: Double, treads: Int): String =
        "Going ${fmt(goingMm)} mm is derived from the entered span divided into $treads treads, not entered by the user; the geometry rows report it as it comes out"

    /** The page says when the run the adopted going makes is not the entered span. */
    fun adoptedRunNote(
        adoptedRunMm: Double, treads: Int, goingMm: Double, enteredSpanM: Double, analysisSpanM: Double
    ): String =
        "Adopted discrete run ${"%.0f".format(adoptedRunMm)} mm ($treads treads × ${fmt(goingMm)} mm) differs from the entered span ${"%.0f".format(enteredSpanM * 1000)} mm; analysis uses the larger, ${"%.3f".format(analysisSpanM)} m"

    /** The page says when the auto search found no division that satisfies both the going and the riser limits. */
    fun noCompliantDivisionNote(
        risers: Int, riserMm: Double, goingMm: Double, minGoingMm: Double, maxRiserMm: Double
    ): String =
        "No division of the entered rise and span satisfies both the ${"%.0f".format(minGoingMm)} mm minimum going and the ${"%.0f".format(maxRiserMm)} mm maximum riser: the $risers risers (R = ${fmt(riserMm)} mm, G = ${fmt(goingMm)} mm) are the app's fallback division, and the geometry rows below report them as they are"

    private fun fmt(v: Double): String = "%.1f".format(v)
}
