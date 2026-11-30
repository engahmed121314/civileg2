package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction

/** ECP 203: توزيع ضغوط التربة تحت الأساس (إحصاء الاتزان فقط، انظر SoilStructureCommon). */
class ECPSoilStructure : SoilStructureInteraction {

    companion object {
        private const val FS_OVERTURNING_MIN = 2.0
        private const val FS_SLIDING_MIN = 1.5
    }

    override fun design(inputs: SoilStructureInteraction.Inputs): SoilStructureInteraction.Result =
        SoilStructureCommon.run(
            inputs, FS_OVERTURNING_MIN, FS_SLIDING_MIN,
            "ECP 203: توزيع ضغوط التربة تحت الأساس",
            listOf("الضغوط من الاتزان الستاتيكي: q = P/A ± M/Z")
        )
}
