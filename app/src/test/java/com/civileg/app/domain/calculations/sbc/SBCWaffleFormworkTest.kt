// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.SBCWaffleReview
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A waffle slab has formwork, so the SBC review path must not report zero for it.
 *
 * The area is the soffit plus the two faces of every rib in both directions: 1 + 4 x ribDepth / ribSpacing per square
 * metre of plan, over the panel the slab type carries. Hand numbers, worked here and not read off a run.
 */
class SBCWaffleFormworkTest {

    private fun slab(ribDepth: Double, ribSpacing: Double) = SlabType.Waffle(
        ribDepth + 50.0, 150.0, ribDepth, ribSpacing, 6.0, 7.5,
        SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        )
    )

    @Test
    fun `the formwork is the soffit plus both faces of every rib`() {
        // 300 mm ribs at 600 mm: 1 + 4 x 300/600 = 1 + 2 = 3.00 m2 per m2 of plan; 6.0 x 7.5 = 45 m2 -> 135 m2.
        val r = SBCWaffleReview.advanced(slab(300.0, 600.0), fcPrime = 25.0, fy = 420.0)
        assertEquals(3.0, r.formworkArea / (6.0 * 7.5), 1e-9)
        assertEquals(135.0, r.formworkArea, 1e-9)
        assertTrue("the path must not report zero formwork for a waffle", r.formworkArea > 0.0)
        val note = r.codeNotes.firstOrNull { it.startsWith("Formwork") } ?: ""
        assertTrue("the note has to say what the figure is: $note", note.contains("1 + 4 x 300/600 = 3.00 m2 per m2 of plan"))
        assertTrue("and the numbers it worked through: $note", note.contains("45.00 m2 of plan, so 135.00 m2"))
    }

    @Test
    fun `a deeper rib at a tighter spacing carries more formwork`() {
        // 400 mm at 500 mm: 1 + 4 x 400/500 = 4.20 per m2; 45 m2 -> 189 m2.
        val r = SBCWaffleReview.advanced(slab(400.0, 500.0), fcPrime = 25.0, fy = 420.0)
        assertEquals(4.2, r.formworkArea / (6.0 * 7.5), 1e-9)
        assertEquals(189.0, r.formworkArea, 1e-9)
    }

    @Test
    fun `the take-off is still not issued and the concrete volume is still unformed`() {
        val r = SBCWaffleReview.advanced(slab(300.0, 600.0), fcPrime = 25.0, fy = 420.0)
        // The formwork figure does not turn this path into a take-off: the concrete volume is not computed here, and
        // the result keeps saying so rather than letting the one formed quantity imply the other.
        assertEquals(0.0, r.concreteVolume, 1e-9)
        assertTrue("the path still declares that it issues no take-off", !r.quantitiesComputed)
    }
}
