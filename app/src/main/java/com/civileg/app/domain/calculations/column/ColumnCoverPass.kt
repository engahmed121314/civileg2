// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

/**
 * The cover a column design places its bars at, resolved in two passes.
 *
 * The circle this closes: Table 4-13 keys the cover on the exposure class and the durability row, and the clause floor
 * makes it not less than the bar diameter - but the bar diameter is what the design chooses. So the design cannot be
 * handed the exact cover before it has run, and the engine used to sidestep that by placing every column at one constant.
 *
 * What an engineer does by hand is here: assume the worse row to size the layout, check it against the bar that was
 * picked, and redo it if the assumption was wrong. That is two passes, and it converges because the diameter moves the
 * cover across at most one split - the clause floor - so the second pass either confirms the first or lands on the other
 * answer and stops.
 *
 * A third answer is not another pass: it is a finding, and it is returned rather than looped on. A design that oscillates
 * between two covers means the resolution is not a function of the bar alone, and looping would hide that.
 */
object ColumnCoverPass {

    /**
     * @param design runs the design at a given cover and returns its result.
     * @param barDiameterOf the largest bar the result chose.
     * @param resolveCover the cover the code gives for a bar of that diameter - the table value and the clause floor.
     * @param conservativeCoverMm the cover assumed for the first pass. The large-bar row is the safe assumption: it
     *   positions bars no closer to the face than the second pass can ask for.
     */
    data class Outcome<R>(
        val design: R,
        val coverMm: Double,
        val barDiameterMm: Double,
        /** 1 when the assumption held, 2 when the design was re-run at the re-resolved cover. */
        val pass: Int,
        /** The cover the first pass assumed, kept so a reader can see what was assumed and whether it survived. */
        val assumedCoverMm: Double,
        /** A cover the second pass would have produced that neither pass used. Null when the passes agree. */
        val thirdAnswerMm: Double? = null
    ) {
        /** True when the cover the design used is the one the code gives for the bar it chose. */
        val confirmed: Boolean get() = thirdAnswerMm == null
    }

    fun <R> run(
        conservativeCoverMm: Double,
        design: (Double) -> R,
        barDiameterOf: (R) -> Double,
        resolveCover: (Double) -> Double
    ): Outcome<R> {
        require(conservativeCoverMm > 0.0) { "The first pass needs a cover, and $conservativeCoverMm is not one." }
        val first = design(conservativeCoverMm)
        val firstBar = barDiameterOf(first)
        val coverForFirstBar = resolveCover(firstBar)
        if (coverForFirstBar == conservativeCoverMm) {
            return Outcome(first, conservativeCoverMm, firstBar, pass = 1, assumedCoverMm = conservativeCoverMm)
        }
        val second = design(coverForFirstBar)
        val secondBar = barDiameterOf(second)
        val coverForSecondBar = resolveCover(secondBar)
        return Outcome(
            design = second,
            coverMm = coverForFirstBar,
            barDiameterMm = secondBar,
            pass = 2,
            assumedCoverMm = conservativeCoverMm,
            thirdAnswerMm = if (coverForSecondBar == coverForFirstBar) null else coverForSecondBar
        )
    }
}
