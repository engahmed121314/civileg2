package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankResult
import com.civileg.app.domain.entities.DesignCode

/**
 * The one place the tank sheet's code lines are written.
 *
 * The DXF notes block and the report's calculation steps each held their own copy - one in
 * TankViewModel, one in the report writer - with nothing connecting them, so the two surfaces could
 * name different clauses for the same value, and they did. Both read from here now.
 *
 * The wording is carried over unchanged from the two lists this replaces. It is still being settled
 * against the printed code, so this file is the single place to change when it is.
 */
object TankSheetNotes {

    /** A calculation step as the report prints it. */
    data class Step(
        val title: String,
        val formula: String,
        val reference: String,
        val note: String
    )

    /**
     * Notes block of the sheet: one line per clause or table the engine used, or the statement that no
     * clause was located.
     */
    fun codeRefs(res: TankResult): List<String> {
        val rectangular = res.type.name.contains("RECTANGULAR")
        return when (res.code) {
            DesignCode.ECP -> listOfNotNull(
                "COVER: ECP 203-2025 TABLE 4-13 (SECTION 3, WATER-RETAINING).",
                "LIQUID LOAD FACTOR 1.4: ECP 203-2025 EQ 3-3.".takeIf { rectangular },
                "MIN STEEL PER FACE AND DIRECTION: ECP 203-2025 CL 4-3-2-4 E-1.".takeIf { rectangular },
                "MIN STEEL: APP VALUE, ECP 203-2025 CLAUSE NOT LOCATED.".takeIf { !rectangular },
                "CRACK CONTROL BETA-CR: ECP 203-2025 TABLES 4-14 / 4-15.".takeIf { rectangular },
                "CRACK WIDTH CHECK NOT COMPUTED (NO LOCATED CLAUSE).".takeIf { !rectangular }
            )
            DesignCode.SBC -> listOf(
                "FLUID LOAD FACTOR 1.4: SBC 304-CR-18 5.3.7(a).",
                "SBC 304-CR-18 1.4.8 EXCLUDES TANKS: NO TANK RULES APPLY UNDER SBC."
            )
            else -> listOf(
                "FLUID LOAD FACTOR 1.4: ACI 318-14 5.3.7(a).",
                "MIN FLEXURAL STEEL: ACI 318-14 9.6.1.2.",
                "ACI 350 TANK PROVISIONS ARE NOT IMPLEMENTED: NO VERIFIED REFERENCE HELD."
            )
        }
    }

    /** The report's calculation steps. [designCode] is the code name the report prints in the reference column. */
    fun steps(designCode: String): List<Step> = listOf(
        Step("Hydrostatic Pressure",
            "p = gamma_w * H (at base of wall)", "$designCode Liquid Pressure",
            "Maximum water pressure at base"),
        Step("Wall Moment",
            "M = (1/6) * gamma_w * H^3 (cantilever wall)",
            "$designCode Wall Bending",
            "Design moment at wall base"),
        Step("Wall Reinforcement",
            "As = M / (phi * fy * (d - a/2)) per meter",
            "$designCode Wall Flexure",
            "Vertical reinforcement for bending"),
        Step("Crack Width Control",
            "wk = 3 * epsilon_s * (d - c) / (1 + 2*(d-c)/(h-d))",
            "$designCode Serviceability",
            "Max crack width = 0.2mm (water-retaining)"),
        Step("Base Slab Design",
            "M_base = wu * L^2 / 8 or cantilever moment",
            "$designCode Base Design",
            "Base slab bending from soil/water pressure"),
        Step("Waterproofing Requirements",
            "Min. cover = 40mm ; wk <= 0.2mm",
            "$designCode Durability",
            "Enhanced durability for water-retaining")
    )
}
