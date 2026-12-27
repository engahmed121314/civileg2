// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
