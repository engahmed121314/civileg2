package com.civileg.app.domain.calculations.utils

import com.civileg.app.utils.ElementDxfDrawings.Detailing

/**
 * One takeoff for a column's steel and concrete: the single place a column's quantity is computed, for the sheet, the
 * results card, the BOQ and the advanced column page.
 *
 * The unit is the MEMBER, not the metre. Every surface that prints a column quantity prints kilograms and cubic metres
 * for the member drawn, so a per-metre figure is a derived number here ([steelKgPerM]) and never the one a card reads.
 *
 * What it replaced, and why the numbers are the same on the page that already printed one. Before this, five sites formed
 * a column's steel weight and five more formed its concrete volume:
 *  - CalculatorEngine's columns page: bars x length x density plus a tie count x perimeter x tie area, per member, ties
 *    included - the only one a user saw, through the drawing summary's "STEEL: x kg" line;
 *  - ECPAdvancedColumn twice: a one-per-cent-of-Ag placeholder that ignored the bars, and a spiral path;
 *  - ACIAdvancedColumn: longitudinal bars only, per metre;
 *  - SBCAdvancedColumn: an inventory total or bars only, per metre;
 *  - and Ag/1e6 per metre in all three advanced engines for the concrete.
 * Three conventions, two units, and one reader. This object is that reader's arithmetic, named once.
 *
 * The weight of a bar follows from its diameter alone - kg/m = d^2 x 0.006165, which is the same number as
 * area x 7850 kg/m3 - so no density literal appears here and none may appear in a column file again.
 */
object ColumnSteelTakeoff {

    /**
     * One column's quantities for one member.
     *
     * [inventorySteelKg] is not a computed line: when a bar schedule was analysed it answers for the MAIN bars, because
     * it is that schedule's own weight. It never answers for the ties or for the concrete.
     */
    data class Result(
        val memberLengthM: Double,
        val mainSteelKg: Double,
        val tieSteelKg: Double,
        val concreteVolumeM3: Double,
        /** Set when an analysed inventory answered for the main bars instead of [mainSteelKg]. */
        val inventorySteelKg: Double? = null
    ) {
        /** The member's steel: the inventory's total when one answered, otherwise the bars and the ties. */
        val steelKg: Double get() = inventorySteelKg ?: (mainSteelKg + tieSteelKg)

        /** Per metre, for a row that asks for a rate. Never the figure a card or a sheet prints. */
        val steelKgPerM: Double get() = if (memberLengthM > 0.0) steelKg / memberLengthM else 0.0
        val concreteM3PerM: Double get() = if (memberLengthM > 0.0) concreteVolumeM3 / memberLengthM else 0.0
    }

    /** A column tied at one spacing over its height: the count is the spacings it takes plus the one at the top. */
    fun tieCount(memberLengthMm: Double, spacingMm: Double): Int {
        val spacing = spacingMm.coerceIn(75.0, 300.0)
        return (memberLengthMm / spacing).toInt() + 1
    }

    /**
     * A seismic column is not tied at one spacing over its whole height: the confined zone at each end carries the
     * closer spacing and the middle the wider one, so the count follows the two spacings the sheet and the schedule
     * show. The zone is the detailing's, not this function's: it is passed in.
     */
    fun tieCountSeismic(
        memberLengthMm: Double,
        zoneLengthMm: Double,
        spacingInZoneMm: Double,
        spacingOutsideZoneMm: Double
    ): Int {
        val perEnd = kotlin.math.ceil(zoneLengthMm / spacingInZoneMm.coerceIn(75.0, 300.0)).toInt() + 1
        val middleLen = (memberLengthMm - 2.0 * zoneLengthMm).coerceAtLeast(0.0)
        val inMiddle = if (spacingOutsideZoneMm > 0.0)
            (middleLen / spacingOutsideZoneMm.coerceIn(75.0, 300.0)).toInt() else 0
        return 2 * perEnd + inMiddle
    }

    /**
     * The perimeter a rectangular tie runs on, and the circle's for a circular column: the section less the cover on
     * each face, floored at 50 mm a side so a degenerate section cannot produce a negative perimeter.
     */
    fun tiePerimeterMm(widthMm: Double, depthMm: Double, coverMm: Double, circular: Boolean): Double =
        if (circular) {
            Math.PI * (widthMm - 2.0 * coverMm).coerceAtLeast(50.0)
        } else {
            2.0 * ((widthMm - 2.0 * coverMm).coerceAtLeast(50.0) + (depthMm - 2.0 * coverMm).coerceAtLeast(50.0))
        }

    /** The member's concrete, m3: the gross section times its length. One home for the division that used to be at
     * every site. */
    fun concreteVolumeM3(grossAreaMm2: Double, memberLengthMm: Double): Double = grossAreaMm2 * memberLengthMm / 1e9

    /**
     * The member's quantities.
     *
     * @param mainBars the longitudinal bars the design places
     * @param mainBarDiameterMm their diameter
     * @param tieCount the ties over the member, from [tieCount] or [tieCountSeismic]
     * @param tiePerimeterMm the length of one tie, from [tiePerimeterMm]
     * @param spiralKg the spiral's own weight when the column is spiral-reinforced and the spiral is not counted in
     *        [tieCount]; 0 otherwise
     * @param inventorySteelKg an analysed schedule's weight for the main bars, when the caller has one
     */
    fun takeoff(
        grossAreaMm2: Double,
        memberLengthMm: Double,
        mainBars: Int,
        mainBarDiameterMm: Double,
        tieCount: Int,
        tiePerimeterMm: Double,
        tieDiameterMm: Double,
        spiralKg: Double = 0.0,
        inventorySteelKg: Double? = null
    ): Result {
        val lengthM = memberLengthMm / 1000.0
        val mainKg = mainBars * Detailing.kgPerM(mainBarDiameterMm) * lengthM
        val tieKg = tieCount * (tiePerimeterMm / 1000.0) * Detailing.kgPerM(tieDiameterMm) + spiralKg
        return Result(
            memberLengthM = lengthM,
            mainSteelKg = mainKg,
            tieSteelKg = tieKg,
            concreteVolumeM3 = concreteVolumeM3(grossAreaMm2, memberLengthMm),
            inventorySteelKg = inventorySteelKg
        )
    }
}
