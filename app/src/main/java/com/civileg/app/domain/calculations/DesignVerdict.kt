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

    /**
     * Printed where the checks that ran passed but nothing says what the pass rests on. A bare
     * PRELIMINARY is a claim with nothing behind it; this names the gap and stays short enough for a
     * status field on a sheet.
     */
    const val PRELIMINARY_UNAUDITED = "PRELIMINARY - basis not audited"

    /** Printed when the steel route could not check the member at all. */
    const val STEEL_NOT_ASSESSED = "NOT ASSESSED"

    /** Printed for a steel pass: the steel code edition behind these checks is not verified. */
    const val STEEL_PASS = "CHECKS PASS (PRELIMINARY - steel code edition unverified)"

    /**
     * The steel member's verdict. Its three states stay distinct and its pass keeps the edition hedge word for word, as
     * the sheet printed it before this object existed; what changed is only that the wording now has one home.
     */
    fun steel(assessed: Boolean, isSafe: Boolean): String = when {
        !assessed -> STEEL_NOT_ASSESSED
        isSafe -> STEEL_PASS
        else -> "UNSAFE"
    }
}
