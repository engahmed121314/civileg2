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
    /** The market this app designs for. A saved design may hold a diameter outside it; that design keeps its bar and is marked, see [isValidDiameter]. */
    val MARKET: RebarMarket = RebarMarket.EGYPT

    /** What [MARKET] sells, from [RebarMarketSets]. */
    val COMMERCIAL_DIAMETERS_MM: List<Int> = RebarMarketSets.of(MARKET)
    const val STOCK_BAR_LENGTH_M = 12.0

    /**
     * Calculates unit weight in kg/m: w = 0.0061654 * d^2
     * (Derived from steel density 7850 kg/m^3: PI / 4 * 7850 * d^2 * 1e-6)
     */
    fun unitWeightKgPerM(diameterMm: Int): Double {
        return 0.0061654 * diameterMm * diameterMm
    }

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

    // closestCatalogDiameter was deleted here. Its only caller was a test, and it answered with the market's range,
    // so above 32 mm it would have returned 30, 36 or 40 to whoever wired it up next - a ceiling nobody chose. A
    // caller that needs to snap a typed diameter should name the set it snaps to (RebarSubsets.BARS_8_TO_32, say),
    // because the set a design adopts is not the set a market sells.
}
