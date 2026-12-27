// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SBC 304-CR-18 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L, so the column's own weight, which is a dead action, is
 * factored at 1.4 for SBC as it is for ECP. ACI keeps 1.2D. The two calls differ only in the self-weight switch,
 * so the difference isolates the factor.
 */
class ColumnSelfWeightDeadFactorTest {
    private val engine = testCalculatorEngine()

    private fun appliedAxial(code: DesignCode, includeSelfWeight: Boolean): Double = engine.designColumn(
        width = 400.0, depth = 400.0, pu = 900.0, mx = 40.0, my = 0.0,
        fcu = 30.0, fy = 420.0, code = code, clearHeight = 3000.0,
        autoIncludeSelfWeight = includeSelfWeight
    ).appliedAxial

    // 25 kN/m3 x 0.4 m x 0.4 m x 3.0 m = 12.0 kN
    private val selfWeightKn = 25.0 * 0.4 * 0.4 * 3.0

    private fun factor(code: DesignCode) = appliedAxial(code, true) - appliedAxial(code, false)

    @Test
    fun sbcColumnWeightIsFactoredAtOnePointFour() = assertEquals(1.4 * selfWeightKn, factor(DesignCode.SBC), 1e-6)

    @Test
    fun ecpColumnWeightStaysAtOnePointFour() = assertEquals(1.4 * selfWeightKn, factor(DesignCode.ECP), 1e-6)

    @Test
    fun aciColumnWeightStaysAtOnePointTwo() = assertEquals(1.2 * selfWeightKn, factor(DesignCode.ACI), 1e-6)
}
