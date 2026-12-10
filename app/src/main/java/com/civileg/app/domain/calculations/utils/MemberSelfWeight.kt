package com.civileg.app.domain.calculations.utils

/**
 * Member self weights in kN/m2, as the engines take them.
 *
 * Lifted from 5b086ed5d, the waffle own-weight commit on the input-entry-parser-series line, so the page and the
 * engine read one function and cannot drift. Do not add a second copy of either expression.
 */

/** Self weight of a slab of the given thickness, kN/m2: 25 kN/m3, no credit for voids. */
fun slabSelfWeightKnM2(thicknessMm: Double): Double = thicknessMm / 1000.0 * 25.0

/**
 * The self weight a waffle panel carries per m2 of plan, kN/m2, as the waffle design takes it: the full solid
 * depth, topping plus rib, with no credit for the voids. It is an envelope, and it is deliberately on the safe
 * side. The page prints this number and the engine designs from it, so the two cannot differ.
 */
fun waffleEnvelopeSelfWeightKnM2(toppingThicknessMm: Double, ribHeightMm: Double): Double =
    slabSelfWeightKnM2(toppingThicknessMm + ribHeightMm)
