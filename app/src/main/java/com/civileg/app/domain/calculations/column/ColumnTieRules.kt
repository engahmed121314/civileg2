package com.civileg.app.domain.calculations.column

import kotlin.math.PI
import kotlin.math.max

/**
 * Crosstie rules for rectangular columns, read from the supplied code copies.
 * The engine has no bar layout, so the longitudinal bars are taken as evenly spread around the tie
 * perimeter and the spacing between adjacent bars is used as the distance the clauses talk about.
 * ASSUMPTION (labelled, not a code value): even perimeter spacing stands for the distance between an
 * intermediate bar and a laterally supported bar.
 */
object ColumnTieRules {

    /** ECP 203-2025 6-4-7 (ح): the minimum volume of ties is 0.25 per cent of the concrete volume. */
    const val ECP_MIN_TIE_VOLUME_RATIO: Double = 0.0025

    /**
     * The volumetric ratio of ties to concrete, the quantity 6-4-7 (ح) limits at 0.25 per cent: the volume of one tie
     * loop over one spacing, over the volume of the section over the same length. The loop length is the centreline
     * perimeter at cover plus half the tie diameter, the app's convention for the bar line everywhere else.
     * ASSUMPTION (labelled, not a code value): one closed loop and no crossties counted. A crosstie adds a leg across
     * the section and would raise the ratio, so leaving it out is the conservative side.
     */
    fun ecpTieVolumeRatio(widthMm: Double, depthMm: Double, coverMm: Double, tieDiaMm: Double,
                          spacingMm: Double, circular: Boolean): Double {
        if (tieDiaMm <= 0.0 || spacingMm <= 0.0) return 0.0
        val c = coverMm + tieDiaMm / 2.0
        val tieLength: Double
        val concreteArea: Double
        if (circular) {
            tieLength = PI * max(widthMm - 2.0 * c, 0.0)
            concreteArea = PI * widthMm * widthMm / 4.0
        } else {
            tieLength = 2.0 * (max(widthMm - 2.0 * c, 0.0) + max(depthMm - 2.0 * c, 0.0))
            concreteArea = widthMm * depthMm
        }
        if (concreteArea <= 0.0) return 0.0
        val tieArea = PI * tieDiaMm * tieDiaMm / 4.0
        return tieArea * tieLength / (concreteArea * spacingMm)
    }

    /**
     * ECP 203-2025 6-4-7 (و) (PDF 246): a column side of 300 mm or less may carry
     * bars at the corners only; a wider side needs intermediate bars at not more than 250 mm, tied by
     * crossties where the distance between an intermediate bar and a tied bar exceeds 150 mm.
     */
    fun ecpCrosstiesRequired(widthMm: Double, depthMm: Double, bars: Int, coverMm: Double): Boolean {
        if (bars <= 4) return false                       // no intermediate bar exists
        if (max(widthMm, depthMm) <= 300.0) return false  // corners-only side permitted
        return perimeterSpacing(widthMm, depthMm, bars, coverMm) > 150.0
    }

    /**
     * SBC 304-CR-18 25.7.2.3 (a)(b): every corner and alternate longitudinal bar shall
     * have lateral support, and no unsupported bar shall be farther than 150 mm clear from a laterally
     * supported bar along the tie. No corner-only side exemption is given.
     */
    fun sbcCrosstiesRequired(widthMm: Double, depthMm: Double, bars: Int, coverMm: Double): Boolean {
        if (bars <= 4) return false
        return perimeterSpacing(widthMm, depthMm, bars, coverMm) > 150.0
    }

    /** Centre-to-centre spacing of bars spread evenly around the tie perimeter. */
    private fun perimeterSpacing(widthMm: Double, depthMm: Double, bars: Int, coverMm: Double): Double {
        if (bars <= 0) return 0.0
        val perimeter = 2.0 * ((widthMm - 2.0 * coverMm) + (depthMm - 2.0 * coverMm))
        return perimeter / bars
    }
}
