package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction

/** ACI 318: soil pressure under the foundation (إحصاء الاتزان فقط، انظر SoilStructureCommon). */
class ACISOilStructure : SoilStructureInteraction {

    override fun design(inputs: SoilStructureInteraction.Inputs): SoilStructureInteraction.Result =
        SoilStructureCommon.run(
            inputs,
            "توزيع ضغوط التربة تحت الأساس (إحصاء)",
            listOf("الضغوط وفحص عدم الشد محسوبة من الاتزان الستاتيكي مقابل الضغط المسموح الذي تدخله أنت، والكود المختار لا يغيّر هذه النتائج")
        )
}
