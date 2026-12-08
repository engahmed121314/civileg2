package com.civileg.app.domain.calculations.column

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * Seismic detailing of a column's ends, to ECP 203/2025 6-8-1-3 (و) and 6-8-2-2-6 (أ), printed pages 6-80 and 6-84.
 *
 *  - Critical length L0 = the largest of Ho/6, the larger section dimension, and 500 mm, measured from the
 *    beam-column interface at each end of the column.                            6-8-1-3 (و)
 *  - Tie spacing inside the critical region so = the smallest of
 *      8 x the smallest longitudinal bar (f_y 420) or 6 x it (f_y 500),
 *      24 x the tie diameter,
 *      half the smaller section dimension,
 *      150 mm.                                                                  6-8-2-2-6 (أ)
 *  - The first tie sits so/2 from the beam-column interface, and the rest of the column carries ties at not more
 *    than 2·so and not more than 200 mm.                                        6-8-2-2-6 (أ)
 *
 * Ho is the CLEAR height of the column (6-4-5-1). For an inclined member the code defines neither Ho nor L0
 * along an inclined axis; this object takes Ho along the member axis, which is the same assumption the slenderness row
 * prints (CO-12), and the page says so wherever these numbers appear.
 *
 * No lap splice is placed in an inclined column. That rule is the project owner's requirement and carries NO clause
 * number (CO-11: not found in the scan); it is printed as a requirement, never as a clause.
 */
object InclinedColumnDetailing {

    /** Which of the three terms governed the critical length. */
    @Parcelize
    enum class CriticalBasis : Parcelable { HO_OVER_SIX, SECTION_SIDE, FIVE_HUNDRED_MM }

    @Parcelize
    data class Result(
        /** L0, mm, measured along the member axis from each beam-column interface. */
        val criticalLengthMm: Double,
        val criticalBasis: CriticalBasis,
        /** so, mm: tie spacing inside the critical region. */
        val tieSpacingCriticalMm: Double,
        /** 2·so capped at 200 mm: tie spacing over the rest of the member. */
        val tieSpacingElsewhereMm: Double,
        /** so/2: distance of the first tie from the beam-column interface. */
        val firstTieFromFaceMm: Double,
        /** False for an inclined member: the project requires full-length bars, no laps. */
        val lapSplicesPermitted: Boolean
    ) : Parcelable

    /**
     * L0, mm: the largest of Ho/6, the larger section dimension and 500 mm, with the term that governed.
     * 6-8-1-3 (و).
     *
     * Both an inclined member and a vertical one read this function, so the two cannot be given different confined
     * lengths for the same column.
     */
    fun criticalLength(clearHeightAlongAxisMm: Double, largerSectionMm: Double): Pair<CriticalBasis, Double> {
        val candidates = listOf(
            CriticalBasis.HO_OVER_SIX to clearHeightAlongAxisMm / 6.0,
            CriticalBasis.SECTION_SIDE to largerSectionMm,
            CriticalBasis.FIVE_HUNDRED_MM to 500.0
        )
        return candidates.maxByOrNull { it.second }!!
    }

    /**
     * so, mm: the tie spacing inside the critical region, 6-8-2-2-6 (أ).
     *
     * 8 x the smallest longitudinal bar for a 420 grade, 6 x for a 500 grade. The clause gives no value for a grade
     * between the two; the smaller coefficient is taken there, which is the safe side. That choice is a reading, not
     * a value read off the page.
     */
    fun tieSpacingInsideZone(
        smallestBarMm: Double,
        tieDiameterMm: Double,
        smallerSectionMm: Double,
        fyMpa: Double
    ): Double {
        val barCoefficient = when {
            fyMpa >= 500.0 -> 6.0
            fyMpa <= 420.0 -> 8.0
            else -> 6.0
        }
        return minOf(
            barCoefficient * smallestBarMm,
            24.0 * tieDiameterMm,
            smallerSectionMm / 2.0,
            150.0
        )
    }

    fun design(
        clearHeightAlongAxisMm: Double,
        largerSectionMm: Double,
        smallerSectionMm: Double,
        smallestBarMm: Double,
        tieDiameterMm: Double,
        fyMpa: Double,
        inclined: Boolean
    ): Result {
        require(clearHeightAlongAxisMm > 0.0) { "The clear height along the axis must be positive." }
        require(largerSectionMm > 0.0 && smallerSectionMm > 0.0) { "Section dimensions must be positive." }
        require(smallestBarMm > 0.0) { "The smallest longitudinal bar must be positive." }
        require(tieDiameterMm > 0.0) { "The tie diameter must be positive." }
        require(fyMpa > 0.0) { "The steel yield strength must be positive." }

        val (basis, criticalLength) = criticalLength(clearHeightAlongAxisMm, largerSectionMm)
        val so = tieSpacingInsideZone(smallestBarMm, tieDiameterMm, smallerSectionMm, fyMpa)
        return Result(
            criticalLengthMm = criticalLength,
            criticalBasis = basis,
            tieSpacingCriticalMm = so,
            tieSpacingElsewhereMm = minOf(2.0 * so, 200.0),
            firstTieFromFaceMm = so / 2.0,
            lapSplicesPermitted = !inclined
        )
    }
}
