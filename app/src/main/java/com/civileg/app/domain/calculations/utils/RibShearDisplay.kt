package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.WaffleSlabDesign

/**
 * The rib-shear and utilization cells of the waffle rib card.
 *
 * Nothing is composed here. Where the engine computed no concrete shear capacity the shear cell shows the
 * engine's own sentence for that rib, verbatim: on ECP that names 4-2-2-1-6(د)(2), the depth limit in mm, this
 * rib's depth and the rib-link instruction, and on a code with no sourced rib-shear procedure it says so. A rib
 * with neither a capacity nor a reason gets no cell at all.
 *
 * `concreteShearCapacity` defaults to 0.0 when a caller builds the result without computing anything (the SBC
 * and ACI rib paths do), and the ECP out-of-limit path passes NaN. A rib with depth never has a real capacity
 * of zero, so `> 0` is the test for "computed": a default 0.0 is not a capacity and must not print as one.
 */
object RibShearDisplay {

    /** What the utilization row can honestly say: the figure, and whether the rib shear capacity is part of it. */
    data class UtilizationCell(val percent: String, val shearCapacityIncluded: Boolean)

    fun cell(rib: WaffleSlabDesign.RibDesignResult): String? {
        val capacityKn = rib.shearReinforcement.concreteShearCapacity
        if (capacityKn > 0.0) return String.format("Vc = %.1f kN", capacityKn)
        return rib.shearReinforcement.warnings.firstOrNull()
    }

    /**
     * Null when no section was designed, so no ratio exists: the SBC and ACI rib paths return a zeroed flexure
     * result with no effective depth, and their 0.0 ratio is a default, not a demand over a resistance.
     * Beyond the ECP concrete-only depth limit the engine still reports a real flexure ratio with no shear
     * capacity in it, and the caller marks it as flexure only.
     */
    fun utilization(rib: WaffleSlabDesign.RibDesignResult): UtilizationCell? {
        if (!(rib.ribEffectiveDepthMm > 0.0)) return null
        return UtilizationCell(
            percent = String.format("%.1f%%", rib.utilizationRatio * 100),
            shearCapacityIncluded = rib.shearReinforcement.concreteShearCapacity > 0.0
        )
    }
}
