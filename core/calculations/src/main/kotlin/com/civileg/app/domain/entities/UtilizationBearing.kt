package com.civileg.app.domain.entities

/**
 * One state for a utilization figure, shared by every result type that reports one.
 *
 * A result either carries a ratio the engine measured (a demand over a capacity, or a comparison
 * the engine names), or it carries no ratio at all because the capacity could not be formed. The
 * second case is [utilizationIsFailureMarker]: [utilizationRatio] is then a placeholder kept for
 * existing consumers and must never be printed as a percentage. Displays read this interface
 * through one function, which prints "n/a" and the named check for a marker instead of a number.
 *
 * The three marker members default to "not a marker" so a result type that has not been migrated
 * keeps its current behaviour. The default is flipped to fail-closed only in the commit that
 * follows every site that reaches a display being migrated: until then a forgotten field would
 * silently turn an honest ratio into n/a, and after then a forgotten field cannot print a number.
 */
interface UtilizationBearing {
    /** The engine's ratio. Meaningless when [utilizationIsFailureMarker] is true. */
    val utilizationRatio: Double

    /** TRUE when [utilizationRatio] is a placeholder, not a measured ratio. */
    val utilizationIsFailureMarker: Boolean get() = false

    /** With the marker: the real ratio when the engine could still form one (a genuine overload keeps
     *  its percentage), else null. */
    val utilizationMeasuredRatio: Double? get() = null

    /** With the marker: the failed or not-formed check by name, with its clause or reference, so an
     *  n/a is never anonymous. Null when the engine could not name one. */
    val utilizationMarkerCheck: String? get() = null
}
