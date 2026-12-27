// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/** SBC 304-CR-18 18.7.4.1 (0.06 Ag, special moment frame column) against 10.6.1.1 (0.08 Ag, every other column). */
class ColumnSbcSeismicSteelCapTest {
    private val engine = testCalculatorEngine()

    private fun maxArea(code: DesignCode, seismic: Boolean) = engine.designColumn(
        width = 400.0, depth = 400.0, pu = 900.0, mx = 40.0, my = 0.0,
        fcu = 30.0, fy = 420.0, code = code, isSeismic = seismic, autoIncludeSelfWeight = false
    ).maxReinforcementArea

    @Test
    fun sbcSeismicColumnIsCappedAtSixPercent() = assertEquals(0.06 * 400.0 * 400.0, maxArea(DesignCode.SBC, true), 1e-6)

    @Test
    fun sbcColumnOutsideTheSeismicBranchKeepsEightPercent() = assertEquals(0.08 * 400.0 * 400.0, maxArea(DesignCode.SBC, false), 1e-6)

    @Test
    fun otherCodesAreNotChangedByTheSeismicSwitch() {
        assertEquals(maxArea(DesignCode.ACI, false), maxArea(DesignCode.ACI, true), 1e-6)
        assertEquals(maxArea(DesignCode.ECP, false), maxArea(DesignCode.ECP, true), 1e-6)
    }
}
