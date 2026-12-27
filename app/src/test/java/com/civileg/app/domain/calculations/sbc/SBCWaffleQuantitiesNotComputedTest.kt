// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.SBCWaffleReview
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A take-off that was never issued is not a take-off of nothing.
 *
 * The waffle path returns its result from SBCWaffleReview.advanced, which issues no quantities and says so in the
 * notes, but the result's concreteVolume and formworkArea are non-null zeros. A reader that prints them reads "0.00
 * m3" and "0.0 m2" beside a slab that has both, so the result now states on itself that its quantities were not
 * computed, and the card reads that instead of inferring it from a zero - which cannot tell "no take-off was issued"
 * from "the take-off found nothing".
 */
class SBCWaffleQuantitiesNotComputedTest {

    private fun slab() = SlabType.Waffle(
        350.0, 200.0, 300.0, 900.0, 6.0, 7.5,
        SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED
        )
    )

    @Test
    fun `the waffle path states that its quantities were not computed`() {
        val r = SBCWaffleReview.advanced(slab(), 30.0, 420.0)
        assertFalse("this path issues no take-off, so its result must say so rather than leave two zeros to be read as a measured nil", r.quantitiesComputed)
    }

    @Test
    fun `the concrete volume is still unformed, which is why the flag is still needed`() {
        // The formwork is now formed from the rib geometry (SBCWaffleFormworkTest proves the figure); the concrete
        // volume is not, so the result still has to say that no take-off was issued rather than let one formed
        // quantity imply the other.
        val r = SBCWaffleReview.advanced(slab(), 30.0, 420.0)
        assertTrue("the concrete volume stays unformed on this path", r.concreteVolume == 0.0)
        assertTrue("the formwork is no longer a zero standing in for an uncomputed number", r.formworkArea > 0.0)
    }
}
