package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.sbc.SBCColumn
import com.civileg.app.domain.entities.StirrupZone

/**
 * The confinement zone of a column of a special moment frame, and the tie spacing inside it.
 *
 * SBC 304-CR-18 18.7.5.1: transverse reinforcement is required over a length lo from each joint face and on both sides
 * of any section where flexural yielding is likely, and lo is at least the greatest of the column depth, one-sixth of
 * the clear span, and 450 mm.
 *
 * SBC 304-CR-18 18.7.5.3: the spacing inside lo is not over the least of one-fourth of the minimum column dimension,
 * six times the diameter of the smallest longitudinal bar, and so = 100 + (350 - hx)/3, with so not over 150 mm and not
 * taken under 100 mm.
 *
 * ECP 203-2025 6-8-1-3 (و) gives the same pair for an Egyptian column: lo is the largest of one-sixth of the clear
 * height, the larger section dimension and 500 mm, and the spacing inside it is so of 6-8-2-2-3 (أ). Those two rules
 * live in [InclinedColumnDetailing], which the inclined member already reads; [ecp] takes them from there rather than
 * writing them again, so a vertical column and an inclined one cannot be given two different zones.
 *
 * The numbers are computed here once, so the page, the drawing and the schedule read the same pair. ACI gets no zone
 * from this object: its print in hand is the inch edition, so a metric limit there would be a conversion rather than a
 * printed value, and the page says why.
 */
object SeismicColumnConfinement {

    /** The confined length and the tie spacing inside it, both in mm. */
    data class Zone(val confinedLengthMm: Double, val tieSpacingMm: Double) {
        val holds: Boolean get() = confinedLengthMm > 0.0 && tieSpacingMm > 0.0
    }

    /**
     * @param depthMm the column depth at the joint face, in the direction the zone is measured along
     * @param minimumDimensionMm the smaller cross-sectional dimension, which is the 18.7.5.3 (a) limit
     * @param clearSpanMm the clear span of the column, the 18.7.5.1 (b) limit
     * @param smallestLongitudinalBarMm the smallest longitudinal bar diameter, the 18.7.5.3 (b) limit
     * @param hxMm spacing of longitudinal bars supported by a crosstie or a hoop leg, or null when the layout does not
     *   record it, in which case so is taken at its 100 mm floor, which is never above the so a known hx would give
     */
    fun sbc(
        depthMm: Double,
        minimumDimensionMm: Double,
        clearSpanMm: Double,
        smallestLongitudinalBarMm: Double,
        hxMm: Double? = null
    ): Zone {
        if (depthMm <= 0.0 || minimumDimensionMm <= 0.0 || clearSpanMm <= 0.0 || smallestLongitudinalBarMm <= 0.0) {
            return Zone(0.0, 0.0)
        }
        return Zone(
            confinedLengthMm = SBCColumn.confinedLengthLo(depthMm, clearSpanMm),
            tieSpacingMm = SBCColumn.hoopSpacingLimit(minimumDimensionMm, smallestLongitudinalBarMm, hxMm)
        )
    }

    /**
     * The confined length and the tie spacing inside it for an ECP 203-2025 column of a special moment frame.
     *
     * 6-8-1-3 (و) gives the length, the largest of Ho/6, the larger section dimension and 500 mm, measured from the
     * beam-column interface at each end; 6-8-2-2-3 (أ) gives the spacing inside it. Both come from
     * [InclinedColumnDetailing], so this and the inclined member read one rule, not two.
     *
     * @param clearHeightMm Ho, the clear height of the column, in mm
     * @param largerSectionMm the larger cross-sectional dimension
     * @param smallerSectionMm the smaller cross-sectional dimension, which the spacing takes half of
     * @param smallestLongitudinalBarMm the smallest longitudinal bar diameter
     * @param tieDiameterMm the tie diameter
     * @param fyMpa the steel yield strength, which selects the 8 db or the 6 db term
     */
    fun ecp(
        clearHeightMm: Double,
        largerSectionMm: Double,
        smallerSectionMm: Double,
        smallestLongitudinalBarMm: Double,
        tieDiameterMm: Double,
        fyMpa: Double
    ): Zone {
        if (clearHeightMm <= 0.0 || largerSectionMm <= 0.0 || smallerSectionMm <= 0.0 ||
            smallestLongitudinalBarMm <= 0.0 || tieDiameterMm <= 0.0 || fyMpa <= 0.0
        ) {
            return Zone(0.0, 0.0)
        }
        return Zone(
            confinedLengthMm = InclinedColumnDetailing.criticalLength(clearHeightMm, largerSectionMm).second,
            tieSpacingMm = InclinedColumnDetailing.tieSpacingInsideZone(
                smallestBarMm = smallestLongitudinalBarMm,
                tieDiameterMm = tieDiameterMm,
                smallerSectionMm = smallerSectionMm,
                fyMpa = fyMpa
            )
        )
    }

    /**
     * The column's tie layout over its height, as zones the drawing, the schedule and the quantities can all read.
     *
     * Without a zone the column has one zone over its full height at the ordinary spacing, which is what the drawing and
     * the schedule used to have to invent because the list came back empty. With a zone, the confined length is taken at
     * the head and the base at the dense spacing and the rest at the ordinary spacing. The confined length is capped at
     * half the height: above that the two zones would overlap and the same tie would be counted twice.
     *
     * @param heightMm the column height the zones are laid out over
     * @param normalSpacingMm the tie spacing outside the confined length
     * @param zone the confined length and the spacing inside it, or [Zone] with [Zone.holds] false for no zone
     */
    /**
     * The number of ties a zone list carries: each zone at its own spacing, one tie at every step and one at the end of
     * the zone. The column schedule, the quantities and the DXF sheet all read this, so no two of them can report a
     * different count for one member.
     */
    fun tieCount(zones: List<StirrupZone>): Int = zones.sumOf { z ->
        val length = z.endLocation - z.startLocation
        if (length > 0.0 && z.spacing > 0.0) (length / z.spacing).toInt() + 1 else 0
    }

    fun zones(heightMm: Double, normalSpacingMm: Double, zone: Zone): List<StirrupZone> {
        if (heightMm <= 0.0 || normalSpacingMm <= 0.0) return emptyList()
        if (!zone.holds) return listOf(StirrupZone("full height", 0.0, heightMm, normalSpacingMm))
        val lo = minOf(zone.confinedLengthMm, heightMm / 2.0)
        val out = mutableListOf(StirrupZone("confined length, base", 0.0, lo, zone.tieSpacingMm))
        val middle = heightMm - 2.0 * lo
        if (middle > 0.0) out += StirrupZone("above the confined length", lo, lo + middle, normalSpacingMm)
        out += StirrupZone("confined length, head", heightMm - lo, heightMm, zone.tieSpacingMm)
        return out
    }
}
