package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction

/** SBC 304: توزيع ضغوط التربة تحت الأساس (إحصاء الاتزان فقط، انظر SoilStructureCommon). */
class SBCSoilStructure : SoilStructureInteraction {

    override fun design(inputs: SoilStructureInteraction.Inputs): SoilStructureInteraction.Result =
        SoilStructureCommon.run(
            inputs,
            "SBC 304: توزيع ضغوط التربة تحت الأساس",
            listOf("الضغوط من الاتزان الستاتيكي: q = P/A ± M/Z")
        )
}
