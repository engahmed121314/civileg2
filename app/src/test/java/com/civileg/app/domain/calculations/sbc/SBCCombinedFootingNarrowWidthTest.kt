package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A combined footing narrower than the column it carries is not issued.
 *
 * The width is the bearing area over the length, with nothing tying it to the column, so a light load on a high bearing
 * capacity produces a plan the column overhangs on both side edges: the punching section then sits on concrete that is
 * not there, and every row below it describes a shape that cannot be built.
 *
 * The row's own case: a 400 mm column on a plan whose bearing area gives 200 mm and less. Here 50 kN per column on
 * 800 kPa gives a 3700 mm length (two 350 mm overhangs either side of a 3000 mm spacing) and a width of 50 mm.
 *
 * A footing the column does fit is not refused - a perimeter cut by a free edge is taken on the reduced perimeter - so
 * the second test is the control that keeps this refusal narrow.
 */
class SBCCombinedFootingNarrowWidthTest {

    private fun design(p1: Double, p2: Double, soil: Double) = SBCFooting().designCombinedFooting(
        30.0, 400.0, p1, p2, 3000.0, soil, 500.0, LoadCombination.DEAD_ONLY,
        400.0, 400.0, 400.0, 400.0, p1 / 1.4, p2 / 1.4
    )

    @Test
    fun aFootingNarrowerThanItsColumnIsRefusedWithBothNumbers() {
        val message = try {
            design(50.0, 50.0, 800.0)
            null
        } catch (e: IllegalArgumentException) {
            e.message.orEmpty()
        }
        assertTrue("a footing narrower than its column was designed instead of refused", message != null)
        assertTrue("the refusal does not state the width it has: $message", message!!.contains("width 50 mm"))
        assertTrue("the refusal does not state the column width it needs: $message", message.contains("column width 400 mm"))
        assertTrue("the refusal does not say what closes it: $message", message.contains("widen"))
    }

    @Test
    fun aFootingTheColumnFitsIsStillDesigned() {
        val r = design(1500.0, 1000.0, 200.0)
        assertTrue("a normal plan was refused", r.requiredWidth >= 400.0)
    }
}
