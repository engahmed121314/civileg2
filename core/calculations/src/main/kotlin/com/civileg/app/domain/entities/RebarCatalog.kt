package com.civileg.app.domain.entities

import kotlin.math.PI

/**
 * Commercial Rebar Catalog providing standard metric diameters, exact cross-sectional areas and unit weights.
 *
 * The bend diameter table is not here: it lives with the drawing code that uses it
 * ([com.civileg.app.utils.ElementDxfDrawings.Detailing.mainBendDia]), which is the only place a bar's bend is
 * sized, so there is one table and not two that can disagree.
 */
object RebarCatalog {
    val COMMERCIAL_DIAMETERS_MM = listOf(8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32)
    const val STOCK_BAR_LENGTH_M = 12.0

    /**
     * Calculates unit weight in kg/m: w = 0.0061654 * d^2
     * (Derived from steel density 7850 kg/m^3: PI / 4 * 7850 * d^2 * 1e-6)
     */
    fun unitWeightKgPerM(diameterMm: Int): Double = unitWeightKgPerM(diameterMm.toDouble())

    /** The same weight for a caller that holds the diameter as a Double. One constant, whichever door it is reached by. */
    fun unitWeightKgPerM(diameterMm: Double): Double = 0.0061654 * diameterMm * diameterMm

    /**
     * Calculates cross-sectional area of a single bar in mm^2: A = PI * d^2 / 4
     */
    fun areaMm2(diameterMm: Int): Double {
        return PI * diameterMm * diameterMm / 4.0
    }

    /**
     * Calculates total steel area in mm^2 for n bars of given diameter.
     */
    fun totalAreaMm2(count: Int, diameterMm: Int): Double {
        return count * areaMm2(diameterMm)
    }

    /**
     * Validates if a diameter is in the commercial catalog.
     */
    fun isValidDiameter(diameterMm: Int): Boolean {
        return diameterMm in COMMERCIAL_DIAMETERS_MM
    }

    /**
     * Finds the closest standard commercial diameter for a given target diameter.
     */
    fun closestCatalogDiameter(targetDiameterMm: Double): Int {
        return COMMERCIAL_DIAMETERS_MM.minByOrNull { kotlin.math.abs(it - targetDiameterMm) } ?: 12
    }
}
