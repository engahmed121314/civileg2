// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.beam.LinkSteelType
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the design stands on is a basis, not a warning.
 *
 * The review used to carry these sentences in [BeamShearCodeReview.Review.unresolved], where the report printed them
 * under the verdict as "UNRESOLVED: ...". A reader who met "STATUS: SAFE - Design Complies with Code" and then a list
 * of unresolved items had two statements to reconcile, and the honest one was the second. They are assumptions the
 * design stands on, so the report prints them above the verdict as a basis block.
 *
 * The split is not a rename: an item that is genuinely waiting on an answer - the unverified cube-to-cylinder
 * conversion on the ACI and SBC lanes - stays unresolved, and this test pins that it does.
 */
class BeamBasisBlockTest {

    private fun review(code: DesignCode = DesignCode.ECP, type: LinkSteelType = LinkSteelType.MILD_PLAIN) =
        BeamShearCodeReview.review(
            code, 30.0, 420.0, 300.0, 500.0, 445.0, 105.6, 10.0, 2, 200.0,
            coverMm = 40.0, linkSteelType = type
        )

    @Test
    fun theFourStatementsAreBasisAndNotUnresolved() {
        val r = review()
        val basis = r.assumptions.joinToString(" | ")
        assertTrue("the link-steel floor: $basis", basis.contains("0.15 per cent"))
        assertTrue("the gravity-beam applicability: $basis", basis.contains("ordinary nonprestressed gravity beam"))
        assertTrue("the placement of the shear section: $basis", basis.contains("support face"))
        assertTrue("the borrowed hook table: $basis", basis.contains("no ECP hook provision has been read"))
        assertTrue("none of them is unresolved any more: ${r.unresolved}", r.unresolved.isEmpty())
    }

    @Test
    fun aQuestionWaitingOnAnAnswerStaysUnresolved() {
        val aci = review(DesignCode.ACI)
        assertTrue(
            "the unverified cylinder conversion is still a question: ${aci.unresolved}",
            aci.unresolved.any { it.contains("cylinder") }
        )
        assertTrue(
            "and the ACI placement is stated as a basis, not as a question: ${aci.assumptions}",
            aci.assumptions.any { it.contains("9.4.3.1") && it.contains("9.4.3.2") }
        )
    }

    @Test
    fun anUndeclaredLinkTypeSaysSoAsABasis() {
        val none = review(type = LinkSteelType.NOT_ENTERED)
        assertTrue(
            "the undeclared type is a basis statement, not an open question: ${none.assumptions}",
            none.assumptions.any { it.contains("not entered") }
        )
    }
}
