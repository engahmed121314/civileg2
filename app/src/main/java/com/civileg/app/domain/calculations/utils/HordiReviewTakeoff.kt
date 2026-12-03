package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.detailing.SlabBarDetailing
import com.civileg.app.domain.entities.SlabDesignResult

/** Interim review takeoff of engine-adopted longitudinal bars only.
 * It deliberately does not invent mesh, stirrups, anchorage or bends.
 * Steel is per one rib. Concrete is separately per periodic one-metre width.
 * No finite-strip rib count is inferred from pitch and cover.
 */
object HordiReviewTakeoff {
    const val BASIS_WIDTH_MM = 1000.0
    const val LIMITATION = "Schedule covers the main bars of ONE RIB with anchorage, laps and cranks from the shared bar-detailing helper. Concrete is separately per 1 m periodic width. Topping steel, links, support bars and cross ribs are not designed on this page."

    fun schedule(
        result: SlabDesignResult, code: String, spanMm: Double,
        ribSpacingMm: Double, coverMm: Double,
        fcuMpa: Double = Double.NaN, fyMpa: Double = Double.NaN,
        support: com.civileg.app.domain.calculations.base.SlabSupportCondition = com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED,
        totalMm: Double = Double.NaN, toppingMm: Double = Double.NaN
    ): AdoptedReinforcementSchedule? {
        if (!spanMm.isFinite() || !ribSpacingMm.isFinite() || !coverMm.isFinite() ||
            coverMm < 0 || spanMm <= 0 || ribSpacingMm <= 0) return null
        if (!result.isSafe || !HordiBarAdoption.areaIsSufficient(result.requiredReinforcement, result.providedReinforcement)) return null
        val barsPerRib = HordiBarAdoption.adoptedCount(result.providedReinforcement, result.barDiameter) ?: return null
        val diameter = result.barDiameter.toInt()
        if (diameter.toDouble() != result.barDiameter ||
            !com.civileg.app.domain.entities.RebarCatalog.isValidDiameter(diameter)) return null
        val ribCount = 1 // Actual panel rib count is not an input. Do not fabricate it.
        // Laps and cranks need the strengths; without them the bars stay one straight body per bar.
        val strengthsKnown = fcuMpa.isFinite() && fyMpa.isFinite() && fcuMpa > 0 && fyMpa > 0
        if (!strengthsKnown) return AdoptedReinforcementSchedule(code, listOf(AdoptedBarGroup(
            mark = "01", role = "Rib main bottom bars",
            diameterMm = diameter, barsPerMember = barsPerRib, membersCount = ribCount,
            bodyLengthMm = spanMm,
            startExtensionMm = 0.0, endExtensionMm = 0.0,
            startStationMm = 0.0, endStationMm = spanMm,
            code = code, edition = null, clause = null,
            shapeDescription = "Straight body between support faces."
        )))
        return AdoptedReinforcementSchedule(code, HordiMainBars.groups(
            markBase = "01", role = "Rib main bottom bars", code = code, edition = null, clause = null,
            diameterMm = diameter, barsPerRib = barsPerRib, ribCount = ribCount,
            straightLengthMm = spanMm, startExtensionMm = 0.0, endExtensionMm = 0.0,
            startStationMm = 0.0, endStationMm = spanMm, clearSpanMm = spanMm,
            fcuMpa = fcuMpa, fyMpa = fyMpa, stockLengthMm = SlabBarDetailing.DEFAULT_STOCK_MM,
            support = support, totalMm = totalMm, toppingMm = toppingMm, coverMm = coverMm
        ))
    }

    /** Net rib+topping volume in a periodic 1 m strip, excluding blocks and
     * support/cross-rib solid zones not described by the current inputs. */
    fun concreteM3(spanMm: Double, totalMm: Double, toppingMm: Double, ribWidthMm: Double, spacingMm: Double): Double {
        require(listOf(spanMm, totalMm, toppingMm, ribWidthMm, spacingMm).all { it.isFinite() && it > 0 })
        require(toppingMm < totalMm && ribWidthMm <= spacingMm)
        return spanMm / 1000 * (toppingMm + ribWidthMm / spacingMm * (totalMm - toppingMm)) / 1000
    }
}
