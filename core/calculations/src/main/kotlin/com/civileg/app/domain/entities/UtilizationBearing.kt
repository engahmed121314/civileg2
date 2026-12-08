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
 * The marker is fail-closed from this commit on: a result type that reports a ratio through this
 * interface and does not declare the marker is treated as carrying a placeholder, so it prints n/a
 * rather than a number. That is the direction the mistake should fail in - a type that forgets the
 * field looks wrong on the page and gets fixed, where a forgotten field used to print a placeholder as
 * if it were a measurement. Every type that implements this interface today declares all three
 * members, so the flip changes nothing observable now; it is the guarantee for the next one.
 */
interface UtilizationBearing {
    /** The engine's ratio. Meaningless when [utilizationIsFailureMarker] is true. */
    val utilizationRatio: Double

    /** TRUE when [utilizationRatio] is a placeholder, not a measured ratio. TRUE by default: fail-closed. */
    val utilizationIsFailureMarker: Boolean get() = true

    /** With the marker: the real ratio when the engine could still form one (a genuine overload keeps
     *  its percentage), else null. */
    val utilizationMeasuredRatio: Double? get() = null

    /** With the marker: the failed or not-formed check by name, with its clause or reference, so an
     *  n/a is never anonymous. Null when the engine could not name one.
     *
     *  Every implementor states this; there is no default here. A default of null let a type mark its ratio as a
     *  placeholder and name no check, so a surface printed an anonymous n/a and nothing in the type said so. A type
     *  that cannot name a check now writes `= null` in its own source, where the claim can be read. */
    val utilizationMarkerCheck: String?
}
