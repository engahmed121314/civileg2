// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus

/**
 * Shared flat-slab trace so ECP, ACI and SBC publish the same auditable step list
 * (values still differ per code — only the presentation is shared).
 */
fun flatSlabCalculationSteps(
    code: DesignCode,
    wu: Double,
    moX: Double,
    moY: Double,
    columnStripMomentNeg: Double,
    columnStripMomentPos: Double,
    columnStripTopRebar: RebarResult,
    columnStripBotRebar: RebarResult,
    punchingVu: Double,
    punchingVc: Double,
    punchingOk: Boolean,
    deflection: Double,
    allowableDeflection: Double,
    deflectionOk: Boolean,
    punchingStuds: Boolean = false,
    deflectionAssessed: Boolean = true
): List<CalculationStep> {
    val ref = when (code) {
        DesignCode.ECP -> "ECP 203 (flat slab: Eq 6-18, Table 6-5, punching Eq 4-46/4-47, Table 6-3; deflection: ECP 203 deflection calculation)"
        DesignCode.ACI -> DesignCode.ACI.version
        DesignCode.SBC -> DesignCode.SBC.version
    }
    return listOfNotNull(
        CalculationStep(
            stepNumber = 1, title = "Factored Load",
            formula = "wu = γD·DL + γL·LL",
            formulaWithValues = "wu = ${"%.2f".format(wu)} kN/m²",
            result = "${"%.2f".format(wu)} kN/m²", unit = "",
            codeReference = ref
        ),
        CalculationStep(
            stepNumber = 2, title = "Static Moment",
            formula = "Mo = wu·l2·ln²/8",
            formulaWithValues = "Mo,x = ${"%.1f".format(moX)} kN·m, Mo,y = ${"%.1f".format(moY)} kN·m",
            result = "Mo = ${"%.1f".format(moX)} kN·m", unit = "",
            codeReference = ref
        ),
        CalculationStep(
            stepNumber = 3, title = "Column Strip Moment",
            formula = "M = α·Mo (DDM distribution)",
            formulaWithValues = "M− = ${"%.1f".format(columnStripMomentNeg)} kN·m, M+ = ${"%.1f".format(columnStripMomentPos)} kN·m",
            result = "M− = ${"%.1f".format(columnStripMomentNeg)} kN·m", unit = "",
            codeReference = ref
        ),
        CalculationStep(
            stepNumber = 4, title = "Column Strip Steel",
            formula = "As = M / (0.87fy·j·d)",
            formulaWithValues = "As,req,top = ${"%.0f".format(columnStripTopRebar.requiredArea)} mm², As,prov = ${"%.0f".format(columnStripTopRebar.providedArea)} mm²",
            // The arrangement already ends in its own unit, the spacing in mm, so this row has no separate unit. It
            // read "mm²" and printed "4Ø16 @ 200 mm mm²": a unit with no number in front of it. The areas are in the
            // substitution line above.
            result = "${columnStripTopRebar.bars}Ø${columnStripTopRebar.diameter} @ ${columnStripTopRebar.spacing} mm", unit = "",
            codeReference = ref,
            isPass = columnStripTopRebar.ratio >= 0.999,
            status = if (columnStripTopRebar.ratio >= 0.999) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
        ),
        CalculationStep(
            stepNumber = 5, title = "Punching Shear",
            formula = "Vu ≤ Vc (perimeter at d/2)",
            formulaWithValues = "Vu = ${"%.1f".format(punchingVu)} kN vs Vc = ${"%.1f".format(punchingVc)} kN",
            result = if (!punchingOk) "Shear reinforcement / drop required" else if (punchingStuds) "OK with punching shear reinforcement (Vu > Vc without it)" else "OK", unit = if (punchingOk && punchingStuds) "" else "kN",
            codeReference = ref, isPass = punchingOk,
            status = if (punchingOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
        ),
        if (!deflectionAssessed) null else CalculationStep(
            stepNumber = 6, title = "Deflection (estimate)",
            formula = "Δ(D+L) + α·Δ(D) ≤ L/250 (ECP 203 deflection limits, Eq 4-73, 4-74)",
            formulaWithValues = "Δ = ${"%.2f".format(deflection)} mm vs ${"%.2f".format(allowableDeflection)} mm",
            result = if (deflectionOk) "OK" else "Exceeds limit", unit = "mm",
            codeReference = ref, isPass = deflectionOk,
            status = if (deflectionOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
        )
    )
}
