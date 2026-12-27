package com.civileg.app.domain.calculations

/**
 * The surface a verdict card takes, from the same two flags every route already carries.
 *
 * Three states, not two, and the third is the one that matters: a member nothing was checked on is neither passed nor
 * failed. Red is a verdict. Amber is the absence of one. A card that reads only `isSafe` paints that member red, and a
 * reader cannot tell it from a member the code actually found unsafe.
 *
 * The colour itself stays in the composable - this is the decision, not the palette - so the decision can be pinned by
 * a unit test without an emulator.
 */
enum class VerdictSurface { NOT_ASSESSED, PASS, FAIL }

fun verdictSurface(assessed: Boolean, isSafe: Boolean): VerdictSurface = when {
    !assessed -> VerdictSurface.NOT_ASSESSED
    isSafe -> VerdictSurface.PASS
    else -> VerdictSurface.FAIL
}
