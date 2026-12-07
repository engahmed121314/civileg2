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
