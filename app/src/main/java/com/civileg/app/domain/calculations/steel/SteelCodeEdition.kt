package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.entities.DesignCode

/**
 * The steel reference each selection actually runs on, as one string for the whole app: the member report, the weld
 * and bolt reports and the warehouse bracing sheet all read it from here, so no two screens can name two editions.
 *
 * No edition year is printed. The year is printed only where a code copy in hand settles it, and none does for the
 * steel engines today; a year that cannot be grounded is the same defect as a value that cannot be grounded.
 */
object SteelCodeEdition {
    fun of(code: DesignCode): String = when (code) {
        DesignCode.ACI -> "AISC 360 (edition not verified)"
        DesignCode.SBC -> "SBC 306"
        DesignCode.ECP -> "ECP 205"
    }
}
