// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/**
 * وزن حديد البلاطة المفرغة: الأعصاب في اتجاه، وشبكة الـ topping في الاتجاهين.
 *
 * The hordi engines design one rib: muRib in CalculatorEngine is the factored load on a single rib,
 * and the area they return is square millimetres in that one rib. A weight needs the steel per metre
 * of width, which is that area times 1000 / ribSpacing, spread over a panel of lx by ly metres at
 * 7850 kg/m3.
 *
 * The topping mesh is a crossing mesh: an area per metre of width in each direction, so it is counted
 * twice over the same panel. Only a mesh the engine actually designed is counted. The ECP and ACI
 * hordi engines design no topping mesh and return null, and then no mesh weight is added rather than
 * one being invented.
 */
object HollowBlockSteel {

    /** Kilograms of rib steel in one panel; rib dimensions in mm, the panel in metres. */
    fun ribWeightKg(asPerRib: Double, ribSpacingMm: Double, lxM: Double, lyM: Double): Double {
        if (ribSpacingMm <= 0.0 || lxM <= 0.0 || lyM <= 0.0) return 0.0
        val asPerMetre = asPerRib * 1000.0 / ribSpacingMm
        return asPerMetre * lxM * lyM * 7850.0 / 1e6
    }

    /**
     * Kilograms of topping mesh in one panel: the area per metre of width in each direction, over the
     * panel area, in both directions. Null (no mesh designed) and zero both weigh nothing.
     */
    fun toppingWeightKg(meshAreaPerMetre: Double?, lxM: Double, lyM: Double): Double {
        if (meshAreaPerMetre == null || meshAreaPerMetre <= 0.0 || lxM <= 0.0 || lyM <= 0.0) return 0.0
        return 2.0 * meshAreaPerMetre * lxM * lyM * 7850.0 / 1e6
    }

    /**
     * Net concrete of one panel in cubic metres: the topping over the whole panel plus the ribs below
     * it, with the voids between the ribs left out. Returns null when the geometry cannot be netted
     * (a zero dimension, a topping as thick as the slab, ribs wider than their spacing), so a caller
     * can tell that apart from a volume of zero.
     *
     * Per square metre the equivalent solid thickness is topping + ribWidth/ribSpacing x (total -
     * topping), the same net section HordiReviewTakeoff.concreteM3 uses for a 1 m strip.
     */
    fun concreteVolumeM3(
        lxM: Double,
        lyM: Double,
        totalThicknessMm: Double,
        toppingThicknessMm: Double,
        ribWidthMm: Double,
        ribSpacingMm: Double
    ): Double? {
        if (lxM <= 0.0 || lyM <= 0.0) return null
        if (totalThicknessMm <= 0.0 || toppingThicknessMm <= 0.0) return null
        if (ribWidthMm <= 0.0 || ribSpacingMm <= 0.0) return null
        if (toppingThicknessMm >= totalThicknessMm || ribWidthMm > ribSpacingMm) return null
        val equivalentThicknessMm = toppingThicknessMm +
            ribWidthMm / ribSpacingMm * (totalThicknessMm - toppingThicknessMm)
        return lxM * lyM * equivalentThicknessMm / 1000.0
    }

    /** Ribs plus the topping mesh the design produced, in kilograms for one panel. */
    fun weightKg(
        asPerRib: Double,
        ribSpacingMm: Double,
        toppingMeshAreaPerMetre: Double?,
        lxM: Double,
        lyM: Double
    ): Double = ribWeightKg(asPerRib, ribSpacingMm, lxM, lyM) +
        toppingWeightKg(toppingMeshAreaPerMetre, lxM, lyM)
}
