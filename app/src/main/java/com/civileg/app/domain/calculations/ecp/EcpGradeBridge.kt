// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.SteelGrade

/**
 * Strength under ECP for the grade the user chose. The entity enum carries WHICH grade was chosen, not the strength ECP uses:
 * St 37, 44 and 52 read ECP 205 LRFD Table 1.1 by thickness band (so St 37 is 235.4 MPa for a thin part, not the enum's 240);
 * every other grade keeps its own yield and the basis says the code does not list it.
 */
object EcpGradeBridge {
    fun printedOrNull(grade: SteelGrade): EcpSteelStrength.Printed? = when (grade) {
        SteelGrade.ST37 -> EcpSteelStrength.Printed.ST37
        SteelGrade.ST44 -> EcpSteelStrength.Printed.ST44
        SteelGrade.ST52 -> EcpSteelStrength.Printed.ST52
        else -> null
    }

    /** The refusal for a plate this code's table does not cover, as (Arabic, English); null when the grade is covered or carries its own yield. */
    fun refusal(grade: SteelGrade, thicknessMm: Double?): Pair<String, String>? {
        val printed = printedOrNull(grade) ?: return null
        if (!EcpSteelStrength.outsideTable(thicknessMm)) return null
        return EcpSteelStrength.refusalAr(printed.label, thicknessMm!!) to EcpSteelStrength.refusalEn(printed.label, thicknessMm)
    }

    fun strength(grade: SteelGrade, thicknessMm: Double?): EcpSteelStrength.Strength {
        val printed = printedOrNull(grade)
        return if (printed != null) EcpSteelStrength.printed(printed, thicknessMm)
        else EcpSteelStrength.own(grade.displayName, grade.fy, grade.fu, grade.codeReference)
    }

    /** The grade as the ECP steel engine carries it. */
    fun engineGrade(grade: SteelGrade): SteelDesignEngine.SteelGrade {
        val printed = printedOrNull(grade)
        return if (printed != null) SteelDesignEngine.SteelGrade.printed(printed)
        else SteelDesignEngine.SteelGrade.own(grade.displayName, grade.fy, grade.fu, grade.codeReference)
    }
}
