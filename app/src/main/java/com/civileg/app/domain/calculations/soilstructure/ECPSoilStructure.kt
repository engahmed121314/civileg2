package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction

/** ECP 203: توزيع ضغوط التربة تحت الأساس (إحصاء الاتزان فقط، انظر SoilStructureCommon). */
class ECPSoilStructure : SoilStructureInteraction {

    override fun design(inputs: SoilStructureInteraction.Inputs): SoilStructureInteraction.Result =
        SoilStructureCommon.run(
            inputs,
            "ECP 203: توزيع ضغوط التربة تحت الأساس",
            listOf("الضغوط من الاتزان الستاتيكي: q = P/A ± M/Z")
        )
}
