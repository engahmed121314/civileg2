// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.slab.SlabDrawingPackageBuilder
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The advanced waffle result carries its own assessment.
 *
 * Before this field, the only thing that knew the result was incomplete was a phrase inside the review's notes and a
 * zero in its volume, so a consumer could read a refused panel as a finished design. These tests hold the field and the
 * consumer that reads it: the drawing package builder must refuse on the field, and must say the result's own reason
 * rather than a sentence of its own.
 */
class SBCWaffleAssessmentFieldTest {

    private val supports = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )
    private val slab = SlabType.Waffle(350.0, 150.0, 300.0, 600.0, 6.0, 7.5, supports)

    @Test
    fun `the advanced waffle result says on itself that it is not a complete assessment`() {
        val r = SBCWaffleReview.advanced(slab, 30.0, 420.0)
        assertNotNull("the result must carry its own not-assessed reason", r.notAssessedReason)
        assertNotNull("the English mirror must be present whenever the reason is", r.notAssessedReasonEn)
        assertTrue(
            "the English reason must say what is not issued: ${r.notAssessedReasonEn}",
            r.notAssessedReasonEn.orEmpty().contains("not issued")
        )
    }

    @Test
    fun `the drawing package refuses on the field and prints the result's own reason`() {
        val r = SBCWaffleReview.advanced(slab, 30.0, 420.0)
        try {
            SlabDrawingPackageBuilder.buildPackage(r)
            fail("a result that says it is incomplete must not produce a fabrication package")
        } catch (e: IllegalArgumentException) {
            val message = e.message.orEmpty()
            assertTrue("the refusal must carry the result's reason, was: $message",
                message.contains(r.notAssessedReasonEn.orEmpty()))
        }
    }

    @Test
    fun `the refusal is driven by the field, not by the waffle review beside it`() {
        // Same result, review flag cleared: the field alone has to keep the refusal and name the reason. Without the
        // field this case would sail through, which is exactly the hole the row describes.
        val r = SBCWaffleReview.advanced(slab, 30.0, 420.0).copy(waffleReview = null)
        try {
            SlabDrawingPackageBuilder.buildPackage(r)
            fail("clearing the review flag must not turn an incomplete result into a drawable one")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("not issued"))
        }
    }
}
