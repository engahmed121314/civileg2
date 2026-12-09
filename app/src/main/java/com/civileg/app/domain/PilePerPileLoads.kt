package com.civileg.app.domain

/**
 * One pile's load, named once, for every reader of a [PileDesignResult]: the capacity card, the safety card
 * and the sheet.
 *
 * PILE-LOAD-1: the same design printed two numbers for one quantity. The capacity card showed the average
 * P/n (2000/4 = 500.0 kN on the default group) while the axial check was made on the elastic governing pile
 * (500 + 50 x 0.90 / 3.24 = 513.889 kN), so the screen showed a number smaller than the one the design was
 * made for. The governing pile is the design basis and the average is context: both are carried here with
 * their names instead of one standing in for the other.
 */
data class PilePerPileLoads(
    /** P/n: the group average. Context for the group rows; never the design basis. */
    val averageKn: Double,
    /** The elastic governing pile (engine MS-1): P/n plus the moment and eccentricity terms. */
    val governingKn: Double,
    /** The governing pile's own dragload. */
    val dragloadKn: Double
) {
    /** The design axial force on one pile: the governing pile plus its dragload. This is what the checks use. */
    val designAxialKn: Double get() = governingKn + dragloadKn

    companion object {
        /**
         * [PileDesignResult.governingPileLoadKn] is 0 on a result assembled without the elastic distribution (a
         * caller that builds one by hand); there the average is the only per-pile load known, and the card and
         * the sheet fall back to it rather than print a zero.
         */
        fun of(result: PileDesignResult): PilePerPileLoads {
            val average = if (result.numberOfPiles > 0) result.axialLoad / result.numberOfPiles else 0.0
            val governing = if (result.governingPileLoadKn > 0.0) result.governingPileLoadKn else average
            return PilePerPileLoads(
                averageKn = average,
                governingKn = governing,
                dragloadKn = result.negativeSkinFriction
            )
        }
    }
}
