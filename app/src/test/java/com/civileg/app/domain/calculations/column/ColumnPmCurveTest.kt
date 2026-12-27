// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The biaxial card drew an empty box for two commits' worth of history because nothing asserted that the curve existed.
 * These are the assertions that would have caught it: the data path from a designed column to the two curves the chart
 * is handed.
 */
class ColumnPmCurveTest {

    @Test
    fun `an ECP section carries a curve on each axis, from its own steel`() {
        val curves = ColumnPmCurve.of(
            code = DesignCode.ECP, fcu = 30.0, fy = 420.0,
            widthMm = 300.0, depthMm = 300.0, coverMm = 40.0,
            tieDiaMm = 10.0, barDiaMm = 16.0, barCount = 8
        )
        assertTrue("the x-axis curve must exist", curves.aboutX.isNotEmpty())
        assertTrue("the y-axis curve must exist", curves.aboutY.isNotEmpty())
        assertTrue("the curve must reach an axial capacity above zero", curves.aboutX.maxOf { it.axialKn } > 0.0)
        assertTrue("the curve must reach a moment above zero", curves.aboutX.maxOf { it.momentKnM } > 0.0)
        assertTrue("the basis must say where the curve came from", curves.basis.isNotEmpty())
        assertTrue("a square section gives the two axes the same steel", curves.aboutX == curves.aboutY)
    }

    @Test
    fun `the curves follow the steel, not a constant`() {
        val light = ColumnPmCurve.of(
            code = DesignCode.ECP, fcu = 30.0, fy = 420.0,
            widthMm = 300.0, depthMm = 300.0, coverMm = 40.0,
            tieDiaMm = 10.0, barDiaMm = 12.0, barCount = 8
        )
        val heavy = ColumnPmCurve.of(
            code = DesignCode.ECP, fcu = 30.0, fy = 420.0,
            widthMm = 300.0, depthMm = 300.0, coverMm = 40.0,
            tieDiaMm = 10.0, barDiaMm = 20.0, barCount = 8
        )
        assertTrue(
            "more steel must raise the moment capacity the curve reaches",
            heavy.aboutX.maxOf { it.momentKnM } > light.aboutX.maxOf { it.momentKnM }
        )
    }

    @Test
    fun `a section with no bars has no curve and says why`() {
        val none = ColumnPmCurve.of(
            code = DesignCode.ECP, fcu = 30.0, fy = 420.0,
            widthMm = 300.0, depthMm = 300.0, coverMm = 40.0,
            tieDiaMm = 10.0, barDiaMm = 16.0, barCount = 0
        )
        assertTrue(none.isEmpty)
        assertTrue("an empty curve must carry a reason, never be silently empty", none.basis.isNotEmpty())
    }

    @Test
    fun `the other codes build one curve and say the axes were not split`() {
        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val curves = ColumnPmCurve.of(
                code = code, fcu = 30.0, fy = 420.0,
                widthMm = 300.0, depthMm = 300.0, coverMm = 40.0,
                tieDiaMm = 10.0, barDiaMm = 16.0, barCount = 8
            )
            assertTrue("$code must produce a curve", curves.aboutX.isNotEmpty())
            assertEquals("$code does not split the axes, so both must carry the same curve", curves.aboutX, curves.aboutY)
            assertTrue("$code must say the axes were not split", curves.basis.contains("does not split the axes"))
        }
    }

    @Test
    fun `a designed column carries the curves on its result`() {
        val engine = CalculatorEngine(mockk(relaxed = true))
        val result = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 400.0, mx = 20.0, my = 10.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.ECP
        )
        assertTrue("the result must carry an x-axis curve", result.pmCurves.aboutX.isNotEmpty())
        assertTrue("the result must carry a y-axis curve", result.pmCurves.aboutY.isNotEmpty())
        assertTrue(
            "the curve must reach at least the applied axial load, or the applied point falls outside the diagram",
            result.pmCurves.aboutX.maxOf { it.axialKn } >= result.appliedAxial
        )
    }
}
