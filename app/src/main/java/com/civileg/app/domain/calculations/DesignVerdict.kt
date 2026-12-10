package com.civileg.app.domain.calculations

/**
 * The words a design result's verdict is printed in, in one place.
 *
 * The frames sheet used to print SAFE on a concrete block whose design checked two things and PRELIMINARY on a steel
 * block, and the steel block's "basis" was a sentence hardcoded in the exporter rather than anything the result carried.
 * Two vocabularies, and neither verdict could say what it rested on. The result types now carry a [basis] that the engine
 * that produced them writes, and this is the only place the wording is built: a pass is PRELIMINARY with that basis, and
 * a pass whose result carries no basis says so instead of having one composed for it.
 */
object DesignVerdict {

    /** Printed when a result passes but its engine could not say what the pass rests on. */
    const val NO_BASIS = "the design states no basis"

    fun text(isSafe: Boolean, basis: String?): String = when {
        !isSafe -> "UNSAFE"
        basis.isNullOrBlank() -> "CHECKS PASS (PRELIMINARY) - $NO_BASIS"
        else -> "CHECKS PASS (PRELIMINARY) - $basis"
    }
}
