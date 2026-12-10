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

    /**
     * Table 4-13 for ordinary elements (all elements other than walls and solid slabs), mm.
     * Exposure class 1: 20 at fcu > 25 and 25 at fcu <= 25. Class 2: 25 and 30. Class 3: 30 and 35.
     * The table is a function of exposure class alone, and the code does not assign a footing a class:
     * the class is the user's judgment, which is why it is an input and not a default here.
     */
    fun tableMm(exposureClass: Int, fcuMpa: Double): Double = when (exposureClass) {
        1 -> if (fcuMpa > 25.0) 20.0 else 25.0
        2 -> if (fcuMpa > 25.0) 25.0 else 30.0
        3 -> if (fcuMpa > 25.0) 30.0 else 35.0
        else -> throw IllegalArgumentException(
            "Exposure class must be 1, 2 or 3: the printed table has three classes and the app does not interpolate a fourth."
        )
    }

    /**
     * The Table 4-13 value floored at the diameter of the largest bar in the reinforcement, which the table's
     * footnote requires in every case: the larger of the two governs. Taking the table value alone would give a
     * 25 mm bar 20 mm of cover in class 1.
     */
    fun tableCoverMm(exposureClass: Int, fcuMpa: Double, largestBarMm: Double): Double =
        maxOf(tableMm(exposureClass, fcuMpa), largestBarMm)

    fun defaultMm(code: DesignCode): Double = when (code) {
        DesignCode.ECP -> ECP_DEFAULT_MM
        DesignCode.SBC -> SBC_DEFAULT_MM
        DesignCode.ACI -> ACI_DEFAULT_MM
    }
}
