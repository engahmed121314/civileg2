// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

/**
 * The words the soil report uses for a value the page may not have been given.
 *
 * The page treats the overturning moment as optional and hands the engine 0.0 when the field is blank, because the
 * engine has no way to be told "no moment". The report must not repeat that as though the user had entered a zero:
 * a zero applied moment on a filed sheet reads as a decision, and it is the number a reviewer would check the design
 * against. So the report is told whether the field was filled, and says "not entered" when it was not.
 */
object SoilReportText {

    fun bendingMoment(momentKNm: Double, entered: Boolean): String =
        if (entered) "${trim(momentKNm)} kN.m" else "not entered"

    private fun trim(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else "%.1f".format(v)
}
