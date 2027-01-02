package com.civileg.app.domain.calculations

/**
 * The words a steel member's verdict is printed in, on the card and on the sheet, from the flags the route sets.
 *
 * Three states, not two: a member whose type requires a check the route could not run (no declared buckling length for a
 * compression member) or whose demand puts it outside the type this route designs (a beam carrying beam-column axial) is
 * NOT ASSESSED, and prints that instead of UNSAFE or SAFE. The reason travels beside it on its own line.
 */
object SteelVerdictText {

    /**
     * The verdict in words, with one extra state: a pass that the record does not support is NOT VERIFIED rather than
     * SAFE.
     *
     * The order of the branches is the rule. A failure is never dimmed and a check that did not run is never turned
     * into a pass: [verified] may only ever take a SAFE away. An unverified record can still be a failing design, and
     * hiding a red behind a grey would be worse than the green badge this state exists to remove.
     */
    fun label(assessed: Boolean, isSafe: Boolean, verified: Boolean = true): String = when {
        !assessed -> "NOT ASSESSED"
        !isSafe -> "UNSAFE"
        !verified -> "NOT VERIFIED"
        else -> "SAFE"
    }
}
