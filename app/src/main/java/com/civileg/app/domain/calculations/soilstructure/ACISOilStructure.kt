package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction

/** ACI 318: soil pressure under the foundation (إحصاء الاتزان فقط، انظر SoilStructureCommon). */
class ACISOilStructure : SoilStructureInteraction {

    companion object {
        private const val FS_OVERTURNING_MIN = 1.5
        private const val FS_SLIDING_MIN = 1.5
    }

    override fun design(inputs: SoilStructureInteraction.Inputs): SoilStructureInteraction.Result =
        SoilStructureCommon.run(
            inputs, FS_OVERTURNING_MIN, FS_SLIDING_MIN,
            "ACI 318: soil pressure under the foundation",
            listOf("Pressures from static equilibrium: q = P/A ± M/Z")
        )
}
