// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-2-2-6-2: a two-way ribbed slab designed as a slab has its shear treated per 6-2-5-7, and 6-2-2-6-3
 * designs a waffle like a flat slab (Fig 6-7). So the punching check at the solid head is required exactly for the case
 * the waffle page refuses - carried on columns - and not for the case it designs, a waffle on beams, whose ribs take
 * their shear under 6-1-3-6.
 *
 * The arithmetic for that check exists (WaffleHeadCalc.punching) and nothing calls it: no design path can reach it
 * while the on-columns case is refused. That is why the refusal has to name it. A page that refuses a case without
 * saying which checks the case would have carried leaves the engineer to guess whether the head was checked at all.
 */
class WaffleHeadPunchingScopeTest {

    private fun design(case: WaffleSlabDesign.SupportCase) = ECPWaffleSlabDesign().design(
        WaffleSlabDesign.WaffleSlabInput(
            lx = 6000.0, ly = 7500.0, ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 0.0, columnWidth = 0.0,
            fcu = 30.0, fy = 400.0, liveLoad = 3.0, deadLoad = 3.0, clearCover = 25.0,
            supportCase = case
        )
    )

    @Test
    fun `the on-columns refusal names the punching check it does not do`() {
        val r = design(WaffleSlabDesign.SupportCase.ON_COLUMNS)
        val reason = r.refusalReason
        assertNotNull("the on-columns case must refuse rather than design", reason)
        assertTrue("the refusal does not name the punching clause: $reason", reason!!.contains("6-2-5-7"))
        assertTrue("the refusal does not name the flat-slab analysis: $reason", reason.contains("flat-slab analysis"))
    }

    @Test
    fun `a waffle on beams claims no punching check`() {
        // The designed case: ribs on beams, shear under 6-1-3-6. The result must not carry a punching check it did not
        // run, and the note must still say the solid-zone shear is not designed.
        val r = design(WaffleSlabDesign.SupportCase.ON_BEAMS)
        assertNull("a waffle on beams carries no punching check", r.refusalReason)
        assertNull("and no punching result either", r.punchingShearCheck)
        assertTrue(
            "the notes no longer say the solid-zone shear is not designed: ${r.codeNotes}",
            r.codeNotes.any { it.contains("Solid-zone shear") }
        )
    }

    @Test
    fun `the head punching arithmetic is still there for the case that needs it`() {
        // Kept, not deleted: it is what the on-columns row will call. A head that does not enclose the critical section
        // must not read as a pass.
        val inside = WaffleHeadCalc.punching(WaffleHeadCalc.Code.ECP, 30.0, 1200.0, 400.0, 350.0, 200.0)
        val outside = WaffleHeadCalc.punching(WaffleHeadCalc.Code.ECP, 30.0, 300.0, 400.0, 350.0, 200.0)
        assertTrue("a head that encloses the section must be computable", inside.isSafe || inside.vu > 0.0)
        assertTrue("a head smaller than the critical section must not pass", !outside.isSafe)
        assertTrue("and its ratio is the failure marker", outside.utilizationIsFailureMarker)
    }
}
