package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.FootingBarCount
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.max

/**
 * A two-way pad carries two rows, and the result must state both.
 *
 * The isolated design has always computed both directions - ECPFooting, ACIFooting and SBCFooting each design the
 * short and the long direction separately - and then returned only the governing one, so the drawing took that single
 * row for both marks. Mark 2 was the main row repeated, at the main row's diameter and spacing, on a footing whose
 * other direction had its own moment and its own required area. That is not a two-way design drawn two ways; it is
 * one direction drawn twice.
 */
class IsolatedFootingTwoWayTest {

    private fun design() = testCalculatorEngine().calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = 1600.0, ps = 1200.0,
        fcu = 30.0, fy = 400.0, soil = 200.0,
        colB = 400.0, colT = 400.0,
        code = DesignCode.ECP,
        coverMm = 75.0
    )

    @Test
    fun theResultStatesTheTransverseRowItsEngineDesigned() {
        val res = design()
        val t = res.transverseBottom
        assertNotNull(
            "the design states no transverse row, so mark 2 has nothing of its own to draw",
            t
        )
        assertTrue("the transverse row states no diameter", t!!.diameter > 0)
        assertTrue("the transverse row states no spacing", t.spacing > 0.0)
        // The count is the bars that fit at the transverse row's own spacing, on the dimension that row spans, with
        // the cover the design ran on. A count carried over from the main row would not satisfy this, and neither
        // does the flat 100 mm this assertion used to restate: on this design's 75 mm cover the deduction is 150.
        assertTrue(
            "the transverse count is not the bars that fit at its own spacing on either dimension: " +
                "${t.numBars} against ${FootingBarCount.of(res.width, 75.0, t.spacing)} across the width and " +
                "${FootingBarCount.of(res.length, 75.0, t.spacing)} along the length",
            t.numBars == FootingBarCount.of(res.width, 75.0, t.spacing) ||
                t.numBars == FootingBarCount.of(res.length, 75.0, t.spacing)
        )
    }
}
