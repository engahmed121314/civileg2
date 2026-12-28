package com.civileg.app.domain.calculations.utils

/**
 * The line the flat slab's screen sheet prints for punching, in the words the exported sheet already uses.
 *
 * The screen printed "STATUS: SAFE" and nothing about punching, while the DXF sheet printed either the designed stud
 * ring or one of two claims about concrete alone. A reader who saw SAFE with no sentence read it as the slab being
 * fine; the sheet's claim is narrower - concrete alone carries Vu, so no shear reinforcement is required - and the
 * screen owes that sentence rather than the word SAFE on its own.
 *
 * The words are the sheet's. [com.civileg.app.domain.calculations.utils.FlatSlabStuds.callout] supplies the stud ring
 * verbatim. The two concrete sentences are the sheet's notes (FlatSlabDxfSheet) stated here without the sheet's own
 * tail "NONE DESIGNED ON THIS SHEET", because a screen is not a sheet; the claim itself is unchanged. The DXF sheet is
 * not touched by this: it is the side that already states.
 *
 * The sentence is a pure function of three values, so the four states are asserted in a JVM test rather than through
 * a canvas. A null is never returned: a page that owes a punching line always gets one, and the state that did not run
 * gets the sentence that says so instead of borrowing a verdict.
 */
object FlatSlabPunchingLine {

    /** The punching check did not run: the line says so instead of printing a verdict nobody reached. */
    const val NOT_COMPUTED = "PUNCHING: NOT COMPUTED ON THIS RUN"

    /** Concrete alone carries Vu - the sheet's "no shear reinforcement required" claim. */
    const val CONCRETE_ALONE_OK = "PUNCHING: CONCRETE ALONE CARRIES Vu - NO SHEAR REINFORCEMENT REQUIRED"

    /** Concrete alone does not carry Vu and no stud ring was designed for it. */
    const val CONCRETE_ALONE_FAILS = "PUNCHING: CONCRETE ALONE FAILS - SHEAR REINFORCEMENT REQUIRED, NONE DESIGNED"

    /**
     * The one line for the state the result is in.
     *
     * [computed] is false when the punching capacity was never formed - no Vc, or the page did not assess the method -
     * and a sentence about Vu against Vc would then be a verdict on a check that did not run, so it is not printed.
     * [ok] is the check's own verdict and is read only when the check ran. [studsLine] is the designed ring and
     * outranks both concrete sentences: once studs are designed, concrete alone is no longer what carries Vu.
     */
    fun of(studsLine: String?, computed: Boolean, ok: Boolean): String = when {
        !computed -> NOT_COMPUTED
        studsLine != null -> studsLine
        !ok -> CONCRETE_ALONE_FAILS
        else -> CONCRETE_ALONE_OK
    }
}
