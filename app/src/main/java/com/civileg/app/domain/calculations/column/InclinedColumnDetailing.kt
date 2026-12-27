// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlin.math.floor

/**
 * Seismic detailing of a column's ends, to ECP 6-8-1-3 (و) and 6-8-2-2-3 (أ).
 *
 *  - Critical length L0 = the largest of Ho/6, the larger section dimension, and 500 mm, measured from the
 *    beam-column interface at each end of the column.                            6-8-1-3 (و)
 *  - Tie spacing inside the critical region so = the smallest of
 *      8 x the smallest longitudinal bar (f_y 420) or 6 x it (f_y 500),
 *      24 x the tie diameter,
 *      half the smaller section dimension,
 *      150 mm.                                                                  6-8-2-2-3 (أ)
 *  - The first tie sits so/2 from the beam-column interface, and the rest of the column carries ties at not more
 *    than 2·so and not more than 200 mm.                                        6-8-2-2-3 (أ)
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
        val lapSplicesPermitted: Boolean,
        /**
         * The member length the detailing was formed on, mm, along the axis. A spacing is only half a statement: the
         * row that prints the spacing beyond the zone has to say what length it covers, and this is that length.
         *
         * 0.0 on a design saved before this field existed - the result is stored as JSON - so a row that prints a length
         * must treat 0 as "not recorded" and print nothing rather than "0 mm".
         */
        val memberLengthMm: Double = 0.0,
        /**
         * The confined zone at each end, when the design has a seismic case. ABSENT, NOT ZERO: a column designed
         * without a seismic combination has no confined zone, and a 0 in these fields would print a zero-length zone
         * and a schedule of zero ties, which a reader cannot tell from a design that genuinely needed none. Null means
         * the case does not exist.
         */
        val seismicConfinement: SeismicConfinement? = null
    ) : Parcelable

    /**
     * Seismic confinement of the ends: the zone the design confines, the ties it carries and the spacing beyond it.
     *
     * [confinementZoneLengthMm] is lo as the seismic design computed it, passed in rather than recomputed here. That is the
     * point of the object: the drawing, the schedule and the design read one number, so they cannot disagree.
     *
     * [tiesInConfinementZone] is a count of ties at spacing so across the zone with the first tie at so/2 from the interface:
     * the intervals that fit, plus the one at the interface. It is arithmetic on the two numbers above, not a value the
     * code prints.
     */
    @Parcelize
    data class SeismicConfinement(
        override val confinementZoneLengthMm: Double,
        val tieSpacingInZoneMm: Double,
        override val tiesInConfinementZone: Int,
        override val spacingOutsideZoneMm: Double
    ) : Parcelable, SeismicConfinementDetails

    fun design(
        clearHeightAlongAxisMm: Double,
        largerSectionMm: Double,
        smallerSectionMm: Double,
        smallestBarMm: Double,
        tieDiameterMm: Double,
        fyMpa: Double,
        inclined: Boolean,
        /**
         * lo, mm, from the seismic design (SBC 18.7.5.1 or the ECP equivalent). Null when the column has no seismic
         * case: the confinement is then absent rather than zero, and the drawing omits the zone instead of drawing a
         * degenerate one.
         */
        seismicLoMm: Double? = null,
        /**
         * The tie spacing in the confined length, mm, from the code that designed the column, when that code's rule is
         * not ECP's. Null keeps 6-8-2-2-3 (أ)'s five terms. SBC 18.7.5.3 is a different list and comes in here.
         */
        zoneSpacingMm: Double? = null,
        /**
         * The tie spacing beyond the confined length, mm, from the code that designed the column. Null keeps ECP's
         * 2 so / 200 mm; SBC 18.7.5.5 is a different rule and comes in here.
         */
        outsideZoneSpacingMm: Double? = null,
        /**
         * True when the column has a seismic case. ECP's confined length is 6-8-1-3 (و)'s L0, which this object
         * computes, so an ECP column needs no separate lo; SBC's is 18.7.5.1's and comes in through [seismicLoMm].
         */
        seismic: Boolean = false
    ): Result {
        require(clearHeightAlongAxisMm > 0.0) { "The clear height along the axis must be positive." }
        require(largerSectionMm > 0.0 && smallerSectionMm > 0.0) { "Section dimensions must be positive." }
        require(smallestBarMm > 0.0) { "The smallest longitudinal bar must be positive." }
        require(tieDiameterMm > 0.0) { "The tie diameter must be positive." }
        require(fyMpa > 0.0) { "The steel yield strength must be positive." }

        val hoOverSix = clearHeightAlongAxisMm / 6.0
        val candidates = listOf(
            CriticalBasis.HO_OVER_SIX to hoOverSix,
            CriticalBasis.SECTION_SIDE to largerSectionMm,
            CriticalBasis.FIVE_HUNDRED_MM to 500.0
        )
        val (basis, criticalLength) = candidates.maxByOrNull { it.second }!!

        // 6-8-2-2-3 (أ): 8 x the smallest longitudinal bar for a 420 grade, 6 x for a 500 grade. The clause
        // gives no value for a grade between the two; the smaller coefficient is taken there, which is the safe side.
        // That choice is a reading, not a value read off the page.
        val barCoefficient = when {
            fyMpa >= 500.0 -> 6.0
            fyMpa <= 420.0 -> 8.0
            else -> 6.0
        }
        val barTerm = barCoefficient * smallestBarMm
        val so = zoneSpacingMm ?: minOf(
            barTerm,
            24.0 * tieDiameterMm,
            smallerSectionMm / 2.0,
            150.0
        )
        val loMm = seismicLoMm ?: if (seismic) criticalLength else null
        val seismicConfinement = if (loMm != null && loMm > 0.0) {
            val zone = minOf(loMm, clearHeightAlongAxisMm)
            SeismicConfinement(
                confinementZoneLengthMm = zone,
                tieSpacingInZoneMm = so,
                // The clause puts the first tie at so/2 from the face (ECP 6-8-2-2-3; ACI 18.7.5.2 says not more than
                // so/2) and the rest at so, so the ties inside the zone are the ones at so/2 + k so that do not pass
                // it, and the count is floor((lo - so/2)/so) + 1. ceil(lo/so) is right when the remainder is at least
                // half a spacing and one too many when it is not: on lo = 465 with so = 75 the ties sit at 37.5 through
                // 412.5, six of them, and ceil(6.2) gave 7. The coerceAtLeast(1) is a guard and not the clause's
                // count: a zone shorter than half a spacing still holds the tie at so/2, and a schedule that printed
                // zero ties inside a confinement zone would delete one that physically exists.
                tiesInConfinementZone = (floor((zone - so / 2.0) / so).toInt() + 1).coerceAtLeast(1),
                spacingOutsideZoneMm = outsideZoneSpacingMm ?: minOf(2.0 * so, 200.0)
            )
        } else null
        return Result(
            criticalLengthMm = criticalLength,
            criticalBasis = basis,
            tieSpacingCriticalMm = so,
            tieSpacingElsewhereMm = minOf(2.0 * so, 200.0),
            firstTieFromFaceMm = so / 2.0,
            lapSplicesPermitted = !inclined,
            memberLengthMm = clearHeightAlongAxisMm,
            seismicConfinement = seismicConfinement
        )
    }
}
