package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.FrameColumnDesign
import com.civileg.app.domain.entities.FrameVerdict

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

    fun column(result: FrameColumnDesign, basis: String?): String = when (result.verdict) {
        FrameVerdict.NOT_ASSESSED -> "NOT ASSESSED"
        FrameVerdict.UNSAFE -> if (result.confirmedInPlaneFailure && !result.outOfPlaneEvaluated) "UNSAFE IN PLANE" else "UNSAFE"
        FrameVerdict.SAFE -> text(true, basis)
    }

    /** Printed when the steel route could not check the member at all. */
    const val STEEL_NOT_ASSESSED = "NOT ASSESSED"

    /** Printed for a steel pass: the steel code edition behind these checks is not verified. */
    const val STEEL_PASS = "CHECKS PASS (PRELIMINARY - steel code edition unverified)"

    /**
     * The steel member's verdict. Its three states stay distinct and its pass keeps the edition hedge word for word, as
     * the sheet printed it before this object existed; what changed is only that the wording now has one home.
     */
    /**
     * Printed for a steel pass on a record whose settings were not reviewed when it was reopened.
     *
     * The pass still stands, and the line names the review as the thing that is missing rather than leaving the reader
     * to read the code-edition hedge as the doubt. One clause, the fact and then a full stop: no reassurance and
     * nothing that reads as advice.
     */
    const val STEEL_PASS_UNREVIEWED =
        "CHECKS PASS (PRELIMINARY - the settings this design was made under were not reviewed when the record was " +
            "reopened)"

    /**
     * The steel member's verdict, with the record's review state as a third flag.
     *
     * The order of the branches is the rule, and it is the same one the on-screen badges follow: the flag may only ever
     * take a pass away. A member the route could not check is NOT ASSESSED, a member that fails is UNSAFE whatever the
     * flag says, and the only thing [verified] changes is which sentence a pass is printed in.
     */
    fun steel(assessed: Boolean, isSafe: Boolean, verified: Boolean = true): String = when {
        !assessed -> STEEL_NOT_ASSESSED
        !isSafe -> "UNSAFE"
        !verified -> STEEL_PASS_UNREVIEWED
        else -> STEEL_PASS
    }
}
