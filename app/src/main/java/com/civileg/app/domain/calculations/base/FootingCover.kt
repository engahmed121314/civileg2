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
 *  - ECP 203 gives no separate cover for concrete cast against ground, and it does not assign a
 *    footing an exposure class, so the class is the user's judgment and never a default here. The
 *    code's cover rules still reach a footing, and they are not a constant: Table 4-13 by the
 *    exposure class of the tension surface and fcu, floored at the largest bar diameter, and clause
 *    2-4-3-2-7, which makes cover not less than the values in Tables 2-21 to 2-23. Table 2-21's row
 *    for conditions that are continuously humid and rarely dry names foundations among the elements
 *    in contact with water and gives 35 mm for reinforced concrete, where the water carries no high
 *    chloride or sulphate concentration; where chlorides or sulphates are high, the rows of Tables
 *    2-22 and 2-23 govern instead. 50 mm is an app rule for a member cast in ground. It is read from
 *    no table, so a design that reports it reports an app rule and says so.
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
     * The table carries four exposure classes of the tension surface, numbered first to fourth:
     * class 1 is 20 at fcu > 25 and 25 at fcu <= 25, class 2 is 25 and 30, class 3 is 30 and 35,
     * and class 4 is 40 and 45. The table is a function of the class and fcu alone, and the code does
     * not assign a footing a class: the class is the user's judgment, which is why it is an input and
     * not a default here.
     */
    fun tableMm(exposureClass: Int, fcuMpa: Double): Double = when (exposureClass) {
        1 -> if (fcuMpa > 25.0) 20.0 else 25.0
        2 -> if (fcuMpa > 25.0) 25.0 else 30.0
        3 -> if (fcuMpa > 25.0) 30.0 else 35.0
        4 -> if (fcuMpa > 25.0) 40.0 else 45.0
        else -> throw IllegalArgumentException(
            "Exposure class must be 1 to 4: Table 4-13 carries four classes of the tension surface, " +
                "and the app does not interpolate a fifth."
        )
    }

    /**
     * The Table 4-13 value floored at the diameter of the largest bar in the reinforcement, which the table's
     * footnote requires in every case: the larger of the two governs. Taking the table value alone would give a
     * 25 mm bar 20 mm of cover in class 1.
     */
    fun tableCoverMm(exposureClass: Int, fcuMpa: Double, largestBarMm: Double): Double =
        maxOf(tableMm(exposureClass, fcuMpa), largestBarMm)

    /**
     * The cover a path with NO exposure answer designs on, and the only place that fallback is defined.
     *
     * Every page that asks the question reads its cover from the answer instead, through
     * ExposureChoiceCover.cover for a footing, and the design reports the table and the row it read. This is reached
     * only where nothing was asked: the ECP trial run, and any caller that has not been given an answer. The value is
     * the cast-against-ground number, the largest of the three in Table 20.6.1.3.1, so the fallback never under-covers;
     * the design that uses it says so on its own cover row rather than printing a table row it did not read.
     */
    fun defaultMm(code: DesignCode): Double = when (code) {
        DesignCode.ECP -> ECP_DEFAULT_MM
        DesignCode.SBC -> SBC_DEFAULT_MM
        DesignCode.ACI -> ACI_DEFAULT_MM
    }
}
