package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI combined page refuses the same footing the SBC one does: a plan narrower than the column it carries.
 *
 * The width is the bearing area over the length. Below the column width the column overhangs both side edges and the
 * punching section sits on no concrete. Between the column width and column + d the design is kept and the existing
 * warning says the punching row is not the section this footing has - that band is not a refusal, and the control below
 * is there to keep it that way.
 */
class ACICombinedFootingNarrowWidthTest {

    private fun design(p1: Double, p2: Double, soil: Double) = ACIFooting().designCombinedFooting(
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
