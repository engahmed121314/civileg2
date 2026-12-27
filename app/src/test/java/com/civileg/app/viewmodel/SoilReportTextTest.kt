// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The moment is optional on the page and the engine is handed 0.0 for a blank field. The report must not print that
 * 0.0 as though it had been entered: a zero applied moment on a filed sheet reads as a decision, and it is the number
 * a reviewer checks the design against.
 */
class SoilReportTextTest {

    @Test
    fun aMomentThatWasNotEnteredIsNotPrintedAsZero() {
        assertEquals("not entered", SoilReportText.bendingMoment(0.0, entered = false))
    }

    @Test
    fun aMomentThatWasEnteredIsPrintedWithItsUnit() {
        assertEquals("50 kN.m", SoilReportText.bendingMoment(50.0, entered = true))
        assertEquals("12.5 kN.m", SoilReportText.bendingMoment(12.5, entered = true))
    }

    @Test
    fun anEnteredZeroIsStillAZero() {
        // A user who types 0 is making a statement, and it must survive: only a blank field is "not entered".
        assertEquals("0 kN.m", SoilReportText.bendingMoment(0.0, entered = true))
    }
}
