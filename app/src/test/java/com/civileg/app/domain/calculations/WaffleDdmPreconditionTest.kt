package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 8.10.2 preconditions the waffle page can evaluate from its own inputs: 8.10.2.3 the panel
 * longer-to-shorter ratio, and 8.10.2.6 unfactored live against twice the unfactored dead. A panel outside
 * them is refused with the condition named, not reported as designed.
 */
class WaffleDdmPreconditionTest {

    private fun input(
        lx: Double = 6000.0, ly: Double = 7500.0, live: Double = 3.0, dead: Double = 3.0
    ) = WaffleSlabDesign.WaffleSlabInput(lx = lx, ly = ly, liveLoad = live, deadLoad = dead)

    @Test
    fun sbcRefusesAPanelLongerThanTwiceItsWidth() {
        val r = SBCWaffleSlabDesign().design(input(lx = 6000.0, ly = 18000.0))
        assertNotNull(r.refusalReason)
        assertTrue(r.refusalReason!!, r.refusalReason!!.contains("8.10.2.3"))
        assertTrue(r.refusalReason!!, r.refusalReason!!.contains("3.00"))
    }

    @Test
    fun sbcRefusesAPanelWhoseLiveLoadIsMoreThanTwiceTheDead() {
        val r = SBCWaffleSlabDesign().design(input(live = 8.0, dead = 3.0))
        assertNotNull(r.refusalReason)
        assertTrue(r.refusalReason!!, r.refusalReason!!.contains("8.10.2.6"))
        assertTrue(r.refusalReason!!, r.refusalReason!!.contains("8.00"))
        assertTrue(r.refusalReason!!, r.refusalReason!!.contains("3.00"))
    }

    @Test
    fun sbcDesignsAPanelInsideBothPreconditions() {
        val r = SBCWaffleSlabDesign().design(input())
        assertNull("a panel inside 8.10.2.3 and 8.10.2.6 must not be refused", r.refusalReason)
    }

    @Test
    fun aciRefusesTheSameTwoCasesWithoutBorrowingSbcClauseNumbers() {
        val ratio = ACIWaffleSlabDesign().design(input(lx = 6000.0, ly = 18000.0))
        assertNotNull(ratio.refusalReason)
        assertTrue(ratio.refusalReason!!, ratio.refusalReason!!.contains("longer-to-shorter ratio"))
        assertTrue("no SBC clause number in an ACI sentence: " + ratio.refusalReason,
            !ratio.refusalReason!!.contains("8.10.2"))

        val load = ACIWaffleSlabDesign().design(input(live = 8.0, dead = 3.0))
        assertNotNull(load.refusalReason)
        assertTrue(load.refusalReason!!, load.refusalReason!!.contains("twice the unfactored dead load"))
        assertTrue(!load.refusalReason!!.contains("8.10.2"))
    }
}
