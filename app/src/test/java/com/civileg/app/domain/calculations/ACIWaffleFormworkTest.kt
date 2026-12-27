// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.calculations.utils.WaffleFormwork
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI page's formwork for a waffle is the shared figure, not the bare 1.5 that stood in its own branch.
 *
 * 150 mm ribs at 600 mm c/c: 1 + 4 x 150/600 = 2.00 m2 of formwork per m2 of plan, so a 4.0 x 6.0 = 24.00 m2 panel
 * carries 48.00 m2. The old multiplier gave 24.00 x 1.5 = 36.00, which no one could check by hand.
 *
 * The waffle branch of ACIAdvancedSlab.calculateFormworkArea is not reached through designSlab - a waffle returns from
 * SBCWaffleReview before the general path computes quantities - so this test pins the number the page actually issues
 * to the shared function. The branch itself is corrected so a future caller who removes that early return cannot be
 * handed 36.00.
 */
class ACIWaffleFormworkTest {

    private fun supports() = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    @Test
    fun `a waffle on the ACI page carries the shared formwork figure`() {
        val waffle = SlabType.Waffle(250.0, 100.0, 150.0, 600.0, 4.0, 6.0, supports())
        val r = ACIAdvancedSlab().designSlab(waffle, 30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE)
        assertEquals(48.0, WaffleFormwork.areaM2(4.0, 6.0, 150.0, 600.0), 1e-9)
        assertEquals(48.0, r.formworkArea, 1e-9)
        assertFalse("the bare 1.5 figure must not come back", Math.abs(r.formworkArea - 36.0) < 1e-9)
        assertTrue(
            "the note has to show what the number includes: ${r.codeNotes}",
            r.codeNotes.any { it.contains("1 + 4 x 150/600 = 2.00 m2 per m2 of plan") && it.contains("48.00 m2") }
        )
    }
}
