package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction

/** ACI 318: soil pressure under the foundation (إحصاء الاتزان فقط، انظر SoilStructureCommon). */
class ACISOilStructure : SoilStructureInteraction {

    override fun design(inputs: SoilStructureInteraction.Inputs): SoilStructureInteraction.Result =
        SoilStructureCommon.run(
            inputs,
            "ACI 318: soil pressure under the foundation",
            listOf("Pressures from static equilibrium: q = P/A ± M/Z")
        )
}
