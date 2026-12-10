package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode

/**
 * The one place a footing cover default comes from.
 *
 * Every footing kind reads its cover through here, and the bar schedule reads the cover the design
 * reported, so a footing cannot be designed with one cover and scheduled with another. This is a
 * default only: when the caller has a cover from the user it sets [FootingDesign.coverMm] and the
 * engine uses that value instead.
 *
 * None of the three values below is a printed code value for a footing:
 *  - ECP 203-2025 gives no separate cover for concrete cast against ground. Its only cover rule is
 *    Table 4-13 by exposure class, floored at the largest bar diameter, and the code
 *    does not assign an exposure class to a footing. 50 mm is an app rule for a member cast in
 *    ground, not a clause value.
 *  - SBC 304-CR-18 Table 20.6.1.3.1 gives 75 mm for concrete cast against ground.
 *  - ACI 318 gives 75 mm for concrete cast against ground.
 */
object FootingCover {
    /** App rule for a member cast in ground. Not a clause value: see the class note above. */
    const val ECP_DEFAULT_MM = 50.0
    const val SBC_DEFAULT_MM = 75.0
    const val ACI_DEFAULT_MM = 75.0

    fun defaultMm(code: DesignCode): Double = when (code) {
        DesignCode.ECP -> ECP_DEFAULT_MM
        DesignCode.SBC -> SBC_DEFAULT_MM
        DesignCode.ACI -> ACI_DEFAULT_MM
    }
}
